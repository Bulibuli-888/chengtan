package com.chengtan.gateway.filter;

import com.chengtan.gateway.config.GatewayAuthProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;

/**
 * 网关守卫：内部接口屏蔽 + 入口鉴权。
 *
 * 1. /internal/** 直接 404——这是服务间契约，不该被浏览器碰到；
 * 2. /api/** 里不在白名单的请求，必须带一个 Redis 里存在的 token；
 * 3. Redis 不可用时放行（fail-open），由服务内的 LoginInterceptor 兜底。
 *    网关不应该成为新的单点：它挂了整个站都进不去，它判不了就让下游判。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GatewayGuardFilter implements GlobalFilter, Ordered {

    private static final String TOKEN_KEY_PREFIX = "login:token:";
    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private final GatewayAuthProperties properties;
    private final ReactiveStringRedisTemplate redis;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        if (path.startsWith("/internal/")) {
            return reject(exchange, HttpStatus.NOT_FOUND, "A0404", "资源不存在");
        }
        if (!path.startsWith("/api/") || HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }
        if (isWhitelisted(path)) {
            return chain.filter(exchange);
        }

        String token = resolveToken(request);
        if (!StringUtils.hasText(token)) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "A0301", "请先登录");
        }

        return redis.hasKey(TOKEN_KEY_PREFIX + token)
                .flatMap(exists -> Boolean.TRUE.equals(exists)
                        ? chain.filter(exchange)
                        : reject(exchange, HttpStatus.UNAUTHORIZED, "A0301", "请先登录"))
                .onErrorResume(e -> {
                    log.warn("网关校验 token 失败，放行交由服务内校验, path={}, reason={}", path, e.toString());
                    return chain.filter(exchange);
                });
    }

    private boolean isWhitelisted(String path) {
        return properties.getWhitelist().stream().anyMatch(pattern -> MATCHER.match(pattern, path));
    }

    private String resolveToken(ServerHttpRequest request) {
        String header = request.getHeaders().getFirst("Authorization");
        if (!StringUtils.hasText(header)) {
            return null;
        }
        return header.startsWith("Bearer ") ? header.substring(7) : header;
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = String.format("{\"success\":false,\"code\":\"%s\",\"message\":\"%s\"}", code, message);
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
