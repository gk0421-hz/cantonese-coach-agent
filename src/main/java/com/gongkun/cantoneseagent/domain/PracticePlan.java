package com.gongkun.cantoneseagent.domain;

import java.time.LocalDateTime;

public class PracticePlan {
    public Long id;
    public Long userId;
    public String title;
    public String goal;
    public Integer days;
    public String status;
    public LocalDateTime createdAt;
}
