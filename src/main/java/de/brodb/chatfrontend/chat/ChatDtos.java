package de.brodb.chatfrontend.chat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import de.brodb.chatfrontend.engine.ChatMode;
import de.brodb.chatfrontend.persistence.ConversationEntity;
import de.brodb.chatfrontend.persistence.MessageEntity;
import de.brodb.chatfrontend.persistence.ToolInvocationEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Wire shapes for the chat API. Entities never leave the service layer. */
public final class ChatDtos {

    private ChatDtos() {
    }

    public record ConversationSummary(UUID id, String title, ChatMode mode, UUID modelProfileId,
                                      de.brodb.chatfrontend.session.UserType userType,
                                      Instant updatedAt) {

        static ConversationSummary of(ConversationEntity entity) {
            return new ConversationSummary(entity.getId(), entity.getTitle(), entity.getMode(),
                    entity.getModelProfileId(), entity.getUserType(), entity.getUpdatedAt());
        }
    }

    public record ToolInvocationView(UUID id, String serverKey, String toolName,
                                     Map<String, Object> args, Map<String, Object> result,
                                     Boolean ok, Integer durationMs) {

        static ToolInvocationView of(ToolInvocationEntity entity) {
            return new ToolInvocationView(entity.getId(), entity.getServerKey(), entity.getToolName(),
                    entity.getArgs(), entity.getResult(), entity.getOk(), entity.getDurationMs());
        }
    }

    public record MessageView(UUID id, int seq, String role, String text, String finishReason,
                              Instant createdAt, List<ToolInvocationView> toolInvocations) {

        static MessageView of(MessageEntity entity, List<ToolInvocationView> toolInvocations) {
            return new MessageView(entity.getId(), entity.getSeq(), entity.getRole().name(),
                    entity.getText(), entity.getFinishReason(), entity.getCreatedAt(),
                    toolInvocations);
        }
    }

    public record McpServerSelection(List<UUID> serverIds) {}

    public record ModeRequest(ChatMode mode, UUID a2aAgentId) {}

    public record ModelProfileRequest(UUID modelProfileId) {}

    public record CreateConversationRequest(@Size(max = 200) String title) {}

    public record RenameConversationRequest(@NotBlank @Size(max = 200) String title) {}

    public record CreateTurnRequest(@NotBlank @Size(max = 32_000) String text) {}

    public record TurnAccepted(UUID turnId, UUID conversationId) {}
}
