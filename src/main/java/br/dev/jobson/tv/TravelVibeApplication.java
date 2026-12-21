package br.dev.jobson.tv;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling // the daily "Valeu a dica" summary
public class TravelVibeApplication {

    public static void main(String[] args) {
        SpringApplication.run(TravelVibeApplication.class, args);
    }
}
