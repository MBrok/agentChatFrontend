package de.brodb.chatfrontend.mcp;

import java.util.Comparator;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.brodb.chatfrontend.mcp.McpDtos.ConnectionHealth;

/** The status board from PLAN.md §8. A2A agents join it in phase 4. */
@RestController
@RequestMapping("/api/health/connections")
public class ConnectionHealthController {

    private final McpConnectionRegistry registry;

    ConnectionHealthController(McpConnectionRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    public List<ConnectionHealth> connections() {
        return registry.all().stream()
                .map(connection -> new ConnectionHealth(
                        connection.config().id(),
                        connection.config().key(),
                        connection.config().displayName(),
                        connection.status(),
                        connection.lastError(),
                        connection.lastCheckedAt(),
                        connection.tools().size()))
                .sorted(Comparator.comparing(ConnectionHealth::key))
                .toList();
    }
}
