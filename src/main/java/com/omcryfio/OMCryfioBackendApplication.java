package com.omcryfio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableAsync
@EnableScheduling
@SpringBootApplication
public class OMCryfioBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(OMCryfioBackendApplication.class, args);
	}

}
