package com.omcryfio.authentication.srp;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A Redis template mock backed by maps, covering only set-with-TTL and get-and-delete. */
public class InMemoryRedis {

    public final Map<String, String> values = new HashMap<>();
    public final Map<String, Duration> ttls = new HashMap<>();
    public final StringRedisTemplate template = mock(StringRedisTemplate.class);

    @SuppressWarnings("unchecked")
    public InMemoryRedis() {
        ValueOperations<String, String> operations = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(operations);
        doAnswer(invocation -> {
            values.put(invocation.getArgument(0), invocation.getArgument(1));
            ttls.put(invocation.getArgument(0), invocation.getArgument(2));
            return null;
        }).when(operations).set(anyString(), anyString(), any(Duration.class));
        when(operations.getAndDelete(anyString()))
                .thenAnswer(invocation -> values.remove(invocation.<String>getArgument(0)));
    }
}
