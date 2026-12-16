/*
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
package com.rain.seckill.consumer;

import com.rain.seckill.service.SeckillService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 订单消费者：从 Redis Stream 消费抢购消息。
 * 关键顺序：先写数据库 → 再写 Redis 结果 → 最后 ACK。
 * 数据库成功但 ACK 失败时消息会重复投递，由 request_id 唯一索引保证幂等。
 */
@Component
public class OrderConsumer {

    private static final String GROUP = "order-group";
    private static final Logger log = LoggerFactory.getLogger(OrderConsumer.class);

    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final String consumerName = "consumer-" + UUID.randomUUID();
    private final Set<Long> initialized = ConcurrentHashMap.newKeySet();

    public OrderConsumer(
            StringRedisTemplate redis,
            JdbcTemplate jdbc,
            TransactionTemplate transaction) {
        this.redis = redis;
        this.jdbc = jdbc;
        this.transaction = transaction;
    }

    @Scheduled(fixedDelay = 500)
    public void consume() {
        List<Long> activityIds = jdbc.queryForList(
                "SELECT id FROM seckill_activity WHERE end_time >= NOW()",
                Long.class
        );

        for (Long activityId : activityIds) {
            initGroup(activityId);
            poll(activityId);
        }
    }

    private void poll(long activityId) {
        String stream = SeckillService.prefix(activityId) + ":stream";

        // 优先读取当前消费者未 ACK 的消息，处理消费失败后的重试
        List<MapRecord<String, Object, Object>> records =
                read(stream, ReadOffset.from("0"));

        // 没有失败消息，再读取新消息
        if (records == null || records.isEmpty()) {
            records = read(stream, ReadOffset.lastConsumed());
        }

        if (records != null) {
            records.forEach(this::handle);
        }
    }

    private List<MapRecord<String, Object, Object>> read(
            String stream, ReadOffset offset) {

        return redis.opsForStream().read(
                Consumer.from(GROUP, consumerName),
                StreamReadOptions.empty().count(10),
                StreamOffset.create(stream, offset)
        );
    }

    private void handle(MapRecord<String, Object, Object> message) {
        Map<Object, Object> value = message.getValue();

        long activityId = Long.parseLong(String.valueOf(value.get("activityId")));
        long userId = Long.parseLong(String.valueOf(value.get("userId")));
        String requestId = String.valueOf(value.get("requestId"));

        try {
            String orderNo = transaction.execute(status -> {
                List<String> existing = jdbc.query(
                        "SELECT order_no FROM seckill_order WHERE request_id = ?",
                        (rs, rowNum) -> rs.getString(1),
                        requestId
                );

                // 消息重复投递时，直接返回已有订单
                if (!existing.isEmpty()) {
                    return existing.get(0);
                }

                // MySQL 条件更新，再次防止超卖
                int changed = jdbc.update("""
                        UPDATE seckill_stock
                           SET stock = stock - 1, version = version + 1
                         WHERE activity_id = ? AND stock > 0
                        """, activityId);

                if (changed == 0) {
                    throw new DbSoldOutException();
                }

                String newOrderNo = UUID.randomUUID()
                        .toString().replace("-", "");

                jdbc.update("""
                        INSERT INTO seckill_order
                            (request_id, activity_id, user_id, order_no)
                        VALUES (?, ?, ?, ?)
                        """, requestId, activityId, userId, newOrderNo);

                return newOrderNo;
            });

            saveResult(activityId, userId, requestId, "SUCCESS", orderNo);
            ack(activityId, message.getId());

        } catch (DuplicateKeyException e) {
            // 数据库唯一索引兜底：重复消费不能算失败
            String orderNo = jdbc.queryForObject(
                    "SELECT order_no FROM seckill_order WHERE request_id = ?",
                    String.class, requestId
            );
            saveResult(activityId, userId, requestId, "SUCCESS", orderNo);
            ack(activityId, message.getId());

        } catch (DbSoldOutException e) {
            // Redis 与 MySQL 数据不一致时，释放 Redis 预占库存
            compensate(activityId, userId, requestId);
            ack(activityId, message.getId());

        } catch (Exception e) {
            // 不 ACK，下一轮重新读取 Pending 消息
            log.error("订单创建失败，requestId={}", requestId, e);
        }
    }

    private void compensate(long activityId, long userId, String requestId) {
        String prefix = SeckillService.prefix(activityId);
        String usersKey = prefix + ":users";

        // 只有成功移除购买资格，才回补库存，避免重复补偿
        Long removed = redis.opsForSet().remove(usersKey, String.valueOf(userId));

        if (removed != null && removed == 1) {
            redis.opsForValue().increment(prefix + ":stock");
        }

        saveResult(activityId, userId, requestId, "FAILED", "");
    }

    private void saveResult(
            long activityId, long userId, String requestId,
            String status, String orderNo) {

        String key = SeckillService.prefix(activityId)
                + ":result:" + requestId;

        redis.opsForHash().putAll(key, Map.of(
                "status", status,
                "userId", String.valueOf(userId),
                "orderNo", orderNo
        ));
        redis.expire(key, Duration.ofMinutes(30));
    }

    private void ack(long activityId, RecordId id) {
        redis.opsForStream().acknowledge(
                SeckillService.prefix(activityId) + ":stream",
                GROUP,
                id
        );
    }

    private void initGroup(long activityId) {
        if (!initialized.add(activityId)) {
            return;
        }

        String stream = SeckillService.prefix(activityId) + ":stream";

        try {
            redis.opsForStream().createGroup(
                    stream, ReadOffset.from("0"), GROUP
            );
        } catch (RedisSystemException e) {
            String message = String.valueOf(e.getMostSpecificCause().getMessage());
            if (!message.contains("BUSYGROUP")) {
                initialized.remove(activityId);
                throw e;
            }
        }
    }

    private static class DbSoldOutException extends RuntimeException {}
}
