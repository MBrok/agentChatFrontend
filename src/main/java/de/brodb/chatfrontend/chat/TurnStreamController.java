package de.brodb.chatfrontend.chat;

import java.io.IOException;
import java.time.Duration;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import de.brodb.chatfrontend.engine.ChatEvent;
import reactor.core.Disposable;

@RestController
@RequestMapping("/api/turns")
public class TurnStreamController {

    private static final Logger log = LoggerFactory.getLogger(TurnStreamController.class);

    /**
     * Corporate proxies and nginx kill an idle SSE stream. A comment frame every
     * 15s keeps it open and costs nothing. Note that {@code proxy_buffering off}
     * is still required in front of this app.
     */
    private static final Duration HEARTBEAT = Duration.ofSeconds(15);

    private final TurnRegistry turnRegistry;
    private final ChatService chatService;
    private final TaskScheduler taskScheduler;

    TurnStreamController(TurnRegistry turnRegistry, ChatService chatService, TaskScheduler taskScheduler) {
        this.turnRegistry = turnRegistry;
        this.chatService = chatService;
        this.taskScheduler = taskScheduler;
    }

    @GetMapping(value = "/{turnId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable UUID turnId) {
        var turn = turnRegistry.find(turnId)
                .orElseThrow(() -> new NoSuchElementException("No turn " + turnId));

        // Zero means no timeout; spring.mvc.async.request-timeout is also 0.
        var emitter = new SseEmitter(0L);
        var subscription = new AtomicReference<Disposable>();

        ScheduledFuture<?> heartbeat = taskScheduler.scheduleAtFixedRate(
                () -> sendHeartbeat(emitter), HEARTBEAT);

        subscription.set(turn.events().subscribe(
                event -> sendEvent(emitter, event),
                error -> {
                    heartbeat.cancel(false);
                    emitter.completeWithError(error);
                },
                () -> {
                    heartbeat.cancel(false);
                    emitter.complete();
                }));

        Runnable cleanup = () -> {
            heartbeat.cancel(false);
            var current = subscription.get();
            if (current != null) {
                // Detaches this client only. The turn keeps running, so a reload
                // can re-attach and still get the rest of the message.
                current.dispose();
            }
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(t -> cleanup.run());

        return emitter;
    }

    @PostMapping("/{turnId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable UUID turnId) {
        if (!chatService.cancelTurn(turnId)) {
            throw new NoSuchElementException("No turn " + turnId);
        }
    }

    private void sendEvent(SseEmitter emitter, ChatEvent event) {
        try {
            emitter.send(SseEmitter.event().name("chat").data(event, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            // The client went away mid-stream. Not an error worth a stack trace:
            // the turn continues and the message is still persisted.
            log.debug("SSE client disconnected: {}", e.toString());
        }
    }

    private void sendHeartbeat(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().comment("heartbeat"));
        } catch (IOException | IllegalStateException e) {
            log.debug("Heartbeat failed, client gone: {}", e.toString());
        }
    }
}
