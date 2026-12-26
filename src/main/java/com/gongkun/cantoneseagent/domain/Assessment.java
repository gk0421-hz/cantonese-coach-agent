package com.gongkun.cantoneseagent.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class Assessment {
    public Long id;
    public Long userId;
    public BigDecimal overallScore;
    public BigDecimal tone1Score;
    public BigDecimal tone2Score;
    public BigDecimal tone3Score;
    public BigDecimal tone4Score;
    public BigDecimal tone5Score;
    public BigDecimal tone6Score;
    public String weakItem;
    public String suggestion;
    public LocalDateTime createdAt;
}
