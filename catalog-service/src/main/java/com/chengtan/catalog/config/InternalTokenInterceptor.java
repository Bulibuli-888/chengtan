package com.chengtan.catalog.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

/**
 * 内部接口凭证校验。
 *
 * /internal/** 不是给浏览器用的，只有集群内的调用方（当前是单体）能访问。
 * 这里用共享 token 做最基础的隔离：即使 8082 端口暴露，没有 token 也拿不到数据。
 * 生产环境应该换成 mTLS 或网关侧的请求签名，token 只是最廉价的第一道。
 */
@Slf4j
@Component
public class InternalTokenInterceptor implements HandlerInterceptor {

    private static final String HEADER = "X-Internal-Token";

    @Value("${app.internal.token}")
    private String token;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (!token.equals(request.getHeader(HEADER))) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":\"A0401\",\"message\":\"internal token required\"}");
            return false;
        }
        // 内部接口调用量低，留一行访问日志便于确认调用来源；生产可降为 debug
        log.info("internal call {} {}", request.getMethod(), request.getRequestURI());
        return true;
    }
}
