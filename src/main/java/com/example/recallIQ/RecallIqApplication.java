package com.example.recallIQ;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RecallIqApplication {

	public static void main(String[] args) {
		SpringApplication.run(RecallIqApplication.class, args);
	}

}
