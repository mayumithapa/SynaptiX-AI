package com.synaptix.ai.intent;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Sinks;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Single source of truth for the user's current instruction.
 *
 * Key design points:
 *   - Intent is immutable; updates happen via CAS on an AtomicReference.
 *   - Every mutation increments the version; downstream components stamp their work with
 *     the version they saw and self-cancel when the live version is higher. This is
 *     cooperative cancellation — no interrupt storms, no shared mutable flags per subtask.
 *   - A Sinks.Many fan-outs events to any reactive subscriber (the inference engine, the
 *     WebSocket controller, metrics listeners). onBackpressureBuffer + replayLimit(1) means
 *     a slow subscriber sees at least the latest state, never a torrent.
 */
@Component
public class IntentManager {

    private final AtomicReference<Intent> current = new AtomicReference<>();
    private final Sinks.Many<Intent> sink;
    private final Counter supersedes;
    private final Counter actionable;

    public IntentManager(MeterRegistry meters) {
        this.sink = Sinks.many().replay().limit(1);
        this.supersedes = Counter.builder("synaptix.intent.superseded").register(meters);
        this.actionable = Counter.builder("synaptix.intent.actionable").register(meters);
    }

    /** Partial transcript update — version bumps, but status stays DRAFTING. */
    public Intent updateDraft(String transcript) {
        return mutate(prior -> {
            if (prior == null) {
                return new Intent(UUID.randomUUID(), 1L, transcript, Instant.now(), Instant.now(), IntentStatus.DRAFTING);
            }
            if (prior.isTerminal()) {
                return new Intent(UUID.randomUUID(), 1L, transcript, Instant.now(), Instant.now(), IntentStatus.DRAFTING);
            }
            return prior.withTranscript(transcript, IntentStatus.DRAFTING);
        });
    }

    /** User finished speaking — mark actionable so inference can start. */
    public Intent finalise(String finalTranscript) {
        Intent out = mutate(prior -> {
            if (prior == null || prior.isTerminal()) {
                return new Intent(UUID.randomUUID(), 1L, finalTranscript, Instant.now(), Instant.now(), IntentStatus.ACTIONABLE);
            }
            return prior.withTranscript(finalTranscript, IntentStatus.ACTIONABLE);
        });
        actionable.increment();
        return out;
    }

    /** User changed instructions mid-stream. Creates a fresh intent id and supersedes the prior one. */
    public Intent supersedeWith(String transcript) {
        Intent prior = current.get();
        UUID priorIdForNotify = null;
        if (prior != null && !prior.isTerminal()) {
            supersedes.increment();
            priorIdForNotify = prior.intentId();
            // Mark the old one SUPERSEDED so downstream intentId checks see the terminal state
            // and listeners get the notification.
            sink.tryEmitNext(prior.withStatus(IntentStatus.SUPERSEDED));
        }
        Intent next = new Intent(UUID.randomUUID(), 1L, transcript, Instant.now(), Instant.now(), IntentStatus.ACTIONABLE);
        current.set(next);
        sink.tryEmitNext(next);
        final UUID notifyId = priorIdForNotify;
        if (notifyId != null) {
            supersedeListeners.forEach(l -> l.accept(notifyId));
        }
        return next;
    }

    /** Fire when an intent is superseded — lets ActionMemory (and others) clean up their per-intent state. */
    public void onSupersede(java.util.function.Consumer<UUID> listener) {
        supersedeListeners.add(listener);
    }

    private final java.util.List<java.util.function.Consumer<UUID>> supersedeListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public void cancel() {
        mutate(prior -> prior == null ? null : prior.withStatus(IntentStatus.CANCELLED));
    }

    public void complete() {
        mutate(prior -> prior == null ? null : prior.withStatus(IntentStatus.COMPLETED));
    }

    public Optional<Intent> currentActionable() {
        Intent c = current.get();
        return (c != null && c.isActionable()) ? Optional.of(c) : Optional.empty();
    }

    public Optional<Intent> current() {
        return Optional.ofNullable(current.get());
    }

    /** True when the plan tagged with (intentId, version) is still the live intent. */
    public boolean isStillCurrent(UUID intentId, long version) {
        Intent c = current.get();
        return c != null && c.intentId().equals(intentId) && c.version() == version && !c.isTerminal();
    }

    public reactor.core.publisher.Flux<Intent> events() {
        return sink.asFlux();
    }

    private Intent mutate(java.util.function.UnaryOperator<Intent> op) {
        Intent next = current.updateAndGet(op);
        if (next != null) sink.tryEmitNext(next);
        return next;
    }
}
