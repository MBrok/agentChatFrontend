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
                              Float temperature, Integer maxTokens) {

        static ProfileView of(ModelProfileEntity entity) {
            return new ProfileView(entity.getId(), entity.getName(), entity.getModelId(),
                    entity.getSystemPrompt(), entity.getTemperature(), entity.getMaxTokens());
        }
    }

    public record ProfileRequest(@NotBlank @Size(max = 120) String name,
                                 @Size(max = 200) String modelId,
                                 @Size(max = 20_000) String systemPrompt,
                                 @DecimalMin("0.0") @DecimalMax("2.0") Float temperature,
                                 @Positive Integer maxTokens) {
    }

    @GetMapping
    public List<ProfileView> list() {
        return service.list().stream().map(ProfileView::of).toList();
    }

    @GetMapping("/{id}")
    public ProfileView get(@PathVariable UUID id) {
        return ProfileView.of(service.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProfileView create(@RequestBody @Valid ProfileRequest request) {
        return ProfileView.of(service.create(request.name(), request.modelId(),
                request.systemPrompt(), request.temperature(), request.maxTokens()));
    }

    @PutMapping("/{id}")
    public ProfileView update(@PathVariable UUID id, @RequestBody @Valid ProfileRequest request) {
        return ProfileView.of(service.update(id, request.name(), request.modelId(),
                request.systemPrompt(), request.temperature(), request.maxTokens()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
