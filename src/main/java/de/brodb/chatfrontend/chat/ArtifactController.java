package de.brodb.chatfrontend.chat;

import java.util.NoSuchElementException;
import java.util.UUID;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.brodb.chatfrontend.persistence.ArtifactRepository;

/** Serves what a remote agent produced (PLAN.md §8). */
@RestController
@RequestMapping("/api/artifacts")
public class ArtifactController {

    private final ArtifactRepository artifacts;

    ArtifactController(ArtifactRepository artifacts) {
        this.artifacts = artifacts;
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<Resource> download(@PathVariable UUID id) {
        var artifact = artifacts.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Kein Artefakt " + id));

        var mediaType = artifact.getMediaType() == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(artifact.getMediaType());

        return ResponseEntity.ok()
                .contentType(mediaType)
                // attachment, not inline: an agent's output is untrusted content,
                // and rendering it in the app's own origin would hand it the
                // session it has no business with.
                .header("Content-Disposition",
                        ContentDisposition.attachment().filename(artifact.getName()).build().toString())
                .contentLength(artifact.getBytes().length)
                .body(new ByteArrayResource(artifact.getBytes()));
    }
}
