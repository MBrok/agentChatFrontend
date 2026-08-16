package de.brodb.chatfrontend.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import de.brodb.chatfrontend.ModelKeyProvider;
import de.brodb.chatfrontend.engine.ChatEvent;
import de.brodb.chatfrontend.persistence.MessageRole;

/**
 * Exercises the full turn lifecycle against the real model and database: the
 * user message is persisted immediately, the stream carries deltas, and the
 * assistant message lands before the stream closes.
 */
@SpringBootTest
@ActiveProfiles("test")
class ChatServiceIntegrationTest {

    @Autowired
    ChatService chatService;

    @Autowired
    ModelKeyProvider modelKey;

    @Autowired
    ChatMemory chatMemory;

    private UUID conversationId;

    @AfterEach
    void cleanUp() {
        if (conversationId != null) {
            chatService.deleteConversation(conversationId);
        }
    }

    @Test
    void streamsATurnAndPersistsBothMessages() {
        conversationId = chatService.createConversation(null).getId();

        List<ChatEvent> received = new CopyOnWriteArrayList<>();
        var turn = chatService.startTurn(conversationId, "Antworte mit genau einem Wort: Hallo", modelKey.require(), null);
        turn.events().subscribe(received::add);

        Awaitility.await()
                .atMost(Duration.ofSeconds(90))
                .until(() -> received.stream().anyMatch(e -> e instanceof ChatEvent.MessageEnd));

        assertThat(received).hasAtLeastOneElementOfType(ChatEvent.MessageStart.class);
        assertThat(received).hasAtLeastOneElementOfType(ChatEvent.TextDelta.class);

        // The assistant row is written in doFinally, just before the sink
        // completes, so it may lag the terminal event by a moment.
        Awaitility.await()
                .atMost(Duration.ofSeconds(15))
                .until(() -> chatService.listMessages(conversationId).size() == 2);

        var messages = chatService.listMessages(conversationId);
        assertThat(messages.get(0).getRole()).isEqualTo(MessageRole.USER);
        assertThat(messages.get(0).getSeq()).isZero();
        assertThat(messages.get(1).getRole()).isEqualTo(MessageRole.ASSISTANT);
        assertThat(messages.get(1).getSeq()).isEqualTo(1);
        assertThat(messages.get(1).getText()).isNotBlank();

        // A real finish reason, not Spring AI's "_UNKNOWN" placeholder that the
        // many empty streaming chunks carry.
        assertThat(messages.get(1).getFinishReason()).isNotEqualTo("_UNKNOWN");
    }

    @Test
    void derivesATitleFromTheFirstUserMessage() {
        conversationId = chatService.createConversation(null).getId();
        assertThat(chatService.getConversation(conversationId).getTitle()).isNull();

        var turn = chatService.startTurn(conversationId, "Antworte mit genau einem Wort: Hallo", modelKey.require(), null);

        assertThat(chatService.getConversation(conversationId).getTitle())
                .isEqualTo("Antworte mit genau einem Wort: Hallo");

        // Leaving the turn running would race the teardown below.
        chatService.cancelTurn(turn.id());
    }

    @Test
    void deletingAConversationAlsoClearsItsChatMemory() {
        conversationId = chatService.createConversation(null).getId();
        var turn = chatService.startTurn(conversationId, "Antworte mit genau einem Wort: Hallo",
                modelKey.require(), null);

        Awaitility.await()
                .atMost(Duration.ofSeconds(90))
                .until(() -> chatService.listMessages(conversationId).size() == 2);
        assertThat(chatMemory.get(conversationId.toString())).isNotEmpty();

        chatService.deleteConversation(conversationId);
        conversationId = null;

        // SPRING_AI_CHAT_MEMORY has no foreign key to `conversation`, so nothing
        // cascades — without an explicit clear the model's context for a deleted
        // conversation stays behind forever.
        assertThat(chatMemory.get(turn.conversationId().toString())).isEmpty();
    }

    @Test
    void deletingAConversationMidTurnDoesNotBlowUp() {
        var doomed = chatService.createConversation(null).getId();
        chatService.startTurn(doomed, "Zaehle langsam von 1 bis 200, je Zahl eine Zeile.", modelKey.require(), null);

        // Deliberately deleted while the model is still streaming. Without
        // cancelling the turn first this fails on message_conversation_id_fkey
        // once the assistant message is written.
        chatService.deleteConversation(doomed);

        Awaitility.await()
                .atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(chatService.listMessages(doomed)).isEmpty());
    }
}
