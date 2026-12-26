# 架构与关键设计

## 模块职责

- `auth`：注册、登录、注销、BCrypt 密码哈希、随机会话令牌。数据库只保存令牌 SHA-256，不保存明文。
- `learner`：学习画像、最近评测、六声排序、薄弱项、练习计划、打卡。
- `knowledge`：14 条粤语发音知识，中文二元切分与标题/正文加权检索，返回来源编号。
- `agent`：工具定义、工具注册、规则规划、OpenAI 兼容 Tool Calling 循环、消息和工具日志。
- `persistence`：MyBatis 注解 Mapper，SQL 可读且没有引入额外 XML 复杂度。
- `security`：拦截器把令牌解析为用户编号，通过 `ThreadLocal` 提供给控制器，请求结束清理。

## 对话时序

```mermaid
sequenceDiagram
    participant U as 用户
    participant API as AgentController
    participant S as AgentService
    participant M as OpenAI兼容模型
    participant T as ToolRegistry
    participant DB as MySQL/H2

    U->>API: POST /api/agent/chat
    API->>S: userId + message
    S->>DB: 保存user消息
    S->>M: system + history + tools
    M-->>S: tool_calls[get_weaknesses]
    S->>T: execute(get_weaknesses)
    T->>DB: 查询评测
    DB-->>T: 六声分数
    T-->>S: 工具结果
    S->>M: role=tool + result
    M-->>S: final assistant content
    S->>DB: 保存assistant消息和工具审计
    S-->>U: reply + toolCalls + pendingAction
```

## 计划确认的一致性

1. `propose_study_plan` 将方案写入 `pending_action`，状态为 `PENDING`，10分钟后过期。
2. 确认时先执行：

   ```sql
   UPDATE pending_action
   SET status = 'PROCESSING'
   WHERE id = ? AND user_id = ?
     AND status = 'PENDING' AND expires_at > CURRENT_TIMESTAMP
   ```

3. 只有受影响行数为1的请求可以创建计划和计划项。
4. 同一个事务完成计划创建、子任务写入和状态改为 `EXECUTED`。
5. 后续重复请求读取 `result_json` 返回原结果，不重复插入。
6. 任何异常触发事务回滚，`PROCESSING` 不会单独提交。

## 安全设计

- 每个查询和更新都显式带 `user_id`，不能通过猜测 UUID 读取其他用户会话或确认其他用户计划。
- 模型只能返回工具名和参数；工具执行、参数类型转换、权限控制和数据库访问全部由 Java 代码完成。
- 创建学习计划属于写操作，先暂存再确认。模型提示词不能绕过服务端状态机。
- 密码使用 BCrypt；令牌使用安全随机数，数据库保存哈希。
- 全局异常处理不向客户端返回堆栈和 SQL。

## 离线模式与真实模型

离线模式使用 `RuleBasedPlanner`，优点是测试确定、无需密钥、网络不可用时仍可演示。真实模型模式运行相同的 `ToolRegistry`，只是规划与语言组织交给模型。上游异常、超时或返回无效内容时自动降级到规则流程，并记录告警。

## 可观测性与演进

当前 `agent_tool_call` 保存工具名、参数、结果、状态和耗时，`pending_action` 保存确认生命周期。后续可以增加 Micrometer 指标、Trace ID、模型 Token 用量和按天成本聚合。生产部署可把本地知识检索升级为混合检索（BM25 + 向量），用固定评估集衡量召回率和任务完成率。

