package de.brodb.chatfrontend.mcp;

import java.util.List;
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

import de.brodb.chatfrontend.mcp.McpDtos.McpServerRequest;
import de.brodb.chatfrontend.mcp.McpDtos.McpServerView;
import de.brodb.chatfrontend.mcp.McpDtos.ProbeRequest;
import de.brodb.chatfrontend.mcp.McpDtos.ProbeResult;
import de.brodb.chatfrontend.mcp.McpDtos.ToolView;
import de.brodb.chatfrontend.persistence.McpServerEntity;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/settings/mcp-servers")
public class McpServerController {

    private final McpServerService service;
    private final McpConnectionRegistry registry;

    McpServerController(McpServerService service, McpConnectionRegistry registry) {
        this.service = service;
        this.registry = registry;
    }

    @GetMapping
    public List<McpServerView> list() {
        return service.list().stream().map(this::toView).toList();
    }

    @GetMapping("/{id}")
    public McpServerView get(@PathVariable UUID id) {
        return toView(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public McpServerView create(@RequestBody @Valid McpServerRequest request) {
        return toView(service.create(request.key(), request.displayName(), request.transport(),
                request.url(), request.headers(), request.enabled()));
    }

    @PutMapping("/{id}")
    public McpServerView update(@PathVariable UUID id, @RequestBody @Valid McpServerRequest request) {
        return toView(service.update(id, request.key(), request.displayName(), request.transport(),
                request.url(), request.headers(), request.enabled()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    /**
     * Connects and lists tools without persisting anything — the button that
     * shows the discovered tool list before you commit to saving.
     *
     * <p>Always 200: a failed probe is an answer, not a server error, and the UI
     * renders it in the same place as a successful one.
     */
    @PostMapping("/probe")
    public ProbeResult probe(@RequestBody @Valid ProbeRequest request) {
        try {
            var tools = service.probe(request.key(), request.transport(), request.url(),
                    request.headers());
            return new ProbeResult(true, null, tools.stream().map(ToolView::of).toList());
        } catch (RuntimeException e) {
            return new ProbeResult(false, e.getMessage(), List.of());
        }
    }

    /** Re-probes a stored server, reusing its saved headers. */
    @PostMapping("/{id}/test")
    public ProbeResult test(@PathVariable UUID id) {
        try {
            var tools = service.probeStored(id);
            return new ProbeResult(true, null, tools.stream().map(ToolView::of).toList());
        } catch (RuntimeException e) {
            return new ProbeResult(false, e.getMessage(), List.of());
        }
    }

    @GetMapping("/{id}/tools")
    public List<ToolView> tools(@PathVariable UUID id) {
        return registry.require(id).tools().stream().map(ToolView::of).toList();
    }

    @PostMapping("/{id}/reconnect")
    public McpServerView reconnect(@PathVariable UUID id) {
        service.reconnect(id);
        return toView(service.get(id));
    }

    private McpServerView toView(McpServerEntity entity) {
        var connection = registry.find(entity.getId()).orElse(null);
        var headerNames = connection == null
                ? List.<String>of()
                : List.copyOf(connection.config().headers().keySet());
        return McpServerView.of(entity, connection, headerNames);
    }
}
