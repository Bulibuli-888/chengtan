package com.chengtan.catalog;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 场馆与场次只读服务。
 *
 * 从单体里抽出来的第一块：只承担「场馆详情 / 场馆列表 / 附近场馆 / 场次查询」四类读操作，
 * 不碰库存扣减、订单、支付等写链路，因此拆出去的风险最低。
 */
@SpringBootApplication
public class CatalogApplication {

    public static void main(String[] args) {
        SpringApplication.run(CatalogApplication.class, args);
    }
}
