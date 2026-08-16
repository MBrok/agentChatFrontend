package de.brodb.chatfrontend.session;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SessionConfig {

    /**
     * The placeholder issuer. Declaring a {@link SessionTokenFactory} bean
     * elsewhere — the eventual JWT one — takes precedence without this file
     * changing.
     */
    @Bean
    @ConditionalOnMissingBean(SessionTokenFactory.class)
    SessionTokenFactory sessionTokenFactory() {
        return new HashingSessionTokenFactory();
    }
}
