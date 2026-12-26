package com.gongkun.cantoneseagent.agent;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class RuleBasedPlanner {

    private static final Pattern DAY_PATTERN = Pattern.compile("(\\d+)\\s*天");

    public List<ToolInvocation> plan(String message) {
        String text = message == null ? "" : message.trim().toLowerCase();
        List<ToolInvocation> plan = new ArrayList<>();

        if (containsAny(text, "计划", "安排", "规划", "学习方案", "一周", "两周")) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("goal", message.trim());
            args.put("days", extractDays(text));
            plan.add(new ToolInvocation("propose_study_plan", args));
            return plan;
        }

        if (containsAny(text, "打卡", "签到", "今天练完")) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("note", message.trim());
            plan.add(new ToolInvocation("record_check_in", args));
            return plan;
        }

        if (containsAny(text, "最近", "上次", "成绩", "分数", "评测结果", "考得怎么样")) {
            plan.add(new ToolInvocation("get_latest_assessment", Map.of()));
            plan.add(new ToolInvocation("get_weaknesses", Map.of()));
            return plan;
        }

        if (containsAny(text, "薄弱", "问题", "错音", "最差", "哪里不好", "主要错误")) {
            plan.add(new ToolInvocation("get_weaknesses", Map.of()));
            Map<String, Object> practiceArgs = new LinkedHashMap<>();
            practiceArgs.put("focus", "");
            plan.add(new ToolInvocation("recommend_practice", practiceArgs));
            Map<String, Object> knowledgeArgs = new LinkedHashMap<>();
            knowledgeArgs.put("query", message.trim());
            knowledgeArgs.put("limit", 2);
            plan.add(new ToolInvocation("search_knowledge", knowledgeArgs));
            return plan;
        }

        if (containsAny(text, "怎么读", "规则", "知识", "声调", "韵尾", "入声", "为什么", "区别", "发音")) {
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("query", message.trim());
            args.put("limit", 3);
            plan.add(new ToolInvocation("search_knowledge", args));
            return plan;
        }

        if (containsAny(text, "我的计划", "当前计划", "已有计划", "学习计划列表")) {
            plan.add(new ToolInvocation("get_active_plan", Map.of()));
            return plan;
        }

        plan.add(new ToolInvocation("get_learner_profile", Map.of()));
        plan.add(new ToolInvocation("get_latest_assessment", Map.of()));
        plan.add(new ToolInvocation("get_weaknesses", Map.of()));
        return plan;
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static int extractDays(String text) {
        if (text.contains("两周")) {
            return 14;
        }
        Matcher matcher = DAY_PATTERN.matcher(text);
        if (matcher.find()) {
            try {
                return Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException ignored) {
                return 7;
            }
        }
        return 7;
    }
}
