package com.gongkun.cantoneseagent.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gongkun.cantoneseagent.common.ApiException;
import com.gongkun.cantoneseagent.domain.PendingAction;
import com.gongkun.cantoneseagent.knowledge.KnowledgeService;
import com.gongkun.cantoneseagent.learner.LearnerService;
import com.gongkun.cantoneseagent.persistence.AgentMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class ToolRegistry {

    private final LearnerService learnerService;
    private final KnowledgeService knowledgeService;
    private final AgentMapper agentMapper;
    private final ObjectMapper objectMapper;

    public ToolRegistry(
            LearnerService learnerService,
            KnowledgeService knowledgeService,
            AgentMapper agentMapper,
            ObjectMapper objectMapper) {
        this.learnerService = learnerService;
        this.knowledgeService = knowledgeService;
        this.agentMapper = agentMapper;
        this.objectMapper = objectMapper;
    }

    public List<ToolDefinition> definitions() {
        return List.of(
                new ToolDefinition(
                        "get_learner_profile",
                        "读取当前用户的学习目标、当前水平和每日学习时长。",
                        schema("""
                                {"type":"object","properties":{}}
                                """)),
                new ToolDefinition(
                        "get_latest_assessment",
                        "查询当前用户最近一次粤语声调评测的总体分数、六声分数和系统建议。",
                        schema("""
                                {"type":"object","properties":{}}
                                """)),
                new ToolDefinition(
                        "get_weaknesses",
                        "按得分从低到高分析当前用户最近一次评测中的薄弱声调。",
                        schema("""
                                {"type":"object","properties":{}}
                                """)),
                new ToolDefinition(
                        "search_knowledge",
                        "从自建粤语声调知识库检索发音规则、易错对比和练习方法，并在回答中引用返回的编号。",
                        schema("""
                                {
                                  "type": "object",
                                  "properties": {
                                    "query": {"type": "string", "description": "要检索的粤语发音或训练问题"},
                                    "limit": {"type": "integer", "minimum": 1, "maximum": 5, "default": 3}
                                  },
                                  "required": ["query"]
                                }
                                """)),
                new ToolDefinition(
                        "recommend_practice",
                        "根据用户薄弱声调生成具体练习建议，可指定一个声调重点。",
                        schema("""
                                {
                                  "type": "object",
                                  "properties": {
                                    "focus": {"type": "string", "description": "可选，例如第三声或低平调"}
                                  }
                                }
                                """)),
                new ToolDefinition(
                        "propose_study_plan",
                        "为当前用户拟定多日学习计划。该工具只生成待确认方案，不会直接保存计划；用户确认后才正式创建。",
                        schema("""
                                {
                                  "type": "object",
                                  "properties": {
                                    "goal": {"type": "string", "description": "学习目标"},
                                    "days": {"type": "integer", "minimum": 3, "maximum": 14, "default": 7}
                                  },
                                  "required": ["goal"]
                                }
                                """)),
                new ToolDefinition(
                        "get_active_plan",
                        "查询当前用户已经确认并保存的练习计划摘要。",
                        schema("""
                                {"type":"object","properties":{}}
                                """)),
                new ToolDefinition(
                        "record_check_in",
                        "为当前用户记录一次学习打卡，可关联已有计划。",
                        schema("""
                                {
                                  "type": "object",
                                  "properties": {
                                    "planId": {"type": "integer", "description": "可选，练习计划编号"},
                                    "note": {"type": "string", "description": "打卡内容"}
                                  },
                                  "required": ["note"]
                                }
                                """)));
    }

    public Object execute(
            long userId,
            String conversationId,
            String name,
            Map<String, Object> arguments) {
        Map<String, Object> safeArgs = arguments == null ? Map.of() : arguments;
        return switch (name) {
            case "get_learner_profile" -> learnerService.profile(userId);
            case "get_latest_assessment" -> learnerService.latestAssessment(userId);
            case "get_weaknesses" -> weaknesses(userId);
            case "search_knowledge" -> searchKnowledge(safeArgs);
            case "recommend_practice" -> recommendations(userId, stringValue(safeArgs.get("focus")));
            case "propose_study_plan" -> proposePlan(userId, conversationId, safeArgs);
            case "get_active_plan" -> learnerService.plans(userId);
            case "record_check_in" -> learnerService.recordCheckIn(
                    userId,
                    longValue(safeArgs.get("planId")),
                    stringValue(safeArgs.get("note")));
            default -> throw new ApiException(
                    HttpStatus.BAD_REQUEST, "UNKNOWN_TOOL", "不支持的 Agent 工具：" + name);
        };
    }

    private Map<String, Object> weaknesses(long userId) {
        List<LearnerService.ToneScore> scores = learnerService.toneScores(userId);
        List<LearnerService.ToneScore> lowest = new ArrayList<>(
                scores.subList(0, Math.min(3, scores.size())));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("lowestScores", lowest);
        result.put("weakestTone", lowest.get(0).name());
        result.put("summary", "得分最低的三个声调是：" + lowest.stream()
                .map(item -> item.name() + " " + item.score() + "分")
                .toList());
        return result;
    }

    private Object searchKnowledge(Map<String, Object> arguments) {
        String query = stringValue(arguments.get("query"));
        if (query == null || query.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "QUERY_REQUIRED", "检索内容不能为空");
        }
        int limit = arguments.get("limit") instanceof Number number ? number.intValue() : 3;
        return knowledgeService.search(query, limit);
    }

    private List<Map<String, Object>> recommendations(long userId, String requestedFocus) {
        List<LearnerService.ToneScore> scores = learnerService.toneScores(userId);
        List<LearnerService.ToneScore> selected = new ArrayList<>();
        if (requestedFocus != null && !requestedFocus.isBlank()) {
            scores.stream()
                    .filter(item -> item.name().contains(requestedFocus) || requestedFocus.contains(item.name()))
                    .findFirst()
                    .ifPresent(selected::add);
        }
        if (selected.isEmpty()) {
            selected.addAll(scores.subList(0, Math.min(2, scores.size())));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (LearnerService.ToneScore tone : selected) {
            Map<String, Object> suggestion = new LinkedHashMap<>();
            suggestion.put("tone", tone.name());
            suggestion.put("score", tone.score());
            suggestion.put("tip", tone.tip());
            suggestion.put("practice", "用3组最小对立词完成听辨，再进行5次跟读和1次录音复盘；重点监听音高走势是否与目标调型一致。");
            result.add(suggestion);
        }
        return result;
    }

    private Map<String, Object> proposePlan(
            long userId, String conversationId, Map<String, Object> arguments) {
        String goal = stringValue(arguments.get("goal"));
        if (goal == null || goal.isBlank()) {
            goal = "围绕薄弱声调完成听辨、跟读和对比练习";
        }
        Long requestedDays = longValue(arguments.get("days"));
        int days = requestedDays == null ? 7 : requestedDays.intValue();
        days = Math.max(3, Math.min(days, 14));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("goal", goal);
        payload.put("days", days);

        PendingAction action = new PendingAction();
        action.id = UUID.randomUUID().toString();
        action.userId = userId;
        action.conversationId = conversationId;
        action.actionType = "CREATE_STUDY_PLAN";
        action.payloadJson = json(payload);
        action.status = "PENDING";
        action.expiresAt = LocalDateTime.now().plusMinutes(10);
        agentMapper.insertPendingAction(action);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("requiresConfirmation", true);
        result.put("confirmationId", action.id);
        result.put("status", action.status);
        result.put("expiresAt", action.expiresAt);
        result.put("preview", "将根据你的薄弱声调生成" + days + "天学习计划，每天包含一个明确练习任务。");
        result.put("safetyNote", "当前尚未创建计划，只有在用户确认后才会保存。");
        return result;
    }

    private Map<String, Object> schema(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Invalid tool schema", ex);
        }
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Long longValue(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NUMBER", "工具参数必须是数字");
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize tool payload", ex);
        }
    }
}
