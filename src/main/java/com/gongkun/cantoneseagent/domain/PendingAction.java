package com.gongkun.cantoneseagent.domain;

import java.time.LocalDateTime;

public class PendingAction {
    public String id;
    public Long userId;
    public String conversationId;
    public String actionType;
    public String payloadJson;
    public String status;
    public String resultJson;
    public LocalDateTime createdAt;
    public LocalDateTime expiresAt;
    public LocalDateTime executedAt;
}
