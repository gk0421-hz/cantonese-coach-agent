package com.gongkun.cantoneseagent.agent;

import java.util.Map;

public record ToolInvocation(String name, Map<String, Object> arguments) {
}
