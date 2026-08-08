package de.brodb.chatfrontend.chat;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class ChatConfig {

    /**
     * Caps what the model sees. Without a window, a long conversation grows the
     * prompt until it blows the context limit — a failure that only shows up
     * after the conversation is already valuable.
     */
    @Bean
    ChatMemory chatMemory(ChatMemoryRepository chatMemoryRepository) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(chatMemoryRepository)
                .maxMessages(40)
                .build();
    }

    /**
     * Turns run here rather than on the request thread. Virtual threads, because
     * the work is a blocking HTTP call to LiteLLM and, from phase 3, blocking
     * MCP calls.
     */
    @Bean(destroyMethod = "close")
    ExecutorService turnExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
