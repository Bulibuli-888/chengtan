# 引入 Spring Cloud 实施计划

> 结论先行：**建议做「最小可信微服务」（Nacos + OpenFeign + 可选 Gateway），不建议全量微服务化。**
> 理由在第 6 节。

## 0. 执行状态（滚动更新）

| 阶段 | 状态 | 结果 |
|---|---|---|
| P0 版本验证 | ✅ 完成 | Boot 3.5.14 + Cloud 2025.0.3 + Alibaba 2025.0.0.0 + Nacos 3.3.0 组合可用 |
| P1 注册 | ✅ 完成 | 单体注册为 `chengtan-ticket`，业务代码零改动 |
| P2 抽 catalog | ✅ 完成 | `catalog-service` 独立服务（8082）承载场馆/场次只读，Feign 调用 + 本地降级 + 内部 token |
| P3 Gateway | ✅ 完成 | `gateway-service`（8090）：`/api/**` 与静态页路由到单体、入口 token 校验、`/internal/**` 404、白名单可配 |
| P4 trade / Sentinel | ⬜ 未做 | 主动跳过：拆 trade 的收益低于风险，Sentinel 只是多一个组件 |

P0 踩到的坑：Nacos 3.3 默认开启鉴权且没有默认用户、`java -jar` 必须显式带 `loader.path`、首次启库耗时 13 分钟。

---

## 1. 现状盘点（基于代码实测，非估计）

| 项 | 现状 |
|---|---|
| 构建 | 单模块 Maven，`chengtan-ticket`，Spring Boot 3.5.14，Java 17 |
| 规模 | 103 个类 / 5288 行主代码 / 13 个业务包 |
| 数据 | MySQL 8，单库 `chengtan_v2`，11 张表 |
| 中间件 | Redis 7（缓存、Lua、锁、token）、RabbitMQ 3.13（下单、延迟、死信） |
| 端口 | 单进程 8081 |
| 部署 | `docker-compose.yml` 只编排 MySQL/Redis/RabbitMQ；应用用 `mvn spring-boot:run` 或 IDEA 启动 |
| CI | 单模块 `mvn -B verify`，起三个 service 容器 |
| 本机 | 31.7G 内存（可用 18.6G），i7-13650HX；**Docker 本地不可用**（WSL 被禁用） |

### 1.1 包与依赖关系（拆分的依据）

```
attendee(7)  auth(9)  user(2)  session(10)  venue(10)  order(18)
ticket(2)  verify(7)  waitlist(9)  reschedule(4)  mq(7)  metrics(1)  common(12)  config(4)
```

实测的跨域引用（去掉 common/metrics 这类技术包）：

| 包 | 引用了哪些业务域 | 说明 |
|---|---|---|
| `order` | attendee、auth、mq、reschedule、session、ticket、venue、waitlist（**8 个**） | 核心聚合点，最难拆 |
| `waitlist` | attendee、auth、mq、order、session、venue（6 个） | 次难 |
| `verify` | auth、order、ticket（3 个） | 中等 |
| `venue` | session（1 个） | 轻 |
| `attendee` / `auth` / `session` | 无（只依赖 common） | 自洽，适合先拆 |

### 1.2 三个对拆分极有利的事实

1. **业务代码没有跨表 JOIN**。全项目只有 `DemoScheduleSeeder` 里一条 CROSS JOIN 用于造数据。所有查询都是单表 + 条件，意味着**分库不会打断查询逻辑**。
2. **没有文件上传**。`app.storage.upload-dir` 配了但代码里没有 `MultipartFile` 使用，图片是静态资源，不存在共享存储问题。
3. **一致性方案已经就绪**。本地消息表（Outbox）+ MQ 幂等，本来就是为跨服务准备的，拆分时可以直接复用。

### 1.3 三个必须处理的耦合点

| 耦合点 | 位置 | 拆分后的问题 |
|---|---|---|
| ThreadLocal 用户上下文 | `auth/UserContext` + `AuthInterceptor` + `LoginInterceptor` | 跨服务调用时 ThreadLocal 丢失，下游拿不到 userId |
| 5 个定时任务在单进程 | `OrderOutboxRelay`、`OrderTimeoutFallbackJob`、`StockReconcileJob`、`WaitlistOfferExpireJob`、`DemoScheduleSeeder` | 多实例部署后同一任务被多个进程重复执行 |
| 7 个 `@Transactional` 全部单库 | order / verify / waitlist | 跨服务后本地事务失效，需要改造成「本地事务 + 消息」 |

---

## 2. 适配点清单（要改什么）

| # | 适配项 | 方案 | 影响范围 |
|---|---|---|---|
| 1 | 用户上下文传递 | 网关解析 token → 透传 `X-User-Id` / `X-User-Role`；服务内拦截器从 header 恢复 `UserContext`；Feign 加 `RequestInterceptor` 继续往下传 | auth、所有需登录接口 |
| 2 | 鉴权位置 | 上移到 Gateway（登录校验 + 角色校验），服务内只信任内部头；**必须限制端口只对网关开放**，否则头可伪造 | config、auth |
| 3 | 定时任务去重 | 统一走 Redis 选主锁（已有 `lock:` 前缀体系）；`StockReconcileJob`、`OrderTimeoutFallbackJob` 必须单实例跑 | 5 个任务类 |
| 4 | 数据库 | 阶段一**共享库**（务实），阶段二按服务分 schema；因为无 JOIN，可行 | 全部 mapper |
| 5 | 事务边界 | 跨服务操作改用「本地事务 + Outbox + 消费幂等」，与现有下单链路同构 | order、waitlist、verify |
| 6 | 配置外置 | `application.yaml` 迁到 Nacos Config，按 `dataId = 服务名-环境.yaml` 管理 | 全部 |
| 7 | 静态页面 | 6 个 html 交给 Gateway 托管或独立 web 模块 | static |
| 8 | 接口文档 | 各服务独立 Swagger，或网关聚合（可选，最后做） | config |
| 9 | 监控 | 每个服务暴露 `/actuator/prometheus`，Prometheus 多目标抓取 | 全部 |

---

## 3. 组件引入范围

| 组件 | 是否引入 | 用途 | 备注 |
|---|---|---|---|
| Nacos Discovery | ✅ 必选 | 服务注册与发现 | 本地单机模式，内存约 500MB |
| Nacos Config | ✅ 必选 | 配置中心 | 与 discovery 同一进程 |
| OpenFeign | ✅ 必选 | 声明式服务调用 | 需配超时与重试，否则默认值很坑 |
| LoadBalancer | ✅ 必选 | 客户端负载均衡 | Feign 的依赖 |
| Gateway | ⭕ 建议 | 统一入口、鉴权、静态页 | 想体现"网关"就得加，否则简历只能写"服务调用" |
| Sentinel | ⭕ 可选 | 流控与降级 | 加了要能讲清流控/熔断/降级区别，否则不加 |
| Seata | ❌ 不引入 | 分布式事务 | 项目已有 Outbox，再加 Seata 是重复投资，且 AT 模式面试深挖容易被问穿 |
| SkyWalking / ELK | ❌ 不引入 | 链路追踪、日志 | 成本高，收益低 |

**版本是最大的未知**：Spring Boot 3.5 需要 Spring Cloud 2025.0.x，而 Spring Cloud Alibaba 的版本节奏通常滞后。**P0 阶段的第一件事就是在空模块里验证一组依赖能起来**，不要直接往主工程里加。

---

## 4. 服务拆分方案（三档，按投入排序）

### 档 A：最小可信（推荐起步，2 天）

```
gateway(可选) ──► chengtan-ticket(全部业务，保留)
                        │ Feign
                        ▼
                  catalog-service(venue + session，只读)
```

- 保留单体，只把「场馆 + 场次查询」抽成独立服务
- 单体通过 Feign 调 catalog，catalog 反向不依赖任何业务
- 收益：能讲清注册发现、声明式调用、超时降级；风险最低

### 档 B：可演示微服务（推荐目标，1 周）

| 服务 | 包含包 | 主要表 | 拆分难度 |
|---|---|---|---|
| `gateway` | 无（只做路由与鉴权） | 无 | 低 |
| `catalog-service` | venue + session | ct_venue、ct_venue_session、ct_venue_type | 低 |
| `trade-service` | order + ticket + reschedule + mq | ct_ticket_order、ct_ticket、ct_order_outbox、ct_reschedule | **高**（聚合 8 个域） |
| `ops-service` | verify + auth + attendee + user | ct_verify_log、ct_user、ct_attendee | 中 |
| `waitlist-service` | waitlist | ct_waitlist | 高（依赖 trade 与 catalog） |

依赖方向必须是单向：`gateway → trade/ops/waitlist → catalog`，不允许反向调用。

### 档 C：全量（不建议）

再拆支付、通知、报表等。当前业务量撑不起这个粒度，纯属自找麻烦。

---

## 5. 分阶段步骤

每个阶段独立可交付、可回滚，测试与 CI 必须保持绿。

### P0 骨架与版本验证（0.5 天）
- 父 pom + 子模块目录（`chengtan-common` / `chengtan-app` / `chengtan-catalog`），**业务代码一行不动**，只做搬迁
- 用空模块验证 Spring Cloud + Alibaba 版本能启动 Nacos 客户端
- 验收：`mvn verify` 18 个测试仍全绿；单体仍能跑

### P1 接入 Nacos（0.5 天）
- 单体注册到 Nacos，配置迁到 Nacos Config（保留本地 `application.yaml` 作为兜底）
- 验收：Nacos 控制台能看到实例；改配置不重启生效

### P2 抽出 catalog（1.5 天）
- venue + session 迁到 `chengtan-catalog`，对外暴露 `/internal/venues/**`、`/internal/sessions/**`
- 单体通过 Feign 调用；用 `@ConditionalOnProperty` 保留本地直调实现作为降级开关
- 验收：场馆列表/详情接口响应一致；缓存与预热逻辑在新服务内自洽

### P3 接 Gateway（1 天）
- 路由表、统一鉴权、静态页托管、跨域
- 服务端口改为仅内网可见（本机用 127.0.0.1 绑定）
- 验收：前端页面全部走 80xx 网关，登录态正常

### P4 （可选）拆 trade + Sentinel（2 天）
- order/ticket 迁出，跨服务一致性复用 Outbox
- Sentinel 对下单接口做 QPS 流控，验证限流返回
- 验收：抢票链路端到端通过，压测 QPS 不低于当前基线（500 并发 966 QPS）

---

## 6. 为什么不全量微服务化

| 维度 | 现状 | 全量拆分后 |
|---|---|---|
| 进程数 | 1 | 5~6 |
| 内存占用 | 约 1.2G | 约 3.5~4G（本机可承受，但笔记本会很热） |
| 单次联调 | 起 1 个进程 | 起 6 个进程 + Nacos + 网关 |
| 一致性 | 本地事务 + Outbox | 全靠 Outbox，调试成本翻倍 |
| 面试收益 | 已能讲清一致性 | 多讲 15 分钟微服务，但**追问深度也翻倍** |

对一个日均几千单的票务系统，全量拆分的工程收益是负的。面试时这个判断本身比"我拆了六个服务"更加分。

---

## 7. 对现有代码与部署的影响（量化）

| 项 | 影响 |
|---|---|
| 需改动的类 | 约 25~30 个（Feign 接口 6~8、DTO 复制 8~10、拦截器 3、任务选主 5、配置类 4） |
| 新增模块 | 3~5 个 Maven 模块 |
| 端口规划 | 8080 网关 / 8081 单体或 trade / 8082 catalog / 8083 ops / 8848 Nacos / 9848 gRPC |
| 部署方式 | 本地：IDEA 多 Run Configuration 或 `java -jar` 多开（**Docker 不可用**，compose 只能作文档与 CI 用） |
| CI | 多模块 `mvn verify`；可选加"启动冒烟"（起 Nacos + 两服务，调一次健康检查） |
| 启动时间 | 从 8 秒变成 30~40 秒（6 个进程） |

---

## 8. 风险与回滚

| 风险 | 等级 | 应对 |
|---|---|---|
| Spring Cloud 与 Boot 3.5 版本不兼容 | **高** | P0 先空模块验证；锁定一组官方兼容版本，写进父 pom 的 dependencyManagement |
| 分布式事务语义丢失（跨服务后 `@Transactional` 失效） | **高** | 只在不跨服务的方法上保留本地事务；跨服务一律 Outbox + 幂等 |
| 定时任务多实例重复执行 | 中 | 统一 Redis 选主锁；对账、超时兜底必须单实例 |
| 内部头伪造（绕过网关直接调服务） | 中 | 服务端口绑定 127.0.0.1；生产需内网隔离 |
| 调试复杂度上升（一个请求跨 3 个进程） | 中 | 每阶段只加一个服务；日志加 traceId |
| 面试追问深度增加 | 中 | 只写"了解/能使用"，不写"精通微服务" |

**回滚策略**：每阶段一个分支 + 一个开关。P2 的 Feign 调用保留本地实现，`app.cloud.catalog-remote=false` 即回到单体直调；P3 网关保留直连服务端口的备用路由。

---

## 9. 需要你确认的 6 个决策

| # | 决策 | 选项 | 我的建议 |
|---|---|---|---|
| 1 | 目的 | ① 只为简历好看 ② 真练手 | **②**，否则撑不住追问 |
| 2 | 拆分档位 | A（2 天）/ B（1 周）/ C（不建议） | **先 A，有余力再 B** |
| 3 | 是否先修 Docker/WSL | 修 / 不修（用 jar 多开） | **不修**，jar 多开够用，修 WSL 风险更高 |
| 4 | 数据库 | 共享库 / 分 schema | **共享库**，先跑通链路 |
| 5 | Sentinel / Seata | 都加 / 只加 Sentinel / 都不加 | **只加 Sentinel**，Seata 不做 |
| 6 | 是否保留单体入口 | 保留 / 删掉 | **保留**，它是回滚通道，也是"为什么这么拆"的答案 |

---

## 10. 简历上怎么写（做完后的边界）

- 只做 A：`了解微服务基础组件，能使用 Nacos 完成服务注册与配置、OpenFeign 完成服务间调用`
- 做到 B：`了解 Spring Cloud Alibaba：Nacos 注册与配置、OpenFeign 调用与超时重试、Gateway 统一鉴权与路由`
- **不要写**「微服务架构」「分布式系统设计」——这个系统的业务量支撑不起，面试官一问就露
