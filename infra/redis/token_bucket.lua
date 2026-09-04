-- token_bucket.lua — atomic token-bucket rate limiter
-- KEYS[1]              = bucket key, e.g. rl:checkout:{customerId|ip}
-- ARGV[1] = capacity        (max tokens the bucket can hold)
-- ARGV[2] = refillTokens    (tokens added per refill period)
-- ARGV[3] = refillPeriodMs  (length of one refill period, ms)
-- ARGV[4] = nowMs           (caller's current epoch millis)
-- ARGV[5] = requested       (tokens this call wants to spend)
--
-- Bucket state is a hash { tokens, lastRefill } at KEYS[1].
-- Refill:  addedPeriods = floor((now - lastRefill) / refillPeriodMs)
--          tokens       = min(capacity, tokens + addedPeriods * refillTokens)
--          lastRefill   = lastRefill + addedPeriods * refillPeriodMs   (no drift)
-- Then spend `requested` if enough tokens remain.
-- Returns { allowed(0|1), remaining, retryAfterMs }
-- and sets a TTL on the key so idle buckets evict.

local capacity       = tonumber(ARGV[1])
local refillTokens   = tonumber(ARGV[2])
local refillPeriodMs = tonumber(ARGV[3])
local now            = tonumber(ARGV[4])
local requested      = tonumber(ARGV[5])

local state = redis.call('HMGET', KEYS[1], 'tokens', 'lastRefill')
local tokens = tonumber(state[1])
local lastRefill = tonumber(state[2])

if tokens == nil then
  tokens = capacity
  lastRefill = now
end

if now > lastRefill and refillPeriodMs > 0 then
  local addedPeriods = math.floor((now - lastRefill) / refillPeriodMs)
  if addedPeriods > 0 then
    tokens = math.min(capacity, tokens + addedPeriods * refillTokens)
    lastRefill = lastRefill + addedPeriods * refillPeriodMs
  end
end

local allowed = 0
local retryAfterMs = 0
if tokens >= requested then
  allowed = 1
  tokens = tokens - requested
else
  local deficit = requested - tokens
  local periodsNeeded = math.ceil(deficit / refillTokens)
  retryAfterMs = (lastRefill + periodsNeeded * refillPeriodMs) - now
  if retryAfterMs < 0 then retryAfterMs = 0 end
end

redis.call('HSET', KEYS[1], 'tokens', tokens, 'lastRefill', lastRefill)
-- TTL: time for a fully-drained bucket to refill to capacity, plus a margin.
local ttlMs = math.ceil((capacity / refillTokens) * refillPeriodMs) + refillPeriodMs
redis.call('PEXPIRE', KEYS[1], ttlMs)

return { allowed, tokens, retryAfterMs }
