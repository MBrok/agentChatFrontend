package de.brodb.chatfrontend.profiles;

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

import de.brodb.chatfrontend.persistence.ModelProfileEntity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/settings/model-profiles")
public class ModelProfileController {

    private final ModelProfileService service;

    ModelProfileController(ModelProfileService service) {
        this.service = service;
    }

    public record ProfileView(UUID id, String name, String modelId, String systemPrompt,
                              Float temperature, Integer maxTokens, List<UUID> mcpServerIds) {

        static ProfileView of(ModelProfileEntity entity, List<UUID> mcpServerIds) {
            return new ProfileView(entity.getId(), entity.getName(), entity.getModelId(),
                    entity.getSystemPrompt(), entity.getTemperature(), entity.getMaxTokens(),
                    mcpServerIds);
        }
    }

    public record ProfileRequest(@NotBlank @Size(max = 120) String name,
                                 @Size(max = 200) String modelId,
                                 @Size(max = 20_000) String systemPrompt,
                                 @DecimalMin("0.0") @DecimalMax("2.0") Float temperature,
                                 @Positive Integer maxTokens,
                                 /** Omit on update to leave the tools untouched. */
                                 List<UUID> mcpServerIds) {
    }

    @GetMapping
    public List<ProfileView> list() {
        return service.list().stream()
                .map(p -> ProfileView.of(p, service.mcpServerIds(p.getId())))
                .toList();
    }

    @GetMapping("/{id}")
    public ProfileView get(@PathVariable UUID id) {
        return ProfileView.of(service.get(id), service.mcpServerIds(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProfileView create(@RequestBody @Valid ProfileRequest request) {
        var created = service.create(request.name(), request.modelId(), request.systemPrompt(),
                request.temperature(), request.maxTokens(), request.mcpServerIds());
        return ProfileView.of(created, service.mcpServerIds(created.getId()));
    }

    @PutMapping("/{id}")
    public ProfileView update(@PathVariable UUID id, @RequestBody @Valid ProfileRequest request) {
        var updated = service.update(id, request.name(), request.modelId(), request.systemPrompt(),
                request.temperature(), request.maxTokens(), request.mcpServerIds());
        return ProfileView.of(updated, service.mcpServerIds(id));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
