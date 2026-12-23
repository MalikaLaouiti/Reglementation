package com.reglementation.discipline;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class DisciplineServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(DisciplineServiceApplication.class, args);
    }

    @Bean
    Clock clock(@Value("${app.fuseau}") ZoneId fuseau) { // its zone decides when a deadline day ends
        return Clock.system(fuseau);
    }
}
