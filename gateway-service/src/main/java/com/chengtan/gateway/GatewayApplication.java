package com.chengtan.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * API 网关。
 *
 * 三件事：把浏览器请求路由到后端服务、在入口做统一鉴权、屏蔽集群内部接口。
 * 页面仍由单体提供（网关只做透传），这样拆分过程中前端不需要改造。
 */
@SpringBootApplication
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
