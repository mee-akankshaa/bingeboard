package dev.akanksha.bingeboard;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@org.springframework.boot.context.properties.ConfigurationPropertiesScan
public class BingeBoardApplication {

	public static void main(String[] args) {
		SpringApplication.run(BingeBoardApplication.class, args);
	}

}
