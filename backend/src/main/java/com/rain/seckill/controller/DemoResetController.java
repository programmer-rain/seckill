/*
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
package com.rain.seckill.controller;

import com.rain.seckill.service.SeckillService;
import com.rain.seckill.warmup.StockWarmUp;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 教学演示专用：一键重置某个活动的演示数据，方便反复讲解。
 * 生产环境不要暴露此类接口。
 */
@RestController
@RequestMapping("/api/demo")
public class DemoResetController {

    /** 倒计时演示活动：重置时把开抢时间重新拨到 3 分钟后 */
    private static final long COUNTDOWN_ACTIVITY_ID = 2L;

    /** 各活动的初始库存，与 db/data.sql 保持一致 */
    private static final Map<Long, Integer> INITIAL_STOCK = Map.of(1L, 100, 2L, 50);

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final StockWarmUp stockWarmUp;

    public DemoResetController(
            JdbcTemplate jdbc,
            StringRedisTemplate redis,
            StockWarmUp stockWarmUp) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.stockWarmUp = stockWarmUp;
    }

    @PostMapping("/reset/{activityId}")
    public Map<String, Object> reset(@PathVariable long activityId) {
        Integer stock = INITIAL_STOCK.get(activityId);
        if (stock == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未知的演示活动: " + activityId);
        }

        // 倒计时演示：把开抢时间重新拨到 3 分钟后，让倒计时可以反复演示
        if (activityId == COUNTDOWN_ACTIVITY_ID) {
            jdbc.update("""
                    UPDATE seckill_activity
                       SET start_time = DATE_ADD(NOW(), INTERVAL 3 MINUTE),
                           end_time   = DATE_ADD(NOW(), INTERVAL 2 HOUR)
                     WHERE id = ?
                    """, activityId);
        }

        jdbc.update("DELETE FROM seckill_order WHERE activity_id = ?", activityId);
        jdbc.update("UPDATE seckill_stock SET stock = ?, version = 0 WHERE activity_id = ?",
                stock, activityId);

        // 清理 Redis 中的库存 / 去重 / 结果状态，保留 :stream 以免破坏消费组
        Set<String> keys = redis.keys(SeckillService.prefix(activityId) + ":*");
        if (keys != null) {
            List<String> toDelete = new ArrayList<>();
            for (String key : keys) {
                if (!key.endsWith(":stream")) {
                    toDelete.add(key);
                }
            }
            if (!toDelete.isEmpty()) {
                redis.delete(toDelete);
            }
        }

        // 重新预热：把重置后的库存与活动时间写回 Redis
        stockWarmUp.warmUp();

        return Map.of(
                "activityId", activityId,
                "stock", stock,
                "message", "演示数据已重置"
        );
    }
}
