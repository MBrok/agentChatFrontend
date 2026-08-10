package de.brodb.chatfrontend.settings;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.brodb.chatfrontend.engine.direct.ModelProperties;

/**
 * The model base configuration, stored so it survives a restart and can be
 * changed without one.
 *
 * <p>{@code application.yml} is now only a seed: its values are written on
 * first start and never read again. That keeps the environment variables useful
 * for provisioning a fresh deployment without making them the authority.
 *
 * <p>Cached in memory because it is read on every turn, and invalidated on
 * write rather than expiring — there is exactly one writer.
 */
@Service
public class AppSettingsService {

    private static final Logger log = LoggerFactory.getLogger(AppSettingsService.class);

    static final String BASE_URL = "model.base-url";
    static final String MODEL = "model.name";
    static final String TEMPERATURE = "model.temperature";

    private final JdbcTemplate jdbc;
    private final ModelProperties seed;
    private final AtomicReference<ModelBaseConfig> cache = new AtomicReference<>();
    /** Notified when the base URL changes, so stale clients can be dropped. */
    private final java.util.List<Runnable> invalidationListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public AppSettingsService(JdbcTemplate jdbc, ModelProperties seed) {
        this.jdbc = jdbc;
        this.seed = seed;
    }

    /** What a turn should use when no profile overrides it. */
    public record ModelBaseConfig(String baseUrl, String model, Double temperature) {}

    public void onBaseUrlChanged(Runnable listener) {
        invalidationListeners.add(listener);
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedOnFirstStart() {
        putIfAbsent(BASE_URL, seed.baseUrl());
        putIfAbsent(MODEL, seed.name());
        putIfAbsent(TEMPERATURE, String.valueOf(seed.temperature()));
        log.info("Model base configuration: {}", current());
    }

    public ModelBaseConfig current() {
        var cached = cache.get();
        if (cached != null) {
            return cached;
        }
        var loaded = load();
        cache.set(loaded);
        return loaded;
    }

    @Transactional
    public ModelBaseConfig update(String baseUrl, String model, Double temperature) {
        var before = current();
        put(BASE_URL, blankToFallback(baseUrl, before.baseUrl()));
        put(MODEL, blankToFallback(model, before.model()));
        put(TEMPERATURE, String.valueOf(temperature == null ? before.temperature() : temperature));

        cache.set(null);
        var after = current();

        if (!after.baseUrl().equals(before.baseUrl())) {
            // Clients are built against a base URL and cached per credential;
            // leaving them in place would keep talking to the old endpoint.
            log.info("Model base URL changed, dropping cached clients");
            invalidationListeners.forEach(Runnable::run);
        }
        return after;
    }

    private ModelBaseConfig load() {
        Map<String, String> values = new java.util.HashMap<>();
        jdbc.query("select key, value from app_setting",
                rs -> {
                    values.put(rs.getString("key"), rs.getString("value"));
                });
        return new ModelBaseConfig(
                values.getOrDefault(BASE_URL, seed.baseUrl()),
                values.getOrDefault(MODEL, seed.name()),
                parseDouble(values.get(TEMPERATURE), seed.temperature()));
    }

    /**
     * Update-then-insert rather than {@code ON CONFLICT}: that syntax is
     * Postgres-only, and this has to work on H2 too. There is a single writer
     * behind a transaction, so the read-modify-write window is not a concern.
     */
    private void put(String key, String value) {
        int updated = jdbc.update(
                "update app_setting set value = ?, updated_at = current_timestamp where key = ?",
                value, key);
        if (updated == 0) {
            jdbc.update("insert into app_setting (key, value) values (?, ?)", key, value);
        }
    }

    private void putIfAbsent(String key, String value) {
        Integer existing = jdbc.queryForObject(
                "select count(*) from app_setting where key = ?", Integer.class, key);
        if (existing == null || existing == 0) {
            jdbc.update("insert into app_setting (key, value) values (?, ?)", key, value);
        }
    }

    private static String blankToFallback(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static Double parseDouble(String value, Double fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
