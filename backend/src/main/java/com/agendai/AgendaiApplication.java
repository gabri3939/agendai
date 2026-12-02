package com.agendai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class AgendaiApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgendaiApplication.class, args);
    }
}
