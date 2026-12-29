package com.instantmechanic;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class InstantMechanicApplication {

	public static void main(String[] args) {
		SpringApplication.run(InstantMechanicApplication.class, args);
	}

}
