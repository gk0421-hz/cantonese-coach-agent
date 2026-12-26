package com.gongkun.cantoneseagent.config;

import com.gongkun.cantoneseagent.auth.AuthService;
import com.gongkun.cantoneseagent.domain.Assessment;
import com.gongkun.cantoneseagent.domain.User;
import com.gongkun.cantoneseagent.persistence.AuthMapper;
import com.gongkun.cantoneseagent.persistence.LearnerMapper;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Component
public class DemoDataInitializer implements ApplicationRunner {

    private final AuthMapper authMapper;
    private final LearnerMapper learnerMapper;
    private final AuthService authService;

    public DemoDataInitializer(
            AuthMapper authMapper,
            LearnerMapper learnerMapper,
            AuthService authService) {
        this.authMapper = authMapper;
        this.learnerMapper = learnerMapper;
        this.authService = authService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (authMapper.countUsers() > 0) {
            return;
        }
        User demo = new User();
        demo.username = "demo";
        demo.passwordHash = authService.encodePassword("demo123");
        demo.displayName = "粤语学习者";
        authMapper.insertUser(demo);
        learnerMapper.insertProfile(demo.id, "改善日常交流中的粤语声调", "初级", 20);

        Assessment earlier = assessment(
                new String[]{"63", "71", "70", "68", "74", "72"},
                "第三声高平化；第六声尾部下滑",
                "先区分中平调和低平调，再用对比词录音检查尾部音高。");
        earlier.userId = demo.id;
        learnerMapper.insertAssessment(earlier);

        Assessment latest = assessment(
                new String[]{"68", "76", "58", "66", "81", "69"},
                "第三声中平调不稳定；第六声容易读成低降调",
                "优先练习第三声和第四声，再用低降调21与低平调22做对比。");
        latest.userId = demo.id;
        learnerMapper.insertAssessment(latest);
    }

    private static Assessment assessment(String[] scores, String weakItem, String suggestion) {
        Assessment value = new Assessment();
        value.tone1Score = new BigDecimal(scores[0]);
        value.tone2Score = new BigDecimal(scores[1]);
        value.tone3Score = new BigDecimal(scores[2]);
        value.tone4Score = new BigDecimal(scores[3]);
        value.tone5Score = new BigDecimal(scores[4]);
        value.tone6Score = new BigDecimal(scores[5]);
        value.overallScore = value.tone1Score.add(value.tone2Score).add(value.tone3Score)
                .add(value.tone4Score).add(value.tone5Score).add(value.tone6Score)
                .divide(BigDecimal.valueOf(6), 2, java.math.RoundingMode.HALF_UP);
        value.weakItem = weakItem;
        value.suggestion = suggestion;
        return value;
    }
}
