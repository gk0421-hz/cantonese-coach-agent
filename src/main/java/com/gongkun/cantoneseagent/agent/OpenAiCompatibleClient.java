package com.gongkun.cantoneseagent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gongkun.cantoneseagent.common.ApiException;
import com.gongkun.cantoneseagent.config.AppProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class OpenAiCompatibleClient {

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public OpenAiCompatibleClient(AppProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.max(5, properties.llm().timeoutSeconds())))
                .build();
    }

    public boolean isEnabled() {
        return properties.llm().enabled();
    }

    public JsonNode complete(
            List<Map<String, Object>> messages,
            List<ToolDefinition> definitions) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.llm().model());
        body.put("messages", messages);
        body.put("temperature", 0.2);
        body.put("tool_choice", "auto");
        body.put("tools", definitions.stream().map(this::toOpenAiTool).toList());

        String baseUrl = properties.llm().baseUrl().replaceAll("/+$", "");
        URI uri = URI.create(baseUrl + "/chat/completions");
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(Math.max(5, properties.llm().timeoutSeconds())))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
            if (properties.llm().apiKey() != null && !properties.llm().apiKey().isBlank()) {
                builder.header("Authorization", "Bearer " + properties.llm().apiKey().trim());
            }
            HttpResponse<String> response = httpClient.send(
                    builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        "LLM_UPSTREAM_ERROR",
                        "大模型服务返回状态码 " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode message = root.path("choices").path(0).path("message");
            if (message.isMissingNode() || message.isNull()) {
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY, "LLM_EMPTY_RESPONSE", "大模型服务没有返回有效消息");
            }
            return message;
        } catch (ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_INTERRUPTED", "大模型请求被中断");
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "LLM_IO_ERROR", "无法连接大模型服务");
        }
    }

    private Map<String, Object> toOpenAiTool(ToolDefinition definition) {
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", definition.name());
        function.put("description", definition.description());
        function.put("parameters", definition.parameters());
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("type", "function");
        tool.put("function", function);
        return tool;
    }
}
