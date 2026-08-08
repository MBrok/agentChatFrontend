package de.brodb.chatfrontend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ChatFrontendApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChatFrontendApplication.class, args);
    }
}
