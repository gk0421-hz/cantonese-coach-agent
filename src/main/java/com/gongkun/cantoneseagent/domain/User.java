package com.gongkun.cantoneseagent.domain;

import java.time.LocalDateTime;

public class User {
    public Long id;
    public String username;
    public String passwordHash;
    public String displayName;
    public LocalDateTime createdAt;
}
