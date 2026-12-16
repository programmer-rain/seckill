/*
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
package com.rain.seckill.controller;

import com.rain.seckill.model.BootstrapVO;
import com.rain.seckill.service.SeckillService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/seckill")
public class SeckillController {

    private final SeckillService service;

    public SeckillController(SeckillService service) {
        this.service = service;
    }

    /** 前端引导：服务端时间 + 活动信息 + 提交路径 */
    @GetMapping("/bootstrap")
    public BootstrapVO bootstrap(@RequestParam long activityId) {
        return service.bootstrap(activityId);
    }

    /**
     * 秒杀提交：只做快速资格校验，不同步创建订单。
     * 教学说明：X-User-Id 仅为演示省略登录；
     * 生产环境必须从 JWT / Session / 网关注入的认证身份中获取 userId。
     */
    @PostMapping("/{activityId}")
    public SeckillService.SubmitResponse submit(
            @PathVariable long activityId,
            @RequestHeader("X-User-Id") long userId,
            @RequestHeader("X-Request-Id") String requestId) {

        if (!requestId.matches("[0-9a-fA-F-]{36}")) {
            throw new IllegalArgumentException("requestId 必须是 UUID");
        }
        return service.submit(activityId, userId, requestId);
    }

    /** 查询抢购结果（前端轮询） */
    @GetMapping("/{activityId}/result/{requestId}")
    public Map<String, String> result(
            @PathVariable long activityId,
            @PathVariable String requestId,
            @RequestHeader("X-User-Id") long userId) {

        return service.result(activityId, userId, requestId);
    }
}
