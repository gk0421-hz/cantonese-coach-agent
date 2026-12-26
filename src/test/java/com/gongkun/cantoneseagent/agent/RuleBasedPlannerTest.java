package com.gongkun.cantoneseagent.agent;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RuleBasedPlannerTest {

    private final RuleBasedPlanner planner = new RuleBasedPlanner();

    @Test
    void routesDiagnosisToWeaknessPracticeAndKnowledge() {
        List<ToolInvocation> plan = planner.plan("帮我分析我的薄弱声调和错音");
        assertThat(plan).extracting(ToolInvocation::name)
                .containsExactly("get_weaknesses", "recommend_practice", "search_knowledge");
    }

    @Test
    void routesPlanRequestToConfirmationToolAndExtractsDays() {
        List<ToolInvocation> plan = planner.plan("请为我制定两周学习计划");
        assertThat(plan).singleElement().satisfies(invocation -> {
            assertThat(invocation.name()).isEqualTo("propose_study_plan");
            assertThat(invocation.arguments().get("days")).isEqualTo(14);
        });
    }

    @Test
    void routesCheckInToPersistenceTool() {
        assertThat(planner.plan("今天练完第三声，来打卡"))
                .extracting(ToolInvocation::name)
                .containsExactly("record_check_in");
    }
}
