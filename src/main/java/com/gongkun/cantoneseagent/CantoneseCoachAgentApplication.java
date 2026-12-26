package com.gongkun.cantoneseagent;

import com.gongkun.cantoneseagent.config.AppProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@MapperScan("com.gongkun.cantoneseagent.persistence")
@EnableConfigurationProperties(AppProperties.class)
public class CantoneseCoachAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(CantoneseCoachAgentApplication.class, args);
    }
}
