package com.synaptix.ai.inference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.synaptix.ai.action.Action;
import com.synaptix.ai.action.ActionQueue;
import com.synaptix.ai.action.StreamingActionParser;
import com.synaptix.ai.capture.Frame;
import com.synaptix.ai.capture.FrameBuffer;
import com.synaptix.ai.intent.Intent;
import com.synaptix.ai.intent.IntentManager;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Orchestrates one inference "shot": take the latest frame + current actionable intent,
 * stream it through the AiProvider, parse incrementally, and push each complete action
 * onto the ActionQueue.
 *
 * Responsibilities deliberately held outside this class:
 *   - Deciding WHEN to run a shot — that's the agent strategy (Sequential or Concurrent).
 *   - Executing actions — that's RobotActionExecutor behind ActionQueue.
 *
 * Cancellation model: each shot registers its Disposable under a key (intentId, intentVersion).
 * When the IntentManager supersedes, the engine disposes the old shot's subscription. That
 * is cooperative cancellation at the reactive-stream level — no interrupt storms.
 */
@Component
public class InferenceEngine {

    private static final Logger log = LoggerFactory.getLogger(InferenceEngine.class);

    private final List<AiProvider> providers;
    private final FrameBuffer frameBuffer;
    private final IntentManager intentManager;
    private final ActionQueue actionQueue;
    private final ObjectMapper mapper;

    private final Timer latency;
    private final Counter shots;
    private final Counter actionsEmitted;
    private final Counter cancellations;

    private final AtomicReference<InFlight> inFlight = new AtomicReference<>();

    public InferenceEngine(List<AiProvider> providers,
                           FrameBuffer frameBuffer,
                           IntentManager intentManager,
                           ActionQueue actionQueue,
                           ObjectMapper mapper,
                           MeterRegistry meters) {
        this.providers = providers;
        this.frameBuffer = frameBuffer;
        this.intentManager = intentManager;
        this.actionQueue = actionQueue;
        this.mapper = mapper;
        this.latency = Timer.builder("synaptix.inference.latency")
                .publishPercentiles(0.5, 0.95, 0.99).register(meters);
        this.shots = Counter.builder("synaptix.inference.shots").register(meters);
        this.actionsEmitted = Counter.builder("synaptix.inference.actions_emitted").register(meters);
        this.cancellations = Counter.builder("synaptix.inference.cancellations").register(meters);
    }

    public AiProvider provider() {
        if (providers.isEmpty()) {
            throw new IllegalStateException("No AiProvider bean on classpath. "
                    + "Set synaptix.inference.provider and ensure the matching starter is present.");
        }
        return providers.get(0);
    }

    /**
     * Fire-and-forget: schedule an inference shot for the given intent + frame.
     * Cancels any in-flight shot that is now stale (different intent, or older).
     */
    public void dispatch(Intent intent, Frame frame) {
        InferenceRequest req = new InferenceRequest(intent, frame);

        // Cancel any in-flight shot for an older intent or older frame.
        InFlight prior = inFlight.get();
        if (prior != null) {
            if (!prior.intentId.equals(intent.intentId()) || prior.intentVersion < intent.version()) {
                log.debug("cancelling in-flight shot ({},{}) for newer ({},{})",
                        prior.intentId, prior.intentVersion, intent.intentId(), intent.version());
                prior.sub.dispose();
                cancellations.increment();
            }
        }

        var parser = new StreamingActionParser(mapper);
        long startNs = System.nanoTime();
        shots.increment();

        Disposable sub = provider().stream(req)
                .doOnNext(chunk -> parser.feed(chunk, this::emit))
                .doOnTerminate(() -> latency.record(System.nanoTime() - startNs,
                        java.util.concurrent.TimeUnit.NANOSECONDS))
                .doOnError(err -> log.warn("inference stream failed: {}", err.toString()))
                .subscribe();

        inFlight.set(new InFlight(intent.intentId(), intent.version(), sub));
    }

    private void emit(Action a) {
        // Check the live intent before pushing. If it's already stale, drop silently —
        // the queue would reject it anyway at execution time but this saves a hop.
        if (!intentManager.isStillCurrent(a.intentId(), a.intentVersion())) return;
        boolean accepted = actionQueue.offer(a);
        if (accepted) {
            actionsEmitted.increment();
        } else {
            log.warn("action queue full, dropping {}", a.actionId());
        }
    }

    public void cancelAll() {
        InFlight f = inFlight.getAndSet(null);
        if (f != null) {
            f.sub.dispose();
            cancellations.increment();
        }
    }

    private record InFlight(UUID intentId, long intentVersion, Disposable sub) {}
}
