package com.gongkun.cantoneseagent.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gongkun.cantoneseagent.common.ApiException;
import com.gongkun.cantoneseagent.domain.AgentMessage;
import com.gongkun.cantoneseagent.domain.Assessment;
import com.gongkun.cantoneseagent.domain.LearnerProfile;
import com.gongkun.cantoneseagent.domain.PendingAction;
import com.gongkun.cantoneseagent.knowledge.KnowledgeService;
import com.gongkun.cantoneseagent.learner.LearnerService;
import com.gongkun.cantoneseagent.persistence.AgentMapper;
import com.gongkun.cantoneseagent.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.HashSet;

@Service
public class AgentService {

    private static final Logger log = LoggerFactory.getLogger(AgentService.class);
    private static final String SYSTEM_PROMPT = """
            你是“粤语学习教练 Agent”，服务对象是正在学习粤语声调的学生。
            你必须基于工具返回的数据回答，不得编造评测分数、学习记录或知识库规则。
            涉及发音规则时优先调用 search_knowledge，并在回答中引用 KB 编号。
            调整或创建学习计划前必须先调用 propose_study_plan 获取 confirmationId，
            明确告诉用户方案尚未保存，只有用户调用确认接口后才视为创建成功。
            回答要具体、简洁、可执行；用户只问概念时不必强行查询学习数据。
            """;

    private final AgentMapper agentMapper;
    private final ToolRegistry toolRegistry;
    private final RuleBasedPlanner ruleBasedPlanner;
    private final OpenAiCompatibleClient llmClient;
    private final ObjectMapper objectMapper;
    private final AppProperties properties;
    private final LearnerService learnerService;

    public AgentService(
            AgentMapper agentMapper,
            ToolRegistry toolRegistry,
            RuleBasedPlanner ruleBasedPlanner,
            OpenAiCompatibleClient llmClient,
            ObjectMapper objectMapper,
            AppProperties properties,
            LearnerService learnerService) {
        this.agentMapper = agentMapper;
        this.toolRegistry = toolRegistry;
        this.ruleBasedPlanner = ruleBasedPlanner;
        this.llmClient = llmClient;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.learnerService = learnerService;
    }

    public ChatResponse chat(long userId, ChatCommand command) {
        String conversationId = prepareConversation(userId, command.conversationId(), command.message());
        List<AgentMessage> history = loadHistory(conversationId);

        AgentMessage userMessage = new AgentMessage();
        userMessage.conversationId = conversationId;
        userMessage.role = "user";
        userMessage.content = command.message().trim();
        agentMapper.insertMessage(userMessage);

        List<ToolExecution> executions;
        String reply;
        if (llmClient.isEnabled()) {
            try {
                LlmResult llmResult = runLlmLoop(userId, conversationId, history, userMessage.content);
                executions = llmResult.executions();
                reply = llmResult.reply();
            } catch (RuntimeException ex) {
                log.warn("LLM loop failed, falling back to deterministic planner: {}", ex.getMessage());
                executions = runRuleBased(userId, conversationId, userMessage.content);
                reply = composeReply(executions);
            }
        } else {
            executions = runRuleBased(userId, conversationId, userMessage.content);
            reply = composeReply(executions);
        }

        AgentMessage assistantMessage = new AgentMessage();
        assistantMessage.conversationId = conversationId;
        assistantMessage.role = "assistant";
        assistantMessage.content = reply;
        agentMapper.insertMessage(assistantMessage);

        for (ToolExecution execution : executions) {
            persistToolCall(conversationId, assistantMessage.id, execution);
        }
        agentMapper.touchConversation(conversationId, userId);

        PendingView pending = findPending(executions);
        List<ToolCallView> toolCalls = executions.stream()
                .map(item -> new ToolCallView(
                        item.name(), item.arguments(), item.result(), item.status(), item.durationMs()))
                .toList();
        return new ChatResponse(
                conversationId,
                reply,
                llmClient.isEnabled() ? "TOOL_CALLING_LLM" : "RULE_BASED_FALLBACK",
                toolCalls,
                pending);
    }

    public List<Map<String, Object>> conversations(long userId) {
        return agentMapper.findConversations(userId);
    }

    public ConversationDetail conversation(long userId, String conversationId) {
        Map<String, Object> conversation = agentMapper.findConversation(conversationId, userId);
        if (conversation == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", "会话不存在");
        }
        List<AgentMessage> messages = new ArrayList<>(agentMapper.findRecentMessagesDesc(conversationId, 100));
        Collections.reverse(messages);
        List<Map<String, Object>> toolCalls = new ArrayList<>(agentMapper.findToolCalls(conversationId, 100));
        Collections.reverse(toolCalls);
        return new ConversationDetail(conversation, messages, toolCalls);
    }

    @Transactional
    public ConfirmResponse confirm(long userId, String confirmationId) {
        agentMapper.expirePendingActions(userId);
        PendingAction action = agentMapper.findPendingAction(confirmationId, userId);
        if (action == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "PENDING_ACTION_NOT_FOUND", "待确认操作不存在");
        }
        if ("EXECUTED".equals(action.status) && action.resultJson != null) {
            return completedResponse(action, parseMap(action.resultJson));
        }
        if (!"PENDING".equals(action.status)) {
            throw new ApiException(HttpStatus.CONFLICT, "PENDING_ACTION_UNAVAILABLE", "该操作已失效或正在处理");
        }
        if (agentMapper.claimPendingAction(confirmationId, userId) != 1) {
            PendingAction latest = agentMapper.findPendingAction(confirmationId, userId);
            if (latest != null && "EXECUTED".equals(latest.status) && latest.resultJson != null) {
                return completedResponse(latest, parseMap(latest.resultJson));
            }
            throw new ApiException(HttpStatus.CONFLICT, "PENDING_ACTION_CONFLICT", "该操作已被处理，请勿重复提交");
        }

        Object result = executeConfirmedAction(userId, action);
        Map<String, Object> resultMap = objectMapper.convertValue(result, new TypeReference<>() {
        });
        String resultJson = json(resultMap);
        if (agentMapper.markPendingExecuted(confirmationId, userId, resultJson) != 1) {
            throw new ApiException(HttpStatus.CONFLICT, "PENDING_ACTION_CONFLICT", "确认操作状态已变化");
        }

        AgentMessage message = new AgentMessage();
        message.conversationId = action.conversationId;
        message.role = "assistant";
        message.content = "已确认并创建学习计划，计划编号为 " + resultMap.get("id") + "。";
        agentMapper.insertMessage(message);
        agentMapper.touchConversation(action.conversationId, userId);
        return completedResponse(action, resultMap);
    }

    private Object executeConfirmedAction(long userId, PendingAction action) {
        if (!"CREATE_STUDY_PLAN".equals(action.actionType)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_ACTION", "不支持的待确认操作");
        }
        JsonNode payload = readTree(action.payloadJson);
        String goal = payload.path("goal").asText("围绕薄弱声调完成每日练习");
        int days = payload.path("days").asInt(7);
        return learnerService.createPlanFromPayload(userId, goal, days);
    }

    private ConfirmResponse completedResponse(PendingAction action, Map<String, Object> result) {
        return new ConfirmResponse(
                action.id,
                "EXECUTED",
                "已确认并执行，计划已保存。",
                result);
    }

    private List<ToolExecution> runRuleBased(long userId, String conversationId, String message) {
        List<ToolExecution> executions = new ArrayList<>();
        for (ToolInvocation invocation : ruleBasedPlanner.plan(message)) {
            executions.add(executeSafely(userId, conversationId, invocation));
        }
        return executions;
    }

    private LlmResult runLlmLoop(
            long userId,
            String conversationId,
            List<AgentMessage> history,
            String userMessage) {
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", SYSTEM_PROMPT));
        for (AgentMessage old : history) {
            if ("user".equals(old.role) || "assistant".equals(old.role)) {
                messages.add(Map.of("role", old.role, "content", old.content));
            }
        }
        messages.add(Map.of("role", "user", "content", userMessage));

        List<ToolDefinition> definitions = toolRegistry.definitions();
        List<ToolExecution> executions = new ArrayList<>();
        Set<String> executedInTurn = new HashSet<>();
        int maxSteps = Math.max(1, properties.llm().maxSteps());

        for (int step = 0; step < maxSteps; step++) {
            JsonNode assistant;
            try {
                assistant = llmClient.complete(messages, definitions);
            } catch (RuntimeException ex) {
                if (!executions.isEmpty()) {
                    log.warn("LLM failed after tool execution, returning deterministic composition: {}",
                            ex.getMessage());
                    return new LlmResult(composeReply(executions), executions);
                }
                throw ex;
            }
            JsonNode toolCalls = assistant.path("tool_calls");
            if (toolCalls.isArray() && !toolCalls.isEmpty()) {
                messages.add(objectMapper.convertValue(assistant, new TypeReference<>() {
                }));
                for (JsonNode call : toolCalls) {
                    String callId = call.path("id").asText("call-" + step);
                    String name = call.path("function").path("name").asText();
                    Map<String, Object> arguments = parseArguments(
                            call.path("function").path("arguments").asText("{}"));
                    String signature = name + ":" + json(arguments);
                    ToolExecution execution;
                    if (!executedInTurn.add(signature)) {
                        execution = new ToolExecution(
                                name,
                                arguments,
                                Map.of("error", "同一工具和参数已在本轮执行，请使用已有结果"),
                                "SKIPPED_DUPLICATE",
                                0);
                    } else {
                        execution = executeSafely(
                                userId,
                                conversationId,
                                new ToolInvocation(name, arguments));
                        executions.add(execution);
                    }
                    Map<String, Object> toolMessage = new LinkedHashMap<>();
                    toolMessage.put("role", "tool");
                    toolMessage.put("tool_call_id", callId);
                    toolMessage.put("content", json(execution.result()));
                    messages.add(toolMessage);
                }
                continue;
            }
            String content = assistant.path("content").asText("").trim();
            if (!content.isEmpty()) {
                return new LlmResult(content, executions);
            }
        }
        String fallback = executions.isEmpty()
                ? "暂时没有得到有效结果，请换一种说法再试一次。"
                : composeReply(executions);
        return new LlmResult(fallback, executions);
    }

    private ToolExecution executeSafely(long userId, String conversationId, ToolInvocation invocation) {
        long start = System.nanoTime();
        try {
            Object result = toolRegistry.execute(
                    userId, conversationId, invocation.name(), invocation.arguments());
            return new ToolExecution(
                    invocation.name(),
                    invocation.arguments(),
                    result,
                    "SUCCESS",
                    elapsedMs(start));
        } catch (RuntimeException ex) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("error", ex.getMessage() == null ? "工具执行失败" : ex.getMessage());
            if (ex instanceof ApiException api) {
                error.put("code", api.getCode());
            }
            return new ToolExecution(
                    invocation.name(),
                    invocation.arguments(),
                    error,
                    "FAILED",
                    elapsedMs(start));
        }
    }

    private static long elapsedMs(long startNanos) {
        return Math.max(0, (System.nanoTime() - startNanos) / 1_000_000);
    }

    private String composeReply(List<ToolExecution> executions) {
        StringBuilder reply = new StringBuilder();
        for (ToolExecution execution : executions) {
            if (!"SUCCESS".equals(execution.status())) {
                Map<?, ?> error = execution.result() instanceof Map<?, ?> map ? map : Map.of();
                if (reply.length() > 0) {
                    reply.append('\n');
                }
                reply.append("暂时无法完成“").append(execution.name()).append("”：")
                        .append(error.get("error") == null ? "服务暂不可用" : error.get("error"));
                continue;
            }
            Object value = execution.result();
            switch (execution.name()) {
                case "get_learner_profile" -> {
                    LearnerProfile profile = (LearnerProfile) value;
                    append(reply, "你的学习目标是“" + profile.target + "”，当前水平为“"
                            + profile.currentLevel + "”，建议每天练习" + profile.dailyMinutes + "分钟。");
                }
                case "get_latest_assessment" -> {
                    Assessment assessment = (Assessment) value;
                    append(reply, "最近一次评测总分是 " + assessment.overallScore
                            + " 分。六声得分分别为：第一声" + assessment.tone1Score
                            + "、第二声" + assessment.tone2Score + "、第三声" + assessment.tone3Score
                            + "、第四声" + assessment.tone4Score + "、第五声" + assessment.tone5Score
                            + "、第六声" + assessment.tone6Score + "。");
                }
                case "get_weaknesses" -> append(reply, weaknessText(value));
                case "search_knowledge" -> append(reply, knowledgeText(value));
                case "recommend_practice" -> append(reply, recommendationText(value));
                case "propose_study_plan" -> append(reply, planProposalText(value));
                case "get_active_plan" -> append(reply, planListText(value));
                case "record_check_in" -> append(reply, "打卡已经记录成功，继续保持每天练习的习惯。");
                default -> append(reply, "工具 " + execution.name() + " 已执行完成。");
            }
        }
        if (reply.length() == 0) {
            return "我可以帮你分析粤语声调成绩、检索发音规则、推荐练习或制定学习计划。";
        }
        return reply.toString();
    }

    private static String weaknessText(Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return "已读取薄弱项。";
        }
        Object summary = map.get("summary");
        return summary == null ? "已分析薄弱声调。" : summary + "。建议优先练习最低分声调。";
    }

    @SuppressWarnings("unchecked")
    private static String knowledgeText(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return "知识库中没有找到足够相关的内容，可以换用更具体的声调或韵尾关键词。";
        }
        StringBuilder text = new StringBuilder("知识库依据：");
        int count = 0;
        for (Object item : list) {
            if (item instanceof KnowledgeService.SearchResult result) {
                count++;
                text.append("\n").append(count).append(". [").append(result.id()).append("] ")
                        .append(result.title()).append("：").append(result.excerpt());
                if (count >= 3) {
                    break;
                }
            }
        }
        return text.toString();
    }

    private static String recommendationText(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return "暂时没有可推荐的练习。";
        }
        StringBuilder text = new StringBuilder("针对性练习：");
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                text.append("\n- ").append(map.get("tone")).append("：")
                        .append(map.get("tip")).append("。")
                        .append(map.get("practice"));
            }
        }
        return text.toString();
    }

    private static String planProposalText(Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return "学习计划方案已生成，等待你确认。";
        }
        return "已生成学习计划方案：" + map.get("preview")
                + "\n确认编号：" + map.get("confirmationId")
                + "。方案目前尚未保存，请在10分钟内确认；确认后才会正式创建计划。";
    }

    private static String planListText(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return "你目前还没有已保存的学习计划。";
        }
        StringBuilder text = new StringBuilder("已保存的学习计划：");
        for (Object item : list) {
            if (item instanceof LearnerService.PlanView plan) {
                text.append("\n- 计划").append(plan.id()).append("：").append(plan.title())
                        .append("，共").append(plan.days()).append("天，状态")
                        .append(plan.status());
            }
        }
        return text.toString();
    }

    private static void append(StringBuilder builder, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (builder.length() > 0) {
            builder.append('\n');
        }
        builder.append(text);
    }

    private String prepareConversation(long userId, String requestedId, String message) {
        if (requestedId != null && !requestedId.isBlank()) {
            if (agentMapper.findConversation(requestedId, userId) == null) {
                throw new ApiException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", "会话不存在");
            }
            return requestedId;
        }
        String id = UUID.randomUUID().toString();
        String title = message.trim().replaceAll("\\s+", " ");
        if (title.length() > 28) {
            title = title.substring(0, 28) + "...";
        }
        agentMapper.insertConversation(id, userId, title);
        return id;
    }

    private List<AgentMessage> loadHistory(String conversationId) {
        List<AgentMessage> history = new ArrayList<>(
                agentMapper.findRecentMessagesDesc(conversationId, 12));
        Collections.reverse(history);
        return history;
    }

    private void persistToolCall(String conversationId, long messageId, ToolExecution execution) {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("conversationId", conversationId);
        record.put("messageId", messageId);
        record.put("toolName", execution.name());
        record.put("argumentsJson", json(execution.arguments()));
        record.put("resultJson", json(execution.result()));
        record.put("status", execution.status());
        record.put("durationMs", execution.durationMs());
        agentMapper.insertToolCall(record);
    }

    private PendingView findPending(List<ToolExecution> executions) {
        for (ToolExecution execution : executions) {
            if ("propose_study_plan".equals(execution.name())
                    && execution.result() instanceof Map<?, ?> map
                    && map.get("confirmationId") != null) {
                return new PendingView(
                        String.valueOf(map.get("confirmationId")),
                        String.valueOf(map.get("status")),
                        String.valueOf(map.get("expiresAt")));
            }
        }
        return null;
    }

    private Map<String, Object> parseArguments(String argumentsText) {
        if (argumentsText == null || argumentsText.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(argumentsText, new TypeReference<>() {
            });
        } catch (JsonProcessingException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TOOL_ARGUMENTS", "大模型返回了无效的工具参数");
        }
    }

    private Map<String, Object> parseMap(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored action result is invalid JSON", ex);
        }
    }

    private JsonNode readTree(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored pending action payload is invalid JSON", ex);
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize agent data", ex);
        }
    }

    private record LlmResult(String reply, List<ToolExecution> executions) {
    }

    public record ChatCommand(String conversationId, String message) {
    }

    public record ToolCallView(
            String name,
            Map<String, Object> arguments,
            Object result,
            String status,
            long durationMs) {
    }

    public record PendingView(String confirmationId, String status, String expiresAt) {
    }

    public record ChatResponse(
            String conversationId,
            String reply,
            String engine,
            List<ToolCallView> toolCalls,
            PendingView pendingAction) {
    }

    public record ConfirmResponse(
            String confirmationId,
            String status,
            String message,
            Map<String, Object> result) {
    }

    public record ConversationDetail(
            Map<String, Object> conversation,
            List<AgentMessage> messages,
            List<Map<String, Object>> toolCalls) {
    }
}
