package de.brodb.chatfrontend.mcp;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import de.brodb.chatfrontend.persistence.McpServerEntity;
import de.brodb.chatfrontend.persistence.McpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class McpDtos {

    /** Placeholder returned instead of stored headers. Secrets are write-only. */
    static final String MASK = "••••••••";

    private McpDtos() {
    }

    public record ToolView(String name, String title, String description) {

        static ToolView of(McpSchema.Tool tool) {
            return new ToolView(tool.name(), tool.title(), tool.description());
        }
    }

    /**
     * @param headerNames the names only. Values are never returned — the API is
     *                    write-only for secrets (PLAN.md §7).
     */
    public record McpServerView(UUID id, String key, String displayName, McpTransport transport,
                                String url, boolean enabled, List<String> headerNames,
                                String headerValues, McpStatus status, String lastError,
                                Instant lastCheckedAt, List<ToolView> tools) {

        static McpServerView of(McpServerEntity entity, McpConnection connection,
                                List<String> headerNames) {
            return new McpServerView(
                    entity.getId(), entity.getKey(), entity.getDisplayName(), entity.getTransport(),
                    entity.getUrl(), entity.isEnabled(), headerNames,
                    headerNames.isEmpty() ? null : MASK,
                    connection == null ? McpStatus.DISCONNECTED : connection.status(),
                    connection == null ? null : connection.lastError(),
                    connection == null ? null : connection.lastCheckedAt(),
                    connection == null ? List.of()
                            : connection.tools().stream().map(ToolView::of).toList());
        }
    }

    public record McpServerRequest(
            @NotBlank @Size(max = 40)
            @Pattern(regexp = "[a-z0-9_]+",
                    message = "darf nur Kleinbuchstaben, Ziffern und Unterstriche enthalten")
            String key,

            @NotBlank @Size(max = 120) String displayName,
            @NotNull McpTransport transport,
            @NotBlank @Size(max = 500) String url,

            /** Omit to leave stored headers untouched; empty object clears them. */
            Map<String, String> headers,

            boolean enabled) {
    }

    /** Test connection before saving. Headers are supplied in full, unmasked. */
    public record ProbeRequest(String key, @NotNull McpTransport transport,
                               @NotBlank String url, Map<String, String> headers) {
    }

    public record ProbeResult(boolean ok, String error, List<ToolView> tools) {
    }

    public record ConnectionHealth(UUID id, String key, String displayName, McpStatus status,
                                   String lastError, Instant lastCheckedAt, int toolCount) {
    }
}
