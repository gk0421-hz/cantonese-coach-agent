package com.gongkun.cantoneseagent.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "agent")
public record AppProperties(Auth auth, Llm llm) {

    public record Auth(int sessionDays) {
    }

    public record Llm(
            boolean enabled,
            String baseUrl,
            String apiKey,
            String model,
            int timeoutSeconds,
            int maxSteps) {
    }
}
