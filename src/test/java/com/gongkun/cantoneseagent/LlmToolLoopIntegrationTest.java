package com.gongkun.cantoneseagent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:llm-loop-test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "agent.llm.enabled=true",
        "agent.llm.api-key=test-key",
        "agent.llm.model=mock-model"
})
@AutoConfigureMockMvc
class LlmToolLoopIntegrationTest {

    private static final AtomicInteger REQUESTS = new AtomicInteger();
    private static final HttpServer SERVER = startMockServer();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void llmProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "agent.llm.base-url",
                () -> "http://127.0.0.1:" + SERVER.getAddress().getPort() + "/v1");
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }

    @Test
    void sendsToolSchemaHandlesToolCallAndReturnsFinalAssistantText() throws Exception {
        String loginBody = objectMapper.writeValueAsString(Map.of(
                "username", "demo",
                "password", "demo123"));
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(
                loginResult.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("token").asText();

        MvcResult chatResult = mockMvc.perform(post("/api/agent/chat")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "message", "我的声调薄弱项是什么"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode response = objectMapper.readTree(
                chatResult.getResponse().getContentAsString(StandardCharsets.UTF_8));

        assertThat(response.path("engine").asText()).isEqualTo("TOOL_CALLING_LLM");
        assertThat(response.path("toolCalls").path(0).path("name").asText()).isEqualTo("get_weaknesses");
        assertThat(response.path("reply").asText()).contains("[MOCK-LLM]").contains("第三声");
        assertThat(REQUESTS.get()).isEqualTo(2);
    }

    private static HttpServer startMockServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/chat/completions", LlmToolLoopIntegrationTest::handleMock);
            server.start();
            return server;
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private static void handleMock(HttpExchange exchange) throws IOException {
        REQUESTS.incrementAndGet();
        String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        boolean toolResultPresent = request.contains("\"role\":\"tool\"");
        String response;
        if (!toolResultPresent) {
            if (!request.contains("\"tools\"") || !request.contains("search_knowledge")) {
                response = "{\"error\":\"tool schema missing\"}";
            } else {
                response = """
                        {
                          "choices": [{
                            "message": {
                              "role": "assistant",
                              "content": null,
                              "tool_calls": [{
                                "id": "call_1",
                                "type": "function",
                                "function": {"name": "get_weaknesses", "arguments": "{}"}
                              }]
                            }
                          }]
                        }
                        """;
            }
        } else {
            response = """
                    {
                      "choices": [{
                        "message": {
                          "role": "assistant",
                          "content": "[MOCK-LLM] 工具结果显示你的第三声最需要加强。"
                        }
                      }]
                    }
                    """;
        }
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
