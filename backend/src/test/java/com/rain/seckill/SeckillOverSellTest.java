/*
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
package com.rain.seckill;

import com.rain.seckill.service.SeckillService;
import com.rain.seckill.warmup.StockWarmUp;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 超卖验证集成测试（教学用）。
 *
 * 运行前提：
 * 1. docker compose up -d 启动 MySQL 与 Redis
 * 2. 移除类上的 @Disabled 注解
 * 3. mvn test -Dtest=SeckillOverSellTest
 *
 * 验证目标：300 个用户并发抢购 100 件库存，
 * 最终 Redis 恰好放行 100 个请求、数据库订单数 == 100、库存 == 0，不超卖。
 */
@SpringBootTest
@Disabled("集成测试：需先启动 MySQL 与 Redis，并手动移除此注解")
class SeckillOverSellTest {

    private static final long ACTIVITY_ID = 1L;
    private static final int TOTAL_STOCK = 100;
    private static final int USER_COUNT = 300;

    @Autowired private SeckillService seckillService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StringRedisTemplate redis;
    @Autowired private StockWarmUp stockWarmUp;

    @Test
    void noOversellUnderConcurrency() throws Exception {
        resetActivity();

        ExecutorService pool = Executors.newFixedThreadPool(50);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(USER_COUNT);
        AtomicInteger accepted = new AtomicInteger();

        for (int i = 0; i < USER_COUNT; i++) {
            final long userId = 900_000L + i;
            pool.submit(() -> {
                try {
                    start.await();
                    SeckillService.SubmitResponse resp = seckillService.submit(
                            ACTIVITY_ID, userId, UUID.randomUUID().toString());
                    if ("PROCESSING".equals(resp.code())) {
                        accepted.incrementAndGet();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();   // 所有线程同时出发
        assertTrue(done.await(2, TimeUnit.MINUTES), "并发提交超时");
        pool.shutdown();

        // 等待异步消费完成（最多 60 秒）
        int orders = 0;
        for (int i = 0; i < 60; i++) {
            Thread.sleep(1000);
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM seckill_order WHERE activity_id = ?",
                    Integer.class, ACTIVITY_ID);
            orders = count == null ? 0 : count;
            if (orders >= TOTAL_STOCK) {
                break;
            }
        }

        Integer stock = jdbc.queryForObject(
                "SELECT stock FROM seckill_stock WHERE activity_id = ?",
                Integer.class, ACTIVITY_ID);

        System.out.println("=== 测试结果 ===");
        System.out.println("并发用户数: " + USER_COUNT);
        System.out.println("Redis 受理(预扣成功): " + accepted.get());
        System.out.println("数据库订单数: " + orders);
        System.out.println("数据库剩余库存: " + stock);

        assertEquals(TOTAL_STOCK, accepted.get(), "Redis 原子预扣应恰好放行 100 个请求");
        assertEquals(TOTAL_STOCK, orders, "订单数必须等于库存，不能超卖");
        assertTrue(stock != null && stock == 0, "库存必须恰好扣到 0，实际: " + stock);
    }

    /** 重置活动 1 到初始状态，保证测试可重复执行（保留 :activity 与 :stream，避免破坏消费组） */
    private void resetActivity() {
        jdbc.update("DELETE FROM seckill_order WHERE activity_id = ?", ACTIVITY_ID);
        jdbc.update("UPDATE seckill_stock SET stock = ?, version = 0 WHERE activity_id = ?",
                TOTAL_STOCK, ACTIVITY_ID);

        Set<String> keys = redis.keys(SeckillService.prefix(ACTIVITY_ID) + ":*");
        if (keys != null) {
            List<String> toDelete = keys.stream()
                    .filter(k -> !k.endsWith(":activity") && !k.endsWith(":stream"))
                    .toList();
            if (!toDelete.isEmpty()) {
                redis.delete(toDelete);
            }
        }

        // 重新预热库存（setIfAbsent 写入刚被删除的 stock key）
        stockWarmUp.warmUp();
    }
}
