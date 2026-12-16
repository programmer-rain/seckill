/*
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
package com.rain.seckill.service;

import com.rain.seckill.model.BootstrapVO;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 秒杀核心服务：只做 Redis Lua 资格判定，不同步创建订单。
 */
@Service
public class SeckillService {

    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;
    private final DefaultRedisScript<List> script = new DefaultRedisScript<>();

    public SeckillService(StringRedisTemplate redis, JdbcTemplate jdbc) {
        this.redis = redis;
        this.jdbc = jdbc;
        script.setLocation(new ClassPathResource("lua/seckill.lua"));
        script.setResultType(List.class);
    }

    /** 前端引导：下发服务端时间、活动起止时间、提交路径 */
    public BootstrapVO bootstrap(long activityId) {
        Map<Object, Object> config = redis.opsForHash().entries(prefix(activityId) + ":activity");
        if (config.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "活动不存在或未预热");
        }
        long startAt = Long.parseLong(String.valueOf(config.get("start"))) * 1000;
        long endAt = Long.parseLong(String.valueOf(config.get("end"))) * 1000;
        String name = jdbc.queryForObject(
                "SELECT name FROM seckill_activity WHERE id = ?", String.class, activityId);

        // 教学说明：生产环境 path 应为开抢瞬间才下发的随机值，防脚本提前蹲接口
        return new BootstrapVO(System.currentTimeMillis(), startAt, endAt,
                "/api/seckill/" + activityId, name);
    }

    public SubmitResponse submit(long activityId, long userId, String requestId) {
        String prefix = prefix(activityId);

        List<Long> result = redis.execute(
                script,
                List.of(
                        prefix + ":activity",
                        prefix + ":stock",
                        prefix + ":users",
                        prefix + ":stream",
                        prefix + ":result:" + requestId
                ),
                String.valueOf(activityId),
                String.valueOf(userId),
                requestId
        );

        if (result == null || result.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Lua 执行异常");
        }

        long code = ((Number) result.get(0)).longValue();

        return switch ((int) code) {
            case 1, 3 -> new SubmitResponse("PROCESSING", "已受理，正在排队", requestId);
            case 0     -> new SubmitResponse("SOLD_OUT", "手慢了，已抢完", requestId);
            case 2     -> new SubmitResponse("REPEAT", "您已经参与过本场秒杀", requestId);
            case -3    -> new SubmitResponse("NOT_STARTED", "活动尚未开始", requestId);
            case -4    -> new SubmitResponse("ENDED", "活动已经结束", requestId);
            default    -> new SubmitResponse("NOT_READY", "活动未准备好", requestId);
        };
    }

    public Map<String, String> result(long activityId, long userId, String requestId) {
        Map<Object, Object> data = redis.opsForHash().entries(
                prefix(activityId) + ":result:" + requestId
        );

        // 防止用户查询别人的秒杀结果
        if (data.isEmpty()
                || !String.valueOf(userId).equals(data.get("userId"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        return data.entrySet().stream().collect(Collectors.toMap(
                e -> String.valueOf(e.getKey()),
                e -> String.valueOf(e.getValue())
        ));
    }

    /** {activityId} 是 Redis Cluster 的 Hash Tag，保证 Lua 操作的 Key 落在同一个 Slot */
    public static String prefix(long activityId) {
        return "seckill:{" + activityId + "}";
    }

    public record SubmitResponse(String code, String message, String requestId) {}
}
