package com.gongkun.cantoneseagent.learner;

import com.gongkun.cantoneseagent.domain.Assessment;
import com.gongkun.cantoneseagent.domain.LearnerProfile;
import com.gongkun.cantoneseagent.security.AuthContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/learner")
public class LearnerController {

    private final LearnerService learnerService;

    public LearnerController(LearnerService learnerService) {
        this.learnerService = learnerService;
    }

    @GetMapping("/profile")
    public LearnerProfile profile() {
        return learnerService.profile(AuthContext.userId());
    }

    @PutMapping("/profile")
    public LearnerProfile updateProfile(@Valid @RequestBody ProfileRequest request) {
        return learnerService.updateProfile(
                AuthContext.userId(),
                request.target(),
                request.currentLevel(),
                request.dailyMinutes());
    }

    @GetMapping("/assessments/latest")
    public Assessment latestAssessment() {
        return learnerService.latestAssessment(AuthContext.userId());
    }

    @GetMapping("/assessments")
    public List<Assessment> recentAssessments() {
        return learnerService.recentAssessments(AuthContext.userId());
    }

    @PostMapping("/assessments")
    public Assessment saveAssessment(@Valid @RequestBody AssessmentRequest request) {
        Assessment assessment = new Assessment();
        assessment.overallScore = request.overallScore();
        assessment.tone1Score = request.tone1Score();
        assessment.tone2Score = request.tone2Score();
        assessment.tone3Score = request.tone3Score();
        assessment.tone4Score = request.tone4Score();
        assessment.tone5Score = request.tone5Score();
        assessment.tone6Score = request.tone6Score();
        assessment.weakItem = request.weakItem();
        assessment.suggestion = request.suggestion();
        return learnerService.saveAssessment(AuthContext.userId(), assessment);
    }

    @GetMapping("/weaknesses")
    public List<LearnerService.ToneScore> weaknesses() {
        return learnerService.toneScores(AuthContext.userId());
    }

    @GetMapping("/plans")
    public List<LearnerService.PlanView> plans() {
        return learnerService.plans(AuthContext.userId());
    }

    @GetMapping("/plans/{id}")
    public LearnerService.PlanView plan(@PathVariable long id) {
        return learnerService.plan(AuthContext.userId(), id);
    }

    @PostMapping("/check-ins")
    public Map<String, Object> checkIn(@Valid @RequestBody CheckInRequest request) {
        return learnerService.recordCheckIn(AuthContext.userId(), request.planId(), request.note());
    }

    @GetMapping("/check-ins")
    public List<Map<String, Object>> checkIns() {
        return learnerService.checkIns(AuthContext.userId());
    }

    public record ProfileRequest(
            @NotBlank @Size(max = 255) String target,
            @NotBlank @Size(max = 64) String currentLevel,
            @Min(5) @Max(180) int dailyMinutes) {
    }

    public record AssessmentRequest(
            @DecimalMin("0") @DecimalMax("100") BigDecimal overallScore,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tone1Score,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tone2Score,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tone3Score,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tone4Score,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tone5Score,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal tone6Score,
            @Size(max = 255) String weakItem,
            @Size(max = 500) String suggestion) {
    }

    public record CheckInRequest(Long planId, @Size(max = 500) String note) {
    }
}
