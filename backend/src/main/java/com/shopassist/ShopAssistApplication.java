package com.shopassist;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ShopAssistApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopAssistApplication.class, args);
    }
}
