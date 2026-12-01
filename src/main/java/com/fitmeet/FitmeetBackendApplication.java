package com.fitmeet;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class FitmeetBackendApplication {

    public static void main(String[] args) {
        var context = SpringApplication.run(FitmeetBackendApplication.class, args);
        // Operator and ingestion runners finish before run returns; release their DB/broker threads.
        if ("none".equalsIgnoreCase(context.getEnvironment()
                .getProperty("spring.main.web-application-type", ""))) {
            context.close();
        }
    }
}
