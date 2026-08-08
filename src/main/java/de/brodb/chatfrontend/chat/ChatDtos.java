package de.brodb.chatfrontend.chat;

import java.time.Instant;
import java.util.UUID;

import de.brodb.chatfrontend.engine.ChatMode;
import de.brodb.chatfrontend.persistence.ConversationEntity;
import de.brodb.chatfrontend.persistence.MessageEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Wire shapes for the chat API. Entities never leave the service layer. */
public final class ChatDtos {

    private ChatDtos() {
    }

    public record ConversationSummary(UUID id, String title, ChatMode mode, Instant updatedAt) {

        static ConversationSummary of(ConversationEntity entity) {
            return new ConversationSummary(entity.getId(), entity.getTitle(), entity.getMode(),
                    entity.getUpdatedAt());
        }
    }

    public record MessageView(UUID id, int seq, String role, String text, String finishReason,
                              Instant createdAt) {

        static MessageView of(MessageEntity entity) {
            return new MessageView(entity.getId(), entity.getSeq(), entity.getRole().name(),
                    entity.getText(), entity.getFinishReason(), entity.getCreatedAt());
        }
    }

    public record CreateConversationRequest(@Size(max = 200) String title) {}

    public record RenameConversationRequest(@NotBlank @Size(max = 200) String title) {}

    public record CreateTurnRequest(@NotBlank @Size(max = 32_000) String text) {}

    public record TurnAccepted(UUID turnId, UUID conversationId) {}
}
