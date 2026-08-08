package de.brodb.chatfrontend.common;

import java.time.Instant;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 0 liveness probe. The connection status board described in PLAN.md §8
 * ({@code /api/health/connections}) arrives with the MCP registry in phase 2.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final String applicationName;

    HealthController(JdbcTemplate jdbcTemplate,
                     @Value("${spring.application.name}") String applicationName) {
        this.jdbcTemplate = jdbcTemplate;
        this.applicationName = applicationName;
    }

    @GetMapping
    public Map<String, Object> health() {
        String database;
        try {
            jdbcTemplate.queryForObject("select 1", Integer.class);
            database = "UP";
        } catch (Exception e) {
            database = "DOWN: " + e.getClass().getSimpleName();
        }
        return Map.of(
                "application", applicationName,
                "status", database.equals("UP") ? "UP" : "DEGRADED",
                "database", database,
                "javaVersion", Runtime.version().toString(),
                "timestamp", Instant.now().toString());
    }
}
