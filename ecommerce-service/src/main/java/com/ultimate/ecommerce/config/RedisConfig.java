package com.ultimate.ecommerce.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scripting.support.ResourceScriptSource;

import java.util.List;

@Configuration
public class RedisConfig {

    /** The atomic token-bucket limiter. Returns {allowed(0|1), remaining, retryAfterMs}. */
    @Bean
    @SuppressWarnings({"rawtypes", "unchecked"})
    public RedisScript<List> tokenBucketScript() {
        DefaultRedisScript<List> script = new DefaultRedisScript<>();
        script.setScriptSource(new ResourceScriptSource(new ClassPathResource("token_bucket.lua")));
        script.setResultType(List.class);
        return script;
    }
}
