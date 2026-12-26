package com.gongkun.cantoneseagent.domain;

import java.time.LocalDateTime;

public class AgentMessage {
    public Long id;
    public String conversationId;
    public String role;
    public String content;
    public LocalDateTime createdAt;
}
