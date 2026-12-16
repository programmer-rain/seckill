/*
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
package com.rain.seckill.model;

/**
 * 前端引导接口出参。
 * serverNow 用于前端校准本地时钟；path 为秒杀提交地址。
 * 教学说明：生产环境 path 应在开抢瞬间才下发随机值，防止脚本提前蹲接口。
 */
public record BootstrapVO(
        long serverNow,
        long startAt,
        long endAt,
        String path,
        String name
) {}
