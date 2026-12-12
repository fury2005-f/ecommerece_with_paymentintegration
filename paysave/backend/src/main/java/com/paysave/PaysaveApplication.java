package com.paysave;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

// Note: the *Properties classes (RecoveryProperties, RazorpayProperties, AuthProperties) are
// plain @Component + @ConfigurationProperties beans, picked up by normal component scanning -
// deliberately not using @ConfigurationPropertiesScan to avoid double-registering them.
@SpringBootApplication
@EnableScheduling
public class PaysaveApplication {

	public static void main(String[] args) {
		SpringApplication.run(PaysaveApplication.class, args);
	}

}
