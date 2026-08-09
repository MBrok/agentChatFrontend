package de.brodb.chatfrontend.chat;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import de.brodb.chatfrontend.chat.ChatDtos.ConversationSummary;
import de.brodb.chatfrontend.chat.ChatDtos.CreateConversationRequest;
import de.brodb.chatfrontend.chat.ChatDtos.CreateTurnRequest;
import de.brodb.chatfrontend.chat.ChatDtos.McpServerSelection;
import de.brodb.chatfrontend.chat.ChatDtos.MessageView;
import de.brodb.chatfrontend.chat.ChatDtos.ModeRequest;
import de.brodb.chatfrontend.chat.ChatDtos.ModelProfileRequest;
import de.brodb.chatfrontend.chat.ChatDtos.ToolInvocationView;
import de.brodb.chatfrontend.chat.ChatDtos.RenameConversationRequest;
import de.brodb.chatfrontend.chat.ChatDtos.TurnAccepted;
import de.brodb.chatfrontend.common.MissingCredentialException;
import de.brodb.chatfrontend.engine.ModelCredential;
import de.brodb.chatfrontend.persistence.MessageEntity;
import de.brodb.chatfrontend.persistence.ToolInvocationEntity;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    /**
     * Callers supply their own model key per turn. Only this endpoint needs it —
     * the SSE stream merely attaches to a turn that is already running, which is
     * just as well, since EventSource cannot send custom headers.
     */
    public static final String MODEL_KEY_HEADER = "X-LiteLLM-Key";

    private final ChatService chatService;

    ConversationController(ChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping
    public List<ConversationSummary> list() {
        return chatService.listConversations().stream().map(ConversationSummary::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationSummary create(@RequestBody(required = false) @Valid CreateConversationRequest request) {
        String title = request == null ? null : request.title();
        return ConversationSummary.of(chatService.createConversation(title));
    }

    @GetMapping("/{id}")
    public ConversationSummary get(@PathVariable UUID id) {
        return ConversationSummary.of(chatService.getConversation(id));
    }

    @PatchMapping("/{id}")
    public ConversationSummary rename(@PathVariable UUID id,
                                      @RequestBody @Valid RenameConversationRequest request) {
        return ConversationSummary.of(chatService.rename(id, request.title()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        chatService.deleteConversation(id);
    }

    @GetMapping("/{id}/messages")
    public List<MessageView> messages(@PathVariable UUID id) {
        var messages = chatService.listMessages(id);
        // Fetched in one query and grouped here, rather than per message: a long
        // conversation would otherwise issue one query per row.
        var invocationsByMessage = chatService
                .toolInvocationsFor(messages.stream().map(MessageEntity::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(ToolInvocationEntity::getMessageId));

        return messages.stream()
                .map(message -> MessageView.of(message,
                        invocationsByMessage.getOrDefault(message.getId(), List.of()).stream()
                                .map(ToolInvocationView::of)
                                .toList()))
                .toList();
    }

    /** Assigns the model profile that supplies the system prompt and options. */
    @PutMapping("/{id}/model-profile")
    public ConversationSummary setModelProfile(@PathVariable UUID id,
                                               @RequestBody ModelProfileRequest request) {
        return ConversationSummary.of(
                chatService.setModelProfile(id, request.modelProfileId()));
    }

    /** Switches between the local agent loop and delegation to a remote agent. */
    @PutMapping("/{id}/mode")
    public ConversationSummary switchMode(@PathVariable UUID id, @RequestBody ModeRequest request) {
        return ConversationSummary.of(
                chatService.switchMode(id, request.mode(), request.a2aAgentId()));
    }

    /** Which MCP servers this conversation may draw tools from (PLAN.md §10). */
    @GetMapping("/{id}/mcp-servers")
    public McpServerSelection mcpServers(@PathVariable UUID id) {
        return new McpServerSelection(chatService.mcpServerIds(id));
    }

    @PutMapping("/{id}/mcp-servers")
    public McpServerSelection setMcpServers(@PathVariable UUID id,
                                            @RequestBody McpServerSelection selection) {
        chatService.setMcpServerIds(id, selection.serverIds() == null
                ? List.of() : selection.serverIds());
        return new McpServerSelection(chatService.mcpServerIds(id));
    }

    /**
     * Starts a turn and returns immediately. The response stream is fetched
     * separately from {@code /api/turns/{turnId}/stream} — EventSource cannot
     * issue a POST, and the split is what lets a client re-attach to an
     * in-flight turn after a reload (PLAN.md §8).
     */
    @PostMapping("/{id}/turns")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TurnAccepted startTurn(@PathVariable UUID id,
                                  @RequestBody @Valid CreateTurnRequest request,
                                  @RequestHeader(name = MODEL_KEY_HEADER, required = false) String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new MissingCredentialException();
        }
        var turn = chatService.startTurn(id, request.text(), new ModelCredential(apiKey));
        return new TurnAccepted(turn.id(), turn.conversationId());
    }
}
