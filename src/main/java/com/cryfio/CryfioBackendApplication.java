package com.cryfio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class CryfioBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(CryfioBackendApplication.class, args);
	}

}
