package com.gatewayx.gateway.ratelimit;

import com.gatewayx.gateway.config.RateLimitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;

@Service
public class RateLimitService {

    private static final Logger log = LoggerFactory.getLogger(RateLimitService.class);

    private final ReactiveRedisTemplate<String, String> redisTemplate;
    private final RedisScript<List> rateLimiterScript;
    private final RateLimitProperties properties;

    public RateLimitService(ReactiveRedisTemplate<String, String> redisTemplate,
                            RedisScript<List> rateLimiterScript,
                            RateLimitProperties properties) {
        this.redisTemplate = redisTemplate;
        this.rateLimiterScript = rateLimiterScript;
        this.properties = properties;
    }

    /**
     * Resolves the rate limit key based on the request context.
     * - Authenticated user: rate_limit:user:{userId}
     * - API Key: rate_limit:apikey:{keyPrefix}
     * - Unauthenticated: rate_limit:ip:{clientIp}
     */
    public String resolveKey(String userId, String apiKeyPrefix, String clientIp) {
        if (userId != null && !userId.isBlank()) {
            return "rate_limit:user:" + userId;
        }
        if (apiKeyPrefix != null && !apiKeyPrefix.isBlank()) {
            return "rate_limit:apikey:" + apiKeyPrefix;
        }
        return "rate_limit:ip:" + clientIp;
    }

    /**
     * Checks the rate limit by executing the Lua script against Redis.
     *
     * @param key             the rate limit key
     * @param replenishRate   tokens per second to refill (or null for default)
     * @param burstCapacity   maximum bucket size (or null for default)
     * @param requestedTokens number of tokens requested (typically 1)
     * @return a RateLimitResult indicating whether the request is allowed
     */
    public Mono<RateLimitResult> isAllowed(String key, Integer replenishRate,
                                           Integer burstCapacity, int requestedTokens) {
        int rate = replenishRate != null ? replenishRate : properties.getDefaultReplenishRate();
        int capacity = burstCapacity != null ? burstCapacity : properties.getDefaultBurstCapacity();
        long now = Instant.now().getEpochSecond();

        List<String> keys = List.of(key);
        List<String> args = List.of(
                String.valueOf(rate),
                String.valueOf(capacity),
                String.valueOf(requestedTokens),
                String.valueOf(now)
        );

        return redisTemplate.execute(rateLimiterScript, keys, args)
                .next()
                .map(result -> {
                    @SuppressWarnings("unchecked")
                    List<Long> values = (List<Long>) result;
                    boolean allowed = values.get(0) == 1L;
                    long remaining = values.get(1);
                    return new RateLimitResult(allowed, remaining, capacity);
                })
                .doOnError(e -> log.error("Rate limit script error for key {}: {}", key, e.getMessage()))
                .onErrorReturn(new RateLimitResult(true, capacity, capacity));
    }

    public record RateLimitResult(boolean allowed, long remainingTokens, int burstCapacity) {
    }
}
