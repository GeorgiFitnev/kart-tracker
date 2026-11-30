package com.karttracker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class KartTrackerApplication {
    public static void main(String[] args) {
        SpringApplication.run(KartTrackerApplication.class, args);
    }
}
