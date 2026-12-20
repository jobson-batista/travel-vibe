package br.dev.jobson.tv;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class TravelVibeApplication {

    public static void main(String[] args) {
        SpringApplication.run(TravelVibeApplication.class, args);
    }
}
