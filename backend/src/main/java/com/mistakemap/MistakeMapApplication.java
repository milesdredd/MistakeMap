package com.mistakemap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MistakeMapApplication {

    public static void main(String[] args) {
        SpringApplication.run(MistakeMapApplication.class, args);
    }
}
