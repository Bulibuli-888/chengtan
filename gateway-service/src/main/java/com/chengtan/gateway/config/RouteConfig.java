package com.chengtan.gateway.config;

import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 路由表。
 *
 * 用服务名（lb://）而不是写死 IP：实例地址由 Nacos 提供，单体扩容或换端口不用改这里。
 * 静态页与接口都指向单体——catalog 目前只提供 /internal/**，不对外暴露。
 */
@Configuration
public class RouteConfig {

    @Bean
    public RouteLocator chengtanRoutes(RouteLocatorBuilder builder) {
        return builder.routes()
                .route("ticket-api", r -> r.path("/api/**")
                        .uri("lb://chengtan-ticket"))
                .route("ticket-web", r -> r.path("/**")
                        .uri("lb://chengtan-ticket"))
                .build();
    }
}
