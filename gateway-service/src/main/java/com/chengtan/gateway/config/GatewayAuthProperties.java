package com.chengtan.gateway.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 注意类名不要叫 GatewayProperties：Spring Cloud Gateway 自带同名配置类，
 * 组件扫描会撞 bean 名，启动直接失败。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.gateway")
public class GatewayAuthProperties {

    /**
     * 免登录路径（Ant 风格）。
     */
    private List<String> whitelist = new ArrayList<>();
}
