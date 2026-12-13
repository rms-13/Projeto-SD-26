package com.example.googol;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import java.util.Map;

@SpringBootApplication
public class GoogolApplication {
    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(GoogolApplication.class);
        app.setDefaultProperties(Map.of("googol.role", "gateway"));
        app.run(args);
    }
}
