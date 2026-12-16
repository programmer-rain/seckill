# 秒杀系统教学演示项目（seckill-demo）

配套文章《10 万人抢 100 件库存，怎么做到不超卖、不崩库、不少单？》的可运行 Demo。
完整覆盖：**前端状态机 + 服务端校时 + RequestId 幂等 → 网关/应用层快速失败 → Redis Lua 原子预扣 → Redis Stream 异步落库 → MySQL 唯一索引兜底 → 失败补偿** 的全链路闭环。

```mermaid
flowchart LR
    U["Vue3 + TS 前端"] --> G["后端接口层"]
    G -->|"EVAL 一条 Lua 原子执行"| R[("Redis<br/>库存 / 去重 / 结果 / Stream")]
    R -->|"XADD 异步消息"| C["订单消费者"]
    C -->|"事务创建订单"| D[("MySQL<br/>条件扣减 / 唯一索引")]
    U -->|"指数退避轮询结果"| G
```

## 一、技术栈与开源协议

全部依赖均为开源协议，无闭源 / 版权风险组件：

| 组件 | 版本 | 协议 |
| --- | --- | --- |
| Spring Boot（web / jdbc / data-redis） | 3.3.x | Apache-2.0 |
| Lettuce（Redis 客户端，随 spring-data-redis 引入） | 6.x | Apache-2.0 |
| MySQL Connector/J | 8.x | GPL-2.0（开源） |
| Vue | 3.4 | MIT |
| Vite / @vitejs/plugin-vue | 5.x | MIT |
| TypeScript / vue-tsc | 5.5 | Apache-2.0 / MIT |
| Docker 镜像 mysql | 8.0 | GPL-2.0 |
| Docker 镜像 redis | **7.2**-alpine | BSD-3-Clause（Redis 最后一个 BSD 版本，7.4 起改为 RSALv2/SSPL，故锁定 7.2） |

## 二、目录结构

```
seckill-demo/
├── docker-compose.yml            # MySQL 8 + Redis 7.2
├── backend/                      # Spring Boot 3 + JDK 17
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/rain/seckill/
│       │   ├── SeckillApplication.java      # 启动类（@EnableScheduling）
│       │   ├── controller/SeckillController.java
│       │   ├── controller/DemoResetController.java  # 教学专用：一键重置演示数据
│       │   ├── service/SeckillService.java  # Lua 调用 + 结果查询
│       │   ├── consumer/OrderConsumer.java  # Stream 消费：幂等/重试/补偿
│       │   ├── warmup/StockWarmUp.java      # 预热（setIfAbsent 防重启覆盖）
│       │   └── model/BootstrapVO.java
│       └── resources/
│           ├── application.yml
│           ├── lua/seckill.lua              # 原子扣减核心脚本
│           └── db/schema.sql + data.sql     # 幂等建表与初始化
└── frontend/                     # Vue 3 + TS + Vite
    └── src/
        ├── composables/useSeckill.ts        # 校时/状态机/RequestId/退避轮询
        └── App.vue                          # 演示页面
```

## 三、开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源，可自由用于学习、二次开发和商业项目（保留版权声明与协议文本即可）。

- 后端 `groupId` 为 `com.rain`，包名 `com.rain.seckill`；
- 各源文件头部保留版权与公众号声明；
- 所有第三方依赖均为开源协议（见上表），无闭源组件。

## 四、快速开始

前置条件：Docker、JDK 17+、Maven 3.8+、Node 18+。

```bash
# 1. 启动 MySQL + Redis（项目根目录）
docker compose up -d

# 2. 启动后端（另开终端，等 MySQL 健康检查通过后再启动）
cd backend
mvn spring-boot:run

# 3. 启动前端（另开终端）
cd frontend
npm install
npm run dev
```

浏览器打开 `http://localhost`（前端端口已改为 `80`），即可看到秒杀演示页。

> 端口 80 在部分系统上需要管理员权限，或以 `npm run dev -- --port 80` 显式指定；若被占用可临时改成其他端口。

> 活动 1 立即可抢（库存 100）；活动 2 在**首次**初始化数据库后 3 分钟开抢，用于演示倒计时。
> 想恢复初始数据：点页面上的「重置演示数据（重置倒计时演示）」按钮，或 `docker compose down -v` 后重新 `up -d`。

## 五、教学演示指南

| 实验 | 操作 | 观察点 |
| --- | --- | --- |
| 异步闭环 | 点击「立即抢购」 | 接口 20ms 内返回"排队中"，轮询后变"抢到了" |
| 一人一单 | 成功后点「重置演示状态」再抢 | 前端重置无效，后端返回 REPEAT（Set + 唯一索引） |
| RequestId 幂等 | 排队中刷新页面再点一次 | `sessionStorage` 复用 UUID，不产生重复订单 |
| 倒计时 | 切到活动 2 | 服务端校时倒计时，到点自动变为可抢 |
| 倒计时重放 | 活动 2 点「重置倒计时演示」 | 开抢时间重新拨到 3 分钟后，倒计时可反复演示 |
| 重置演示数据 | 点「重置演示数据」 | 库存/订单/Redis 去重资格恢复初始值（教学专用接口 `/api/demo/reset/{activityId}`） |
| 不超卖验证 | 运行集成测试（见下节） | 300 并发恰好 100 单，库存扣到 0 |

### 超卖验证集成测试

```bash
cd backend
# 1. 打开 src/test/java/com/rain/seckill/SeckillOverSellTest.java
# 2. 移除类上的 @Disabled 注解
mvn test -Dtest=SeckillOverSellTest
```

预期输出：`Redis 受理: 100 / 数据库订单数: 100 / 数据库剩余库存: 0`。

## 六、关键文件 → 教学点对照

| 文件 | 教学点 |
| --- | --- |
| `lua/seckill.lua` | 查库存/判重/扣减/发消息一次原子执行；`{activityId}` Hash Tag 防跨槽 |
| `SeckillService.java` | `DefaultRedisScript` 调用、返回值语义、结果查询防越权 |
| `OrderConsumer.java` | 先写 DB → 写结果 → ACK；Pending 重读；`DuplicateKeyException` 当成功；补偿先 `SREM` 再 `INCR` |
| `StockWarmUp.java` | `setIfAbsent` 防止重启把已扣库存加回来 |
| `schema.sql` | 三个唯一索引 + `CHECK (stock >= 0)` 是最终防线 |
| `useSeckill.ts` | 半 RTT 校时、状态机（不用 debounce）、RequestId 复用、指数退避 + 随机抖动 |

## 七、常见问题

- **后端启动报数据库连接失败**：确认 `docker compose ps` 中 mysql 已 healthy；3306/6379 端口未被占用。
- **页面提示"后端服务不可用"**：确认后端在 8080 端口运行，Vite 代理配置指向 `http://localhost:8080`。
- **前端起不来或端口 80 被占用**：Windows 下 80 端口可能需要管理员权限，或改用 `npm run dev -- --port 5173`。
- **想重置库存重新演示**：点页面「重置演示数据」，或 `docker compose down -v && docker compose up -d` 后重启后端。
- **教学说明**：演示用请求头 `X-User-Id` 模拟登录态，生产环境必须从 JWT / Session / 网关注入的身份中取 userId。

## 八、关于作者

更多项目，请关注公众号：**Rain的Java大神之路**。
