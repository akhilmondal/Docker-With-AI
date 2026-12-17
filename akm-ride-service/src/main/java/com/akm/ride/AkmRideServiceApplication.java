package com.akm.ride;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@EnableCaching
public class AkmRideServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(AkmRideServiceApplication.class, args);
	}

}
