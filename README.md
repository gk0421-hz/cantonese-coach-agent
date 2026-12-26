# 粤语学习教练 Agent

一个面向粤语声调学习场景的后端 Agent 项目。Java 后端负责认证、会话、学习画像、工具调用、待确认操作和审计记录；大模型负责理解意图与组织回答。默认提供离线规则引擎，不配置模型密钥也能运行和演示；配置任意 OpenAI 兼容接口后切换为真实 Tool Calling 循环。

## 解决的问题

通用聊天机器人可以解释概念，但不知道学习者最近哪一声得分低，也不能可靠地执行学习计划。本项目把“学习数据、发音知识、操作工具”接入 Agent：

- 查询最近一次评测和六声分数。
- 分析最低分声调并生成针对性练习。
- 从粤语声调知识库检索规则，并引用 `KB-xxx` 来源。
- 生成多日学习计划，但先进入 `PENDING`，用户确认后才保存。
- 保存打卡、会话、消息和每次工具调用记录。
- 对确认操作进行归属校验和幂等处理。

## 技术栈

- Java 17、Spring Boot 3.5、Spring MVC、Bean Validation
- MyBatis 3、H2（默认本地演示）、MySQL 8（生产配置）
- OpenAI 兼容 Chat Completions Tool Calling、Java `HttpClient`
- 自建轻量知识检索、规则规划器兜底
- BCrypt 密码哈希、随机不透明会话令牌、用户数据隔离
- JUnit 5、MockMvc、Mockito 风格的本地模拟模型服务、AssertJ
- Maven、Git、Docker Compose

## 总体架构

```mermaid
flowchart LR
    U[用户/前端] -->|Bearer Token| A[认证与会话隔离]
    A --> C[AgentService]
    C --> P[Tool Calling Planner]
    C --> R[RuleBasedPlanner 兜底]
    P -->|工具 Schema / Tool Result| M[OpenAI 兼容模型]
    P --> T[ToolRegistry]
    R --> T
    T --> L[学习画像与成绩]
    T --> K[粤语知识库]
    T --> Q[练习计划与打卡]
    T --> X[待确认操作]
    L --> DB[(H2 / MySQL)]
    Q --> DB
    X --> DB
    C --> DB
```

## Agent 执行循环

1. 校验登录令牌，从令牌得到当前用户。
2. 新建或读取会话，保存用户消息。
3. 将系统提示、历史消息、用户问题和工具 Schema 发送给 OpenAI 兼容模型。
4. 模型返回 `tool_calls` 后，Java 侧校验工具名和参数并执行。
5. 将工具结果作为 `role=tool` 消息回传模型。
6. 模型生成最终回答；达到最大步数或上游失败时使用规则引擎兜底。
7. 保存助手消息、工具参数、结果、状态和执行耗时。

涉及写操作的学习计划采用 Human-in-the-loop：

- `propose_study_plan` 只生成 `confirmationId`，不会创建计划。
- `POST /api/agent/confirm` 校验操作属于当前用户且未过期。
- 先通过条件更新把 `PENDING` 抢占为 `PROCESSING`，再创建计划和每日任务。
- 成功后写入 `EXECUTED` 和结果快照；重复确认直接返回同一结果。
- 失败由事务回滚，不能出现“确认记录成功但计划没有创建”的半完成状态。

## 项目结构

```text
src/main/java/com/gongkun/cantoneseagent
├── agent          Agent 编排、工具注册、OpenAI 兼容客户端、规则规划器
├── auth           注册、登录、会话、当前用户
├── common         统一异常与错误响应
├── config         配置属性、拦截器注册、演示数据
├── knowledge      自建粤语知识库与检索
├── learner        学习画像、六声评测、薄弱项、计划、打卡
├── persistence    MyBatis Mapper
├── security       请求级用户上下文
└── web            健康检查
```

数据库表定义见 [`src/main/resources/schema.sql`](src/main/resources/schema.sql)。

## 快速运行

### 环境

- JDK 17
- Maven 3.9+（可选，仓库已经包含可执行 Jar）
- Docker（仅切换 MySQL 时需要）

### 直接运行打包结果

```powershell
java -jar target/cantonese-coach-agent-0.1.0-SNAPSHOT.jar
```

如果系统默认 `java` 不是 17，可以使用项目脚本：

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1
```

默认地址：`http://localhost:8080`

健康检查：

```bash
curl http://localhost:8080/api/health
```

默认演示账号：

```text
用户名：demo
密码：demo123
```

演示数据包含两次评测，最新一次第三声为 58 分、第四声为 66 分、第六声为 69 分，因此 Agent 会优先定位第三声和低降/低平混淆问题。

## 演示流程

### 1. 登录

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"demo","password":"demo123"}'
```

响应中的 `token` 用于后续请求：

```text
Authorization: Bearer <token>
```

### 2. 让 Agent 分析薄弱声调

```bash
curl -X POST http://localhost:8080/api/agent/chat \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"message":"请帮我分析我的薄弱声调"}'
```

离线模式会调用：

```text
get_weaknesses
recommend_practice
search_knowledge
```

响应中包含逐条工具结果，以及带 `[KB-xxx]` 编号的知识引用。

### 3. 暂存学习计划

```bash
curl -X POST http://localhost:8080/api/agent/chat \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"conversationId":"<上一步的会话编号>","message":"请帮我制定7天学习计划"}'
```

此时只生成 `pendingAction.confirmationId`，`GET /api/learner/plans` 仍然为空。

### 4. 确认后正式创建计划

```bash
curl -X POST http://localhost:8080/api/agent/confirm \
  -H "Authorization: Bearer <token>" \
  -H "Content-Type: application/json" \
  -d '{"confirmationId":"<上一步的确认编号>"}'
```

返回 `status=EXECUTED` 和包含7天练习任务的计划。重复提交同一个确认编号会返回同一计划编号，不会重复创建。

### 5. 查询会话与审计记录

```bash
curl http://localhost:8080/api/agent/conversations \
  -H "Authorization: Bearer <token>"

curl http://localhost:8080/api/agent/conversations/<会话编号> \
  -H "Authorization: Bearer <token>"
```

## 主要接口

| 方法 | 路径 | 用途 |
|---|---|---|
| POST | `/api/auth/register` | 注册并创建学习画像 |
| POST | `/api/auth/login` | 登录并创建会话令牌 |
| POST | `/api/auth/logout` | 注销并删除当前会话 |
| GET/PUT | `/api/learner/profile` | 查询或更新学习目标 |
| POST/GET | `/api/learner/assessments` | 保存或查询评测 |
| GET | `/api/learner/weaknesses` | 六声得分升序与练习提示 |
| GET | `/api/knowledge/search?q=...` | 检索知识库 |
| POST | `/api/agent/chat` | Agent 对话与工具调用 |
| POST | `/api/agent/confirm` | 确认待执行操作 |
| GET | `/api/agent/conversations` | 当前用户会话列表 |
| GET | `/api/agent/conversations/{id}` | 消息与工具审计记录 |
| POST/GET | `/api/learner/check-ins` | 学习打卡 |

## 接入真实大模型

任意支持 OpenAI Chat Completions `tools/function calling` 的兼容服务都可以。服务端要求模型支持 `tools`、`tool_calls` 和 `role=tool`。

PowerShell 示例：

```powershell
$env:AGENT_LLM_ENABLED="true"
$env:AGENT_LLM_BASE_URL="https://api.openai.com/v1"
$env:AGENT_LLM_API_KEY="你的密钥"
$env:AGENT_LLM_MODEL="gpt-4.1-mini"
java -jar target/cantonese-coach-agent-0.1.0-SNAPSHOT.jar
```

本地兼容服务也可以，例如部署在 Ollama 的 OpenAI 兼容端点：

```powershell
$env:AGENT_LLM_ENABLED="true"
$env:AGENT_LLM_BASE_URL="http://localhost:11434/v1"
$env:AGENT_LLM_API_KEY="ollama"
$env:AGENT_LLM_MODEL="qwen2.5:7b"
```

模型名称取决于本机已经拉取的模型。无论使用哪个模型，工具定义、执行、权限校验、确认和审计都留在 Java 后端，不能由模型直接访问数据库。

## 切换 MySQL

启动数据库：

```powershell
docker compose up -d
```

运行 MySQL 配置档：

```powershell
java -jar target/cantonese-coach-agent-0.1.0-SNAPSHOT.jar --spring.profiles.active=mysql
```

默认连接 `jdbc:mysql://localhost:3306/cantonese_agent`，用户名 `agent`，密码 `agent123`。可用 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 覆盖。

## 测试

```powershell
mvn test
```

当前9个测试覆盖：

- 规则规划器对诊断、计划、打卡等意图的路由。
- 自建知识库对声调、入声和韵音韵尾的检索排序。
- 登录、薄弱项、Agent 对话、计划暂存、确认、幂等和跨用户隔离。
- 模拟 OpenAI 兼容服务的两轮 Tool Calling：先返回 `tool_calls`，再消费 `role=tool` 结果生成回答。
- 评测保存、打卡和当前用户隔离。

本次构建结果：`Tests run: 9, Failures: 0, Errors: 0, Skipped: 0`。

## 当前边界与后续演进

- 当前知识库为轻量文本检索，适合本地演示；数据增大后可替换为 Embedding + Qdrant/MySQL 向量检索，但应保留引用和离线评估集。
- 当前会话令牌是不透明令牌 + 数据库哈希，适合单服务；多实例可迁移到 Redis 或签名 JWT。
- 表格行级并发已通过 `PROCESSING` 条件更新解决重复确认；高并发部署可增加 Redis 分布式锁和独立任务队列。
- 下一步可以把现有 Python 声调评测 HTTP 服务封装为第9个工具 `evaluate_pronunciation`，形成真正的“评测—诊断—练习—复测”闭环。

