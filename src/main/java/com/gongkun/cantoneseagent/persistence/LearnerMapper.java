package com.gongkun.cantoneseagent.persistence;

import com.gongkun.cantoneseagent.domain.Assessment;
import com.gongkun.cantoneseagent.domain.LearnerProfile;
import com.gongkun.cantoneseagent.domain.PracticePlan;
import com.gongkun.cantoneseagent.domain.PracticePlanItem;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

public interface LearnerMapper {

    @Insert("""
            INSERT INTO learner_profile(user_id, target, current_level, daily_minutes)
            VALUES(#{userId}, #{target}, #{currentLevel}, #{dailyMinutes})
            """)
    int insertProfile(
            @Param("userId") long userId,
            @Param("target") String target,
            @Param("currentLevel") String currentLevel,
            @Param("dailyMinutes") int dailyMinutes);

    @Select("""
            SELECT user_id, target, current_level, daily_minutes, updated_at
            FROM learner_profile WHERE user_id = #{userId}
            """)
    LearnerProfile findProfile(long userId);

    @Update("""
            UPDATE learner_profile
            SET target = #{target},
                current_level = #{currentLevel},
                daily_minutes = #{dailyMinutes},
                updated_at = CURRENT_TIMESTAMP
            WHERE user_id = #{userId}
            """)
    int updateProfile(
            @Param("userId") long userId,
            @Param("target") String target,
            @Param("currentLevel") String currentLevel,
            @Param("dailyMinutes") int dailyMinutes);

    @Insert("""
            INSERT INTO assessment(
                user_id, overall_score, tone1_score, tone2_score, tone3_score,
                tone4_score, tone5_score, tone6_score, weak_item, suggestion
            ) VALUES(
                #{userId}, #{overallScore}, #{tone1Score}, #{tone2Score}, #{tone3Score},
                #{tone4Score}, #{tone5Score}, #{tone6Score}, #{weakItem}, #{suggestion}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertAssessment(Assessment assessment);

    @Select("""
            SELECT id, user_id, overall_score, tone1_score, tone2_score, tone3_score,
                   tone4_score, tone5_score, tone6_score, weak_item, suggestion, created_at
            FROM assessment
            WHERE user_id = #{userId}
            ORDER BY created_at DESC, id DESC
            LIMIT 1
            """)
    Assessment findLatestAssessment(long userId);

    @Select("""
            SELECT id, user_id, overall_score, tone1_score, tone2_score, tone3_score,
                   tone4_score, tone5_score, tone6_score, weak_item, suggestion, created_at
            FROM assessment
            WHERE user_id = #{userId}
            ORDER BY created_at DESC, id DESC
            LIMIT #{limit}
            """)
    List<Assessment> findRecentAssessments(
            @Param("userId") long userId,
            @Param("limit") int limit);

    @Insert("""
            INSERT INTO practice_plan(user_id, title, goal, days, status)
            VALUES(#{userId}, #{title}, #{goal}, #{days}, #{status})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertPlan(PracticePlan plan);

    @Insert("""
            INSERT INTO practice_plan_item(
                plan_id, day_no, activity, duration_minutes, focus, completed
            ) VALUES(
                #{planId}, #{dayNo}, #{activity}, #{durationMinutes}, #{focus}, #{completed}
            )
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertPlanItem(PracticePlanItem item);

    @Select("""
            SELECT id, user_id, title, goal, days, status, created_at
            FROM practice_plan WHERE id = #{planId} AND user_id = #{userId}
            """)
    PracticePlan findPlan(@Param("planId") long planId, @Param("userId") long userId);

    @Select("""
            SELECT id, plan_id, day_no, activity, duration_minutes, focus, completed
            FROM practice_plan_item WHERE plan_id = #{planId}
            ORDER BY day_no, id
            """)
    List<PracticePlanItem> findPlanItems(long planId);

    @Select("""
            SELECT id, user_id, title, goal, days, status, created_at
            FROM practice_plan WHERE user_id = #{userId}
            ORDER BY created_at DESC, id DESC
            """)
    List<PracticePlan> findPlans(long userId);

    @Insert("""
            INSERT INTO check_in(user_id, plan_id, note)
            VALUES(#{userId}, #{planId}, #{note})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertCheckIn(Map<String, Object> checkIn);

    @Select("""
            SELECT id, user_id, plan_id, note, created_at
            FROM check_in WHERE user_id = #{userId}
            ORDER BY created_at DESC, id DESC
            LIMIT #{limit}
            """)
    List<Map<String, Object>> findCheckIns(@Param("userId") long userId, @Param("limit") int limit);
}
