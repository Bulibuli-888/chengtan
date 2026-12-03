package com.chengtan.catalog.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

/**
 * 极简缓存封装：只做「读缓存 / 回填 / 空值占位」，不含互斥锁。
 *
 * 与单体里的 CacheClient 相比少了防击穿的分布式锁：抽出来的服务只承载场馆查询，
 * 缓存失效瞬间的回源压力远低于抢票链路，先接受击穿，把复杂度留给真正需要的场景。
 * 缓存键与单体保持一致（cache:venue:*），所以开关切回本地直调时命中同一份数据。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JsonCache {

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public <T> T get(String key, Class<T> type) {
        String json = redis.opsForValue().get(key);
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            log.warn("缓存反序列化失败, key={}", key, e);
            return null;
        }
    }

    public <T> List<T> getList(String key, Class<T> elementType) {
        String json = redis.opsForValue().get(key);
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, elementType));
        } catch (Exception e) {
            log.warn("缓存列表反序列化失败, key={}", key, e);
            return null;
        }
    }

    public <T> T getOrLoad(String key, Class<T> type, Supplier<T> loader,
                           Duration ttl, Duration nullTtl) {
        T cached = get(key, type);
        if (cached != null) {
            return cached;
        }
        if (Boolean.TRUE.equals(redis.hasKey(key))) {
            return null;
        }
        return loadAndPut(key, loader, ttl, nullTtl);
    }

    public <T> List<T> getOrLoadList(String key, Class<T> elementType, Supplier<List<T>> loader,
                                     Duration ttl) {
        List<T> cached = getList(key, elementType);
        if (cached != null) {
            return cached;
        }
        if (Boolean.TRUE.equals(redis.hasKey(key))) {
            return List.of();
        }
        List<T> value = loader.get();
        if (value == null || value.isEmpty()) {
            redis.opsForValue().set(key, "", ttl);
            return List.of();
        }
        write(key, value, ttl);
        return value;
    }

    private <T> T loadAndPut(String key, Supplier<T> loader, Duration ttl, Duration nullTtl) {
        T value = loader.get();
        if (value == null) {
            redis.opsForValue().set(key, "", nullTtl);
        } else {
            write(key, value, ttl);
        }
        return value;
    }

    private void write(String key, Object value, Duration ttl) {
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(value), ttl);
        } catch (Exception e) {
            log.warn("缓存写入失败, key={}", key, e);
        }
    }
}
