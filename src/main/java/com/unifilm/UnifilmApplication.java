package com.unifilm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

@SpringBootApplication
public class UnifilmApplication {

	public static void main(String[] args) {
		SpringApplication app = new SpringApplication(UnifilmApplication.class);
		app.addListeners((ApplicationListener<ApplicationEnvironmentPreparedEvent>) event ->
				DatabaseUrlSupport.apply(event.getEnvironment()));
		app.run(args);
	}

}