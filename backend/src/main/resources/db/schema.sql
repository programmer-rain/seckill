-- Copyright (c) 2026 Rain的Java大神之路
-- 更多项目，请关注公众号：Rain的Java大神之路

-- 活动表
CREATE TABLE IF NOT EXISTS seckill_activity (
    id         BIGINT PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    start_time DATETIME NOT NULL,
    end_time   DATETIME NOT NULL
);

-- 库存表：CHECK 约束 + 乐观锁 version 字段
CREATE TABLE IF NOT EXISTS seckill_stock (
    activity_id BIGINT PRIMARY KEY,
    stock       INT NOT NULL,
    version     INT NOT NULL DEFAULT 0,
    CHECK (stock >= 0)
);

-- 订单表：三个唯一索引是幂等与一人一单的最终兜底
CREATE TABLE IF NOT EXISTS seckill_order (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    request_id  VARCHAR(64) NOT NULL,
    activity_id BIGINT NOT NULL,
    user_id     BIGINT NOT NULL,
    order_no    VARCHAR(40) NOT NULL,
    status      VARCHAR(20) NOT NULL DEFAULT 'CREATED',
    created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),

    -- 同一个请求重复消费，只允许创建一次
    UNIQUE KEY uk_request (request_id),

    -- 同一个用户在同一个活动中，只允许购买一次
    UNIQUE KEY uk_activity_user (activity_id, user_id),

    UNIQUE KEY uk_order_no (order_no)
);
