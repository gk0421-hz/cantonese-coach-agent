package com.gongkun.cantoneseagent.learner;

import com.gongkun.cantoneseagent.common.ApiException;
import com.gongkun.cantoneseagent.domain.Assessment;
import com.gongkun.cantoneseagent.domain.LearnerProfile;
import com.gongkun.cantoneseagent.domain.PracticePlan;
import com.gongkun.cantoneseagent.domain.PracticePlanItem;
import com.gongkun.cantoneseagent.persistence.LearnerMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class LearnerService {

    private static final Map<Integer, ToneInfo> TONES = Map.of(
            1, new ToneInfo("第一声 高平调 55", "高而平，保持稳定音高"),
            2, new ToneInfo("第二声 高升调 35", "从中高位置向高位置上升"),
            3, new ToneInfo("第三声 中平调 33", "保持中音区，避免音高下滑"),
            4, new ToneInfo("第四声 低降调 21", "从低位置继续下降，避免起点过高"),
            5, new ToneInfo("第五声 低升调 13", "从低位置上升，避免误读成第二声"),
            6, new ToneInfo("第六声 低平调 22", "保持低而平，避免被拖成降调")
    );

    private final LearnerMapper learnerMapper;

    public LearnerService(LearnerMapper learnerMapper) {
        this.learnerMapper = learnerMapper;
    }

    public LearnerProfile profile(long userId) {
        LearnerProfile profile = learnerMapper.findProfile(userId);
        if (profile == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "学习画像不存在");
        }
        return profile;
    }

    @Transactional
    public LearnerProfile updateProfile(long userId, String target, String currentLevel, int dailyMinutes) {
        profile(userId);
        learnerMapper.updateProfile(userId, target.trim(), currentLevel.trim(), dailyMinutes);
        return profile(userId);
    }

    public Assessment latestAssessment(long userId) {
        Assessment assessment = learnerMapper.findLatestAssessment(userId);
        if (assessment == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "ASSESSMENT_NOT_FOUND", "还没有评测记录");
        }
        return assessment;
    }

    public List<Assessment> recentAssessments(long userId) {
        return learnerMapper.findRecentAssessments(userId, 10);
    }

    @Transactional
    public Assessment saveAssessment(long userId, Assessment assessment) {
        assessment.userId = userId;
        normalizeScores(assessment);
        learnerMapper.insertAssessment(assessment);
        return latestAssessment(userId);
    }

    public List<ToneScore> toneScores(long userId) {
        Assessment assessment = latestAssessment(userId);
        List<ToneScore> scores = new ArrayList<>();
        scores.add(new ToneScore(1, TONES.get(1).name(), assessment.tone1Score, TONES.get(1).tip()));
        scores.add(new ToneScore(2, TONES.get(2).name(), assessment.tone2Score, TONES.get(2).tip()));
        scores.add(new ToneScore(3, TONES.get(3).name(), assessment.tone3Score, TONES.get(3).tip()));
        scores.add(new ToneScore(4, TONES.get(4).name(), assessment.tone4Score, TONES.get(4).tip()));
        scores.add(new ToneScore(5, TONES.get(5).name(), assessment.tone5Score, TONES.get(5).tip()));
        scores.add(new ToneScore(6, TONES.get(6).name(), assessment.tone6Score, TONES.get(6).tip()));
        scores.sort(Comparator.comparing(ToneScore::score));
        return scores;
    }

    @Transactional
    public PlanView createPlanFromPayload(long userId, String goal, int requestedDays) {
        int days = Math.max(3, Math.min(requestedDays <= 0 ? 7 : requestedDays, 14));
        List<ToneScore> scores = toneScores(userId);
        List<ToneScore> weak = scores.subList(0, Math.min(3, scores.size()));
        LearnerProfile profile = profile(userId);
        PracticePlan plan = new PracticePlan();
        plan.userId = userId;
        plan.title = "粤语声调强化练习计划";
        plan.goal = goal == null || goal.isBlank()
                ? "围绕薄弱声调完成每日听辨、跟读和对比练习"
                : goal.trim();
        plan.days = days;
        plan.status = "ACTIVE";
        learnerMapper.insertPlan(plan);

        for (int day = 1; day <= days; day++) {
            ToneScore focus = weak.get((day - 1) % weak.size());
            PracticePlanItem item = new PracticePlanItem();
            item.planId = plan.id;
            item.dayNo = day;
            item.focus = focus.name();
            item.durationMinutes = profile.dailyMinutes;
            item.activity = activityForDay(day, focus, profile.dailyMinutes);
            item.completed = false;
            learnerMapper.insertPlanItem(item);
        }
        return planView(userId, plan);
    }

    public List<PlanView> plans(long userId) {
        List<PlanView> result = new ArrayList<>();
        for (PracticePlan plan : learnerMapper.findPlans(userId)) {
            result.add(planView(userId, plan));
        }
        return result;
    }

    public PlanView plan(long userId, long planId) {
        PracticePlan plan = learnerMapper.findPlan(planId, userId);
        if (plan == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "PLAN_NOT_FOUND", "练习计划不存在");
        }
        return planView(userId, plan);
    }

    @Transactional
    public Map<String, Object> recordCheckIn(long userId, Long planId, String note) {
        if (planId != null) {
            plan(userId, planId);
        }
        Map<String, Object> checkIn = new LinkedHashMap<>();
        checkIn.put("userId", userId);
        checkIn.put("planId", planId);
        checkIn.put("note", note == null ? "" : note.trim());
        learnerMapper.insertCheckIn(checkIn);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", checkIn.get("id"));
        result.put("userId", userId);
        result.put("planId", planId);
        result.put("note", checkIn.get("note"));
        result.put("createdAt", LocalDateTime.now());
        return result;
    }

    public List<Map<String, Object>> checkIns(long userId) {
        return learnerMapper.findCheckIns(userId, 30);
    }

    private PlanView planView(long userId, PracticePlan plan) {
        PracticePlan stored = learnerMapper.findPlan(plan.id, userId);
        List<PracticePlanItem> items = learnerMapper.findPlanItems(plan.id);
        return new PlanView(
                stored.id,
                stored.title,
                stored.goal,
                stored.days,
                stored.status,
                stored.createdAt,
                items);
    }

    private static String activityForDay(int day, ToneScore focus, int minutes) {
        return switch (day % 3) {
            case 1 -> "听辨 " + focus.name() + " 的10组最小对立词，记录易混声调；跟读并对照反馈，共" + minutes + "分钟";
            case 2 -> "复习 " + focus.name() + " 口型与音高走势，完成单字朗读和录音复盘，共" + minutes + "分钟";
            default -> "用包含 " + focus.name() + " 的短语进行影子跟读，整理2个错音并重新评测，共" + minutes + "分钟";
        };
    }

    private static void normalizeScores(Assessment value) {
        value.overallScore = score(value.overallScore, "overallScore");
        value.tone1Score = score(value.tone1Score, "tone1Score");
        value.tone2Score = score(value.tone2Score, "tone2Score");
        value.tone3Score = score(value.tone3Score, "tone3Score");
        value.tone4Score = score(value.tone4Score, "tone4Score");
        value.tone5Score = score(value.tone5Score, "tone5Score");
        value.tone6Score = score(value.tone6Score, "tone6Score");
        if (value.overallScore == null) {
            BigDecimal sum = value.tone1Score.add(value.tone2Score).add(value.tone3Score)
                    .add(value.tone4Score).add(value.tone5Score).add(value.tone6Score);
            value.overallScore = sum.divide(BigDecimal.valueOf(6), 2, RoundingMode.HALF_UP);
        }
    }

    private static BigDecimal score(BigDecimal value, String field) {
        if (value == null) {
            if ("overallScore".equals(field)) {
                return null;
            }
            throw new ApiException(HttpStatus.BAD_REQUEST, "MISSING_SCORE", field + " 不能为空");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SCORE", field + " 必须在0到100之间");
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private record ToneInfo(String name, String tip) {
    }

    public record ToneScore(int tone, String name, BigDecimal score, String tip) {
    }

    public record PlanView(
            long id,
            String title,
            String goal,
            int days,
            String status,
            LocalDateTime createdAt,
            List<PracticePlanItem> items) {
    }
}
