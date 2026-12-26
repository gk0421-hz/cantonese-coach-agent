package com.gongkun.cantoneseagent.agent;

public record ToolExecution(
        String name,
        java.util.Map<String, Object> arguments,
        Object result,
        String status,
        long durationMs) {
}
