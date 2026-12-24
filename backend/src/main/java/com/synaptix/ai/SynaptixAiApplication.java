package com.synaptix.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableAsync
@EnableScheduling
public class SynaptixAiApplication {
    public static void main(String[] args) {
        SpringApplication.run(SynaptixAiApplication.class, args);
    }
}
