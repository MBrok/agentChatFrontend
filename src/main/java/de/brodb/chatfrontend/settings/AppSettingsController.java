package de.brodb.chatfrontend.settings;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.brodb.chatfrontend.settings.AppSettingsService.ModelBaseConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

/**
 * The model base configuration: what a turn uses when no profile overrides it.
 *
 * <p>Editable at runtime, so switching the served model no longer means editing
 * a file and restarting. The API key is deliberately absent — it comes from the
 * caller per turn and is never stored.
 */
@RestController
@RequestMapping("/api/settings/model")
public class AppSettingsController {

    private final AppSettingsService service;

    AppSettingsController(AppSettingsService service) {
        this.service = service;
    }

    public record ModelBaseRequest(@Size(max = 500) String baseUrl,
                                   @Size(max = 200) String model,
                                   @DecimalMin("0.0") @DecimalMax("2.0") Double temperature) {
    }

    @GetMapping
    public ModelBaseConfig get() {
        return service.current();
    }

    @PutMapping
    public ModelBaseConfig update(@RequestBody @Valid ModelBaseRequest request) {
        return service.update(request.baseUrl(), request.model(), request.temperature());
    }
}
