package com.gongkun.cantoneseagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:agent-flow-test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "agent.llm.enabled=false"
})
@AutoConfigureMockMvc
class AgentFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void offlineAgentCompletesDiagnosisPlanConfirmationAndIsolationFlow() throws Exception {
        String token = loginDemo();

        mockMvc.perform(get("/api/learner/weaknesses"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("LOGIN_REQUIRED"));

        mockMvc.perform(get("/api/learner/weaknesses")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("第三声 中平调 33"));

        JsonNode diagnosis = chat(token, null, "请帮我分析我的薄弱声调");
        assertThat(diagnosis.path("engine").asText()).isEqualTo("RULE_BASED_FALLBACK");
        assertThat(toolNames(diagnosis)).containsExactly(
                "get_weaknesses", "recommend_practice", "search_knowledge");
        assertThat(diagnosis.path("reply").asText()).contains("第三声").contains("[KB-");

        String conversationId = diagnosis.path("conversationId").asText();
        JsonNode proposal = chat(token, conversationId, "请帮我制定7天学习计划");
        assertThat(toolNames(proposal)).containsExactly("propose_study_plan");
        String confirmationId = proposal.path("pendingAction").path("confirmationId").asText();
        assertThat(confirmationId).isNotBlank();
        assertThat(proposal.path("reply").asText()).contains("尚未保存");

        mockMvc.perform(get("/api/learner/plans")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        JsonNode confirmed = confirm(token, confirmationId);
        assertThat(confirmed.path("status").asText()).isEqualTo("EXECUTED");
        assertThat(confirmed.path("result").path("items").size()).isEqualTo(7);
        long firstPlanId = confirmed.path("result").path("id").asLong();

        JsonNode repeated = confirm(token, confirmationId);
        assertThat(repeated.path("status").asText()).isEqualTo("EXECUTED");
        assertThat(repeated.path("result").path("id").asLong()).isEqualTo(firstPlanId);

        mockMvc.perform(get("/api/learner/plans")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(firstPlanId));

        JsonNode detail = json(mockMvc.perform(get("/api/agent/conversations/{id}", conversationId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(detail.path("messages").size()).isGreaterThanOrEqualTo(4);
        assertThat(detail.path("toolCalls").size()).isGreaterThanOrEqualTo(2);

        String otherToken = register("other-user");
        mockMvc.perform(get("/api/agent/conversations/{id}", conversationId)
                        .header("Authorization", bearer(otherToken)))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/agent/confirm")
                        .header("Authorization", bearer(otherToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("confirmationId", confirmationId))))
                .andExpect(status().isNotFound());
    }

    @Test
    void knowledgeEndpointReturnsCitedPronunciationNote() throws Exception {
        String token = loginDemo();
        mockMvc.perform(get("/api/knowledge/search")
                        .param("q", "第三声中平调容易下滑")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("KB-003"))
                .andExpect(jsonPath("$[0].title").value("粤语第三声 中平调 33"));
    }

    @Test
    void checkInAndAssessmentApisUseTheAuthenticatedUser() throws Exception {
        String token = loginDemo();
        Map<String, Object> assessmentRequest = new LinkedHashMap<>();
        assessmentRequest.put("overallScore", 79);
        assessmentRequest.put("tone1Score", 82);
        assessmentRequest.put("tone2Score", 84);
        assessmentRequest.put("tone3Score", 71);
        assessmentRequest.put("tone4Score", 78);
        assessmentRequest.put("tone5Score", 86);
        assessmentRequest.put("tone6Score", 73);
        assessmentRequest.put("weakItem", "第三声");
        assessmentRequest.put("suggestion", "保持中音区平直");
        MvcResult assessmentResult = mockMvc.perform(post("/api/learner/assessments")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(assessmentRequest)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode assessment = json(assessmentResult);
        assertThat(assessment.path("tone3Score").asDouble()).isEqualTo(71.0);

        mockMvc.perform(post("/api/learner/check-ins")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("note", "完成10分钟第三声对比练习"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.note").value("完成10分钟第三声对比练习"));

        mockMvc.perform(get("/api/learner/check-ins")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].note").value("完成10分钟第三声对比练习"));
    }

    private String loginDemo() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "demo",
                                "password", "demo123"))))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).path("token").asText();
    }

    private String register(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "test1234",
                                "displayName", "隔离测试用户"))))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).path("token").asText();
    }

    private JsonNode chat(String token, String conversationId, String message) throws Exception {
        Map<String, Object> body = conversationId == null
                ? Map.of("message", message)
                : Map.of("conversationId", conversationId, "message", message);
        MvcResult result = mockMvc.perform(post("/api/agent/chat")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn();
        return json(result);
    }

    private JsonNode confirm(String token, String confirmationId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/agent/confirm")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("confirmationId", confirmationId))))
                .andExpect(status().isOk())
                .andReturn();
        return json(result);
    }

    private static List<String> toolNames(JsonNode response) {
        List<String> names = new java.util.ArrayList<>();
        for (JsonNode call : response.path("toolCalls")) {
            names.add(call.path("name").asText());
        }
        return names;
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
