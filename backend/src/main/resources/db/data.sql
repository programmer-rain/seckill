-- Copyright (c) 2026 Rain的Java大神之路
-- 更多项目，请关注公众号：Rain的Java大神之路

-- 活动 1：立即开抢（主演示流程）
INSERT IGNORE INTO seckill_activity
VALUES (1, 'JDK17 秒杀专场', '2026-01-01 00:00:00', '2030-01-01 00:00:00');

-- 活动 2：首次初始化后 3 分钟开抢（用于演示倒计时状态）
INSERT IGNORE INTO seckill_activity
VALUES (2, '倒计时演示专场', DATE_ADD(NOW(), INTERVAL 3 MINUTE), DATE_ADD(NOW(), INTERVAL 2 HOUR));

-- INSERT IGNORE 保证应用重启时不会重置已被扣减的库存
-- （与 StockWarmUp 中 setIfAbsent 的设计相呼应）
INSERT IGNORE INTO seckill_stock(activity_id, stock) VALUES (1, 100);
INSERT IGNORE INTO seckill_stock(activity_id, stock) VALUES (2, 50);
