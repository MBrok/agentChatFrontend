package de.brodb.chatfrontend.agents;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import de.brodb.chatfrontend.persistence.A2aAgentEntity;
import de.brodb.chatfrontend.persistence.A2aAuthType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/settings/a2a-agents")
public class A2aAgentController {

    private static final String MASK = "••••••••";

    private final A2aAgentService service;

    A2aAgentController(A2aAgentService service) {
        this.service = service;
    }

    /** Secrets are write-only: the credential is never returned, only whether one exists. */
    public record AgentView(UUID id, String name, String baseUrl, A2aAuthType authType,
                            String credential, Map<String, Object> card, Instant cardFetchedAt,
                            List<String> skills, boolean streaming) {

        static AgentView of(A2aAgentEntity entity) {
            var card = entity.getCachedCard();
            return new AgentView(entity.getId(), entity.getName(), entity.getBaseUrl(),
                    entity.getAuthType(),
                    entity.getCredentialEncrypted() == null ? null : MASK,
                    card, entity.getCardFetchedAt(), skillNames(card), streaming(card));
        }

        @SuppressWarnings("unchecked")
        private static List<String> skillNames(Map<String, Object> card) {
            if (card == null || !(card.get("skills") instanceof List<?> skills)) {
                return List.of();
            }
            return skills.stream()
                    .filter(Map.class::isInstance)
                    .map(skill -> String.valueOf(((Map<String, Object>) skill).get("name")))
                    .toList();
        }

        @SuppressWarnings("unchecked")
        private static boolean streaming(Map<String, Object> card) {
            if (card == null || !(card.get("capabilities") instanceof Map<?, ?> caps)) {
                return false;
            }
            return Boolean.TRUE.equals(((Map<String, Object>) caps).get("streaming"));
        }
    }

    public record AgentRequest(@NotBlank @Size(max = 120) String name,
                               @NotBlank @Size(max = 500) String baseUrl,
                               A2aAuthType authType,
                               /** Omit to leave the stored credential untouched. */
                               String credential) {
    }

    public record CardProbeResult(boolean ok, String error, String name, List<String> skills,
                                  boolean streaming) {
    }

    @GetMapping
    public List<AgentView> list() {
        return service.list().stream().map(AgentView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AgentView create(@RequestBody @Valid AgentRequest request) {
        return AgentView.of(service.create(request.name(), request.baseUrl(),
                request.authType(), request.credential()));
    }

    @PutMapping("/{id}")
    public AgentView update(@PathVariable UUID id, @RequestBody @Valid AgentRequest request) {
        return AgentView.of(service.update(id, request.name(), request.baseUrl(),
                request.authType(), request.credential()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    /**
     * Refetches the agent card. Always 200: an unreachable agent is an answer,
     * not a server error, and the UI shows it in the same place either way.
     */
    @PostMapping("/{id}/refresh-card")
    public CardProbeResult refreshCard(@PathVariable UUID id) {
        try {
            var view = AgentView.of(service.refreshCard(id));
            return new CardProbeResult(true, null, view.name(), view.skills(), view.streaming());
        } catch (RuntimeException e) {
            return new CardProbeResult(false, e.getMessage(), null, List.of(), false);
        }
    }
}
