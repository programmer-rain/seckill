-- Copyright (c) 2026 Rain的Java大神之路
-- 更多项目，请关注公众号：Rain的Java大神之路
--
-- KEYS[1] 活动配置
-- KEYS[2] Redis 库存
-- KEYS[3] 已购买用户集合
-- KEYS[4] 当前活动的 Stream
-- KEYS[5] 本次请求的处理结果
-- ARGV[1] activityId  ARGV[2] userId  ARGV[3] requestId

-- 1. 活动时间校验（使用 Redis 服务器时间，不信任客户端时间）
local config = redis.call('HMGET', KEYS[1], 'start', 'end')
if not config[1] then
    return {-2}
end

local now = tonumber(redis.call('TIME')[1])
if now < tonumber(config[1]) then
    return {-3}
end
if now > tonumber(config[2]) then
    return {-4}
end

-- 2. 同一个 requestId 重试，直接返回“处理中”，不能重复扣库存
if redis.call('SISMEMBER', KEYS[3], ARGV[2]) == 1 then
    if redis.call('HGET', KEYS[5], 'userId') == ARGV[2] then
        return {3}
    end
    return {2}
end

-- 3. 库存判断
local stock = tonumber(redis.call('GET', KEYS[2]) or '-1')
if stock <= 0 then
    return {0}
end

-- 4. 以下操作在同一个 Lua 脚本中原子执行
redis.call('DECR', KEYS[2])
redis.call('SADD', KEYS[3], ARGV[2])

-- 5. 初始化结果缓存 + 发送下单消息（XADD 也在 Lua 内，杜绝“扣了库存但消息丢失”）
redis.call('HSET', KEYS[5],
    'status', 'PROCESSING',
    'userId', ARGV[2],
    'orderNo', ''
)
redis.call('EXPIRE', KEYS[5], 1800)

redis.call('XADD', KEYS[4], '*',
    'activityId', ARGV[1],
    'userId', ARGV[2],
    'requestId', ARGV[3]
)

return {1}
