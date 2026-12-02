# customer-service：智能客服案例（网页抓取 + RAG + 工具调用）

一个可以真正跑起来的电商智能客服 Demo：**数据自己从公开网页抓**，落到本地知识库，
再通过「RAG 检索 + 大模型 + 业务工具调用 + 多轮记忆」回答用户的订单、物流、售后问题。

- 知识库内容：从京东帮助中心（公开页面）与中国政府网抓取的 25 篇客服/政策文档（48 个检索片段），存 PostgreSQL
- 业务数据：订单 / 物流 / 工单全部存 PostgreSQL，由工具实时查询，模型无法编造
- 交互：浏览器聊天页（`/`）+ 同步接口 + SSE 流式接口

---

## 1. 能力一览

| 能力 | 实现位置 | 说明 |
| --- | --- | --- |
| 网页抓取入库 | [`KnowledgeCrawler`](src/main/java/org/aeryzhao/customerservice/crawl/KnowledgeCrawler.java:1) | Jsoup 抽取正文 → Markdown，按 slug 直接 upsert 进 `customer_service_document` 表 |
| 知识切块 | [`DocumentChunker`](src/main/java/org/aeryzhao/customerservice/knowledge/DocumentChunker.java:1) | 按段落装箱，块间保留重叠，避免答案被切断 |
| 向量检索 | [`KnowledgeIndexService`](src/main/java/org/aeryzhao/customerservice/knowledge/KnowledgeIndexService.java:1) | Docker PostgreSQL + pgvector + Ollama `qwen3-embedding`，向量持久化到数据库 |
| 检索降级 | 同上 | Ollama 或向量数据库不可用时自动切到中文二元组关键词检索，功能不中断 |
| 客服应答 | [`CustomerServiceAgent`](src/main/java/org/aeryzhao/customerservice/service/CustomerServiceAgent.java:1) | 人设提示词 + 编号参考资料 + 工具 + 记忆；答案角标 `[1]` 对应引用来源 |
| 业务工具 | [`CustomerServiceTools`](src/main/java/org/aeryzhao/customerservice/tool/CustomerServiceTools.java:1) | 订单/物流/售后资格/提交退货/转人工/查工单 |
| 售后规则 | [`AfterSalePolicyService`](src/main/java/org/aeryzhao/customerservice/service/AfterSalePolicyService.java:1) | 把抓来的政策变成可执行判定：7 天无理由、15 天换货、特殊品类排除 |
| 多轮记忆 | [`AiConfig`](src/main/java/org/aeryzhao/customerservice/config/AiConfig.java:1) | `MessageWindowChatMemory`，按 `sessionId` 隔离 |
| 流式输出 | [`ChatController`](src/main/java/org/aeryzhao/customerservice/controller/ChatController.java:1) | SSE 三类事件：`meta` / `token` / `done` |
| 聊天页面 | [`static/index.html`](src/main/resources/static/index.html:1) | 无前端构建，原生 `EventSource`，展示引用与工具轨迹 |
| 接口面板 | 同上 | 页面右上「接口」按钮：列出全部 REST 接口，点条目即在线调用并展示原始响应（知识库/订单/物流/售后/工单） |

---

## 2. 数据从哪来（可以复现）

抓取源清单在 [`resources/crawl/sources.json`](src/main/resources/crawl/sources.json:1)，全部是**公开可访问、服务端直出 HTML** 的页面：

- **京东帮助中心移动版**（24 篇）：购物指南、配送方式（211 限时达/自提/运费标准）、支付方式（在线支付/货到付款/扫码支付）、
  发票、售后服务（自营/第三方/退换货政策）、常见问题、京豆/优惠券/会员、账户注销
- **中国政府网**（1 篇）：《网络购买商品七日无理由退货暂行办法》原文 —— 用于给「政策类回答」提供权威依据

抓到的文档直接写入 `customer_service_document` 表，字段拆开存（标题、分类、来源、抓取时间、正文），
正文是 Markdown，可直接在 SQL 客户端里查看校对。仓库里 `data/knowledge/*.md` 是早期抓取结果，
仅作种子导入使用，格式如下：

```markdown
---
id: jd-tuihuanzhengce
title: "我的商品是否可以退换货？"
category: "售后服务"
source: https://in.m.jd.com/help/app/tuihuanzhengce.html
fetchedAt: 2026-10-25T17:05:10.614515+08:00
---

# 我的商品是否可以退换货？

京东承诺符合以下情况，自客户收到商品之日起7日内可以退货，15日内可以换货……
```

### 2.1 抓取命令

```bash
cd customer-service
# 增量抓取：库中已有的文档跳过
mvn -pl customer-service -am spring-boot:run -Dspring-boot.run.profiles=crawl
# 全量覆盖
java -jar target/customer-service-0.0.1-SNAPSHOT.jar --spring.profiles.active=crawl --force
```

也可以服务起来后调 `POST /api/knowledge/crawl?force=true`（会顺带重建索引）。
抓取有 800ms 间隔限速，25 篇约 20 秒。抓到的正文直接写进 `customer_service_document`，不落本地文件。

### 2.1.1 数据库结构

启动时 [`SchemaInitializer`](src/main/java/org/aeryzhao/customerservice/db/SchemaInitializer.java:1) 自动建表（全部 `IF NOT EXISTS`）：

| 表 | 内容 |
| --- | --- |
| `customer_service_document` | 知识文档：id / 标题 / 分类 / 来源 / 抓取时间 / 正文 / 内容哈希 |
| `customer_service_knowledge` | 知识片段与向量（pgvector，由 Spring AI 维护） |
| `customer_service_index_state` | 索引指纹，判断是否需要重建向量 |
| `customer_service_order` / `..._order_item` | 订单主表与商品明细 |
| `customer_service_shipment` / `..._tracking_event` | 运单与物流轨迹 |
| `customer_service_ticket` | 售后 / 转人工工单 |

**data 目录只在一种情况下被读**：对应表为空时，`LegacyFileSeeder` 把 `data/` 下的历史文件一次性导入数据库。
导入完成后数据库就是唯一数据源，`data/` 可以整个删掉。

### 2.2 抓取实现里的几个坑（已处理，供参考）

1. **证书链**：`gov.cn` 的证书链不在 JDK 默认信任库，Jsoup 直接抛 `PKIX path building failed`。
   现在主链路用 Jsoup 取页面，只有命中 `SSLException` 时才按 `customer-service.crawl.lenient-tls=true`
   改用宽松 TLS 的 `HttpClient` 兜底（每个站点的兜底原因会打 WARN 日志）。
2. **客户端指纹**：京东对 Java `HttpClient` 会返回精简版页面（无标题、无正文容器），而 Jsoup（`HttpURLConnection`）拿得到完整页。
   所以**不要**把主链路换成 `HttpClient`。
3. **标题**：直接用 `<title>`，去掉「帮助中心」这类通用标题、去掉 `5.1` 这类章节编号、去掉 `_中国政府网` 后缀，
   正文里重复出现的同名标题会被剔除。

> 说明：抓取内容仅用于本地学习演示，版权归原站点所有；脚本已做限速，请勿高频重复抓取。

---

## 3. 请求链路

```
浏览器 / curl
   │  POST /api/chat            GET /api/chat/stream(SSE)
   ▼
ChatController
   ▼
CustomerServiceAgent.prepare()
   ├── KnowledgeIndexService.search(question, topK)
   │      ├── VECTOR：PostgreSQL/pgvector + Ollama qwen3-embedding（Docker 持久化）
   │      └── KEYWORD：中文二元组覆盖度打分（Ollama/数据库不可用时兜底）
   └── 系统提示词 + 【参考资料】[1][2]… 拼装
   ▼
ChatClient
   ├── MessageChatMemoryAdvisor（按 sessionId 带上下文）
   └── CustomerServiceTools（模型自主决定是否调用）
          ├── OrderService       订单 / 物流（PostgreSQL 表）
          ├── AfterSalePolicyService  售后资格判定（抓到的政策 → 规则）
          └── TicketService      售后单 / 转人工工单（PostgreSQL 表）
   ▼
回答（带 [1] 角标）+ sources + toolCalls
```

---

## 4. 快速开始

前置：JDK 21、Maven 3.9+、Docker、可用的 DeepSeek API Key、本机 Ollama（可选，装了才有向量检索）。

1. **配置模型**：项目根目录的 `local-config.yaml`（参见 `local-config.example.yaml`）

   ```yaml
   deepseek:
     api-key: sk-xxx
     base-url: https://api.deepseek.com
     chat-model: deepseek-chat
   ollama:
     base-url: http://127.0.0.1:11434
     embedding-model: qwen3-embedding
   ```

2. **准备向量模型**（可选，不装则自动降级为关键词检索）：

   ```bash
   ollama pull qwen3-embedding
   ```

3. **启动 PostgreSQL + pgvector**：

   ```bash
   cd customer-service
   docker compose up -d
   docker compose ps
   ```

   数据库映射到宿主机 `55432`，本地开发账号/密码均为 `customer_service` / `customer_service_dev`。
   数据保存在 Compose 命名卷中，容器重启不会丢失。首次启动应用时自动创建扩展和向量表。
   需要修改连接时，可在不入库的 `local-config.yaml` 中配置：

   ```yaml
   pgvector:
     jdbc-url: jdbc:postgresql://localhost:55432/customer_service
     username: customer_service
     password: customer_service_dev
   ```

4. **启动服务**（默认 8098）：

   ```bash
   mvn -pl customer-service spring-boot:run
   # 或在 IDE 里直接运行 CustomerServiceApplication
   ```

   首次启动会自动建表，并在表为空时把仓库里的 `data/` 种子数据导入数据库，日志类似：

   ```
   业务表已就绪：文档 / 订单 / 订单明细 / 运单 / 物流轨迹 / 工单
   已从本地种子文件导入：知识 25 篇、订单 8 个、运单 7 条、工单 2 张
   知识库索引完成：25 篇文档 / 48 个片段，模式 VECTOR
   ```

   之后启动只会看到 `pgvector 索引已是最新`（十几毫秒），不会重复导入、也不会重复生成向量。
   数据库会保存知识内容、切块参数及 Embedding 模型的指纹，任一变化才重建索引。

5. **打开聊天页**：<http://localhost:8098/> ，或调试接口：<http://localhost:8098/swagger-ui/index.html>

   页面右上角「接口」按钮会展开 REST 接口面板：左侧是接口清单（GET/POST + 路径 + 说明），
   点任意条目即发起真实调用，右侧显示状态码/耗时/格式化后的响应；面板里还会直接列出
   知识文档、订单（可一键查物流与售后资格）、工单，方便对照聊天回答验证后端数据。

> 仓库里带了抓好的知识文档与模拟业务数据，首次启动会自动导入数据库，所以**不联网也能演示**（抓取只是为了可复现）。

### 4.1 数据目录（只用于种子导入）

`customer-service.data-dir` 默认 `./data`，**只在数据库为空时**被种子导入读取一次。
为了避免「从仓库根启动（IDE 默认工作目录）时读到 `<repo>/data` 而不是模块自己的
`customer-service/data`」，相对路径会按下面顺序自动定位（见 [`DataDirectoryResolver`](src/main/java/org/aeryzhao/customerservice/config/DataDirectoryResolver.java:1)）：

1. 当前工作目录下的 `data-dir`
2. **模块根目录**下的 `data-dir`（模块根由启动类 code source 推断，`target/classes` 与 `target/*.jar` 都指向 `customer-service/`）
3. 当前工作目录下 `customer-service/data-dir`

启动日志会打印最终结果，例如：

```
o.a.c.config.DataDirectoryResolver : 数据目录：/Users/xxx/spring-ai-demo/customer-service/data（工作目录：/Users/xxx/spring-ai-demo）
```

`GET /api/knowledge/stats` 也会返回 `dataDir` / `documentTable` / `vectorTable` 等路径与索引信息，排查配置问题看这里最快。

---

## 5. 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/chat` | 同步问答，返回 `answer` / `sources` / `toolCalls` / `retrievalMode` |
| GET | `/api/chat/stream?message=&sessionId=` | SSE 流式问答（`meta` → `token`* → `done`） |
| GET | `/api/knowledge/documents` | 知识文档清单（不含正文） |
| GET | `/api/knowledge/stats` | 检索模式、文档/片段数、索引时间、向量表 |
| GET | `/api/knowledge/search?query=&topK=` | 只执行知识检索，不调用大模型，用于调试召回结果 |
| POST | `/api/knowledge/crawl?force=` | 重新抓取并重建索引 |
| POST | `/api/knowledge/reindex` | 只重建索引 |
| GET | `/api/orders`、`/api/orders/{orderNo}` | 模拟订单查询 |
| GET | `/api/orders/{orderNo}/logistics` | 物流轨迹 |
| GET | `/api/orders/{orderNo}/after-sale-eligibility` | 售后资格判定结果 |
| GET | `/api/tickets`、`/api/tickets/{ticketNo}` | 售后/转人工工单 |

> 页面右上「接口」按钮里同样可以调用下表所有接口（不必开 Swagger，也不必写 curl），
> 响应支持状态码、耗时与 JSON 美化；`POST /api/knowledge/reindex`、`crawl` 这类耗时操作
> 会禁用按钮并显示「重建中…/抓取中…」。

示例：

```bash
curl -s -X POST http://localhost:8098/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"sessionId":"demo-1","message":"我的订单 JD202610120001 还能七天无理由退货吗？"}'
```

返回（节选）：

```json
{
  "answer": "**可以退**：这单是 10 月 23 日签收的，现在还在 7 天无理由期内，最后期限是 **2026-10-30**……[1][2]",
  "retrievalMode": "VECTOR",
  "sources": [{"title": "京东自营商品售后", "source": "https://in.m.jd.com/help/app/ziyingshouhou.html", "score": 0.692}],
  "toolCalls": ["查询订单 JD202610120001", "判定售后资格 JD202610120001"]
}
```

---

## 6. 演示脚本（建议按顺序问）

模拟数据里准备了覆盖各种分支的订单（`customer_service_order` 表）：

| 订单号 | 场景 | 预期表现 |
| --- | --- | --- |
| `JD202610120001` | 手机，签收 2 天 | 可七天无理由退货，截止日期按签收日 +7 天算 |
| `JD202610090002` | 净化器，签收 10 天 | 超 7 天无理由，提示仍在 15 天换货期（需质量问题） |
| `JD202609280003` | 大闸蟹（生鲜），签收 20 天 | 品类排除 + 超期，引导转人工评估 |
| `JD202610240004` | 吹风机，已发货未签收 | 不能退货，可取消/拒收；物流轨迹可查 |
| `JD202610200007` | 内衣，签收 3 天 | 品类排除（贴身用品），说明质量问题另走换货 |
| `JD202610250005` | 图书，待发货 | 直接取消订单即可 |

可以这样聊：

1. `我的订单 JD202610120001 还能七天无理由退货吗？` → 工具查订单 + 政策引用
2. `那这单的物流到哪了？` → 记忆生效，自动复用上一轮订单号
3. `配送费怎么收？自提要钱吗？` → 纯知识库回答（带 `[1]` 角标）
4. `我要退货，订单 JD202610120001，原因是屏幕有坏点` → 自动建售后单，返回工单号
5. `我要投诉，请转人工` → 建人工工单（`GET /api/tickets` 可查）
6. `你们公司明天股价怎么样？` → 知识库没有的内容会坦白并转人工，不瞎编

---

## 7. 关键设计说明

### 7.1 为什么检索结果要编号，而不是塞进 user message

参考资料拼在 **system** 里（`CustomerServiceAgent.renderContext`），好处是：记忆里只留用户原话与回答，
不会把几百字的资料反复带进下一轮上下文；同时模型能按 `[1]` 角标指出依据，前端也能展示来源。

### 7.2 政策「文」到规则「码」

抓来的政策是自然语言，模型只负责解释，**能不能退的判定交给代码**：
`AfterSalePolicyService.judge()` 依据签收时间、订单状态、商品品类给出 `SUPPORTED / EXPIRED / EXCLUDED_CATEGORY / NOT_DELIVERED / CANCELLED`，
工具把这套结论喂给模型。这样即使模型漂移，也不会出现「系统说能退、实际超期」的幻觉。

### 7.3 检索降级

`KnowledgeIndexService` 有两种模式：

- `VECTOR`：Docker PostgreSQL/pgvector 持久化向量，embedding 来自 Ollama；标题和分类参与向量化，原始切片正文单独保存在元数据中
- `KEYWORD`： Ollama 或数据库不可用时自动降级，中文按二元组、英文按词做覆盖度打分

`GET /api/knowledge/stats` 会显示当前模式；发生降级时 `lastError` 给出原因。
当前 `qwen3-embedding` 输出 4096 维，超过 pgvector HNSW 的 2000 维上限，因此使用 `NONE` 精确检索；现有 48 个片段无需近似索引。

### 7.3.1 为什么把业务数据也搬进数据库

原先知识文档是 `data/knowledge/*.md`、订单是 `orders.json`、工单是 `tickets.json`，存在三个问题：
进程重启后内存状态丢失、并发写入互相覆盖、多实例部署时各读各的副本。

现在统一走 PostgreSQL：

- 仓储接口（`DocumentRepository` / `OrderRepository` / `TicketRepository`）隔离存储细节，服务层与工具层不感知 SQL
- 工单号由库内已有最大号推导，靠主键冲突重试处理并发，不再用进程内自增
- 本地文件退化为一次性种子数据，数据库成为唯一真源

真实项目里把 `OrderRepository` 的实现换成订单中心 / 物流网关调用即可，工具定义和提示词都不用改。

### 7.4 SSE 事件协议

```
event:meta   data:{"sessionId":"...","retrievalMode":"VECTOR","sources":[...]}
event:token  data:逐段增量文本
event:done   data:{"toolCalls":["查询订单 JD...","判定售后资格 JD..."]}
event:error  data:{"message":"..."}
```

### 7.5 Mock 与真实业务的分界线

`OrderService` 只依赖 `data/*.json`，真实项目里把这一层换成订单中心/物流网关调用即可，
prompt、工具 schema、售后规则都不需要改。

---

## 8. 测试

```bash
mvn -pl customer-service test
```

31 个用例，均不依赖网络、数据库与大模型（仓储用内存实现替身）：

- `DocumentChunkerTest`：切块长度、重叠、空文本
- `ChunkRecordTest`：切片 id 稳定性与元数据继承
- `KnowledgeStoreTest`：front matter 解析与兜底
- `LegacyFileSeederTest`：空库导入、重复启动不覆盖、缺文件不报错
- `OrderServiceTest`：订单查询、手机号后四位、物流关联
- `TicketServiceTest`：工单号递增、冲突重试、按会话过滤
- `AfterSalePolicyServiceTest`：可退、超期、品类排除、未签收、已取消、订单不存在

> 本机若因内网镜像缺少 surefire 依赖导致 `mvn test` 失败，可加 `-Dmaven-surefire-plugin.version=3.5.4`。

---

## 9. 常见问题

| 现象 | 原因与处理 |
| --- | --- |
| 启动告警「向量索引不可用，已降级为关键词检索」 | 先确认 `cd customer-service && docker compose up -d`，再检查 Ollama；恢复后调 `POST /api/knowledge/reindex` |
| 数据库连接失败 | 检查容器 `docker compose ps`，默认 JDBC 地址为 `jdbc:postgresql://localhost:55432/customer_service` |
| 更换 Embedding 模型后报错 | 新模型维度若不同，需要备份后重建向量表；不能只改模型名继续复用旧向量 |
| `/api/knowledge/stats` 里 `documents=0` | `customer_service_document` 表为空，执行 `POST /api/knowledge/crawl?force=true` 抓取 |
| 启动日志「数据目录：…」指向仓库根 | 只影响种子导入。数据目录自动定位模块目录；必要时用绝对路径配置 `customer-service.data-dir` |
| 抓取报 `PKIX path building failed` | 目标站点证书链不在 JDK 信任库；把 `customer-service.crawl.lenient-tls` 设为 `true`（默认已开） |
| 抓取某页「正文为空」 | 页面改版或正文是图片流程图；在 `sources.json` 里调整或删除该源 |
| 回答里没有角标 | 该问题没命中知识库（如闲聊），模型应转人工；可调大 `customer-service.top-k` |
| 想换知识库 | 改 `sources.json`（可加自定义站点与抽取器）→ `POST /api/knowledge/crawl?force=true` |
