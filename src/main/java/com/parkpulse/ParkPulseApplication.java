package com.parkpulse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** Ponto de entrada principal da aplicação ParkPulse. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ParkPulseApplication {

    public static void main(String[] args) {
        SpringApplication.run(ParkPulseApplication.class, args);
    }
}
