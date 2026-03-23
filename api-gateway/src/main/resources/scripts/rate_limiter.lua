local key = KEYS[1]
local replenish_rate = tonumber(ARGV[1])
local burst_capacity = tonumber(ARGV[2])
local requested = tonumber(ARGV[3])
local now = tonumber(ARGV[4])

local bucket = redis.call('HMGET', key, 'tokens', 'last_refill')
local tokens = tonumber(bucket[1])
local last_refill = tonumber(bucket[2])

if tokens == nil then
    tokens = burst_capacity
    last_refill = now
end

local elapsed = math.max(0, now - last_refill)
local refill = elapsed * replenish_rate
tokens = math.min(burst_capacity, tokens + refill)

local allowed = 0
if tokens >= requested then
    tokens = tokens - requested
    allowed = 1
end

redis.call('HMSET', key, 'tokens', tokens, 'last_refill', now)
redis.call('EXPIRE', key, math.ceil(burst_capacity / replenish_rate) * 2)

return { allowed, tokens }
