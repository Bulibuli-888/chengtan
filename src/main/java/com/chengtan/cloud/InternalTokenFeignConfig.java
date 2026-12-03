package com.chengtan.cloud;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

/**
 * 给 Feign 请求统一加上内部凭证头。
 *
 * 注意这里刻意不加 @Configuration：一旦被组件扫描到，这个拦截器会作用于所有 Feign 客户端。
 * 只通过 @FeignClient(configuration = ...) 引用，作用域限定在 catalog 调用上。
 */
public class InternalTokenFeignConfig {

    @Bean
    public RequestInterceptor internalTokenInterceptor(
            @Value("${app.cloud.internal-token}") String token) {
        return template -> template.header("X-Internal-Token", token);
    }
}
