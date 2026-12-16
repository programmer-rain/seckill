/*
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
package com.rain.seckill.warmup;

import com.rain.seckill.service.SeckillService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 活动预热：应用启动时把 DB 中的活动配置与库存写入 Redis。
 * 注意：库存使用 setIfAbsent，重启时不能覆盖，否则会把已扣掉的库存加回来。
 * 生产环境建议通过后台管理接口或数据变更任务完成预热。
 */
@Component
public class StockWarmUp implements ApplicationRunner {

    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;

    public StockWarmUp(StringRedisTemplate redis, JdbcTemplate jdbc) {
        this.redis = redis;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        warmUp();
    }

    public void warmUp() {
        jdbc.query("""
                SELECT a.id, a.start_time, a.end_time, s.stock
                  FROM seckill_activity a
                  JOIN seckill_stock s ON s.activity_id = a.id
                """, rs -> {
            long id = rs.getLong("id");
            String prefix = SeckillService.prefix(id);

            redis.opsForHash().putAll(prefix + ":activity", Map.of(
                    "start", String.valueOf(
                            rs.getTimestamp("start_time").toInstant().getEpochSecond()),
                    "end", String.valueOf(
                            rs.getTimestamp("end_time").toInstant().getEpochSecond())
            ));

            // 已存在时不能覆盖，否则重启可能把已经扣掉的库存加回来
            redis.opsForValue().setIfAbsent(
                    prefix + ":stock",
                    String.valueOf(rs.getInt("stock"))
            );
        });
    }
}
