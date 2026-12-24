package com.synaptix.ai.agent;

import com.synaptix.ai.action.*;
import com.synaptix.ai.capture.Frame;
import com.synaptix.ai.capture.FrameBuffer;
import com.synaptix.ai.inference.ActionMemory;
import com.synaptix.ai.inference.AiProvider;
import com.synaptix.ai.inference.InferenceEngine;
import com.synaptix.ai.inference.InferenceRequest;
import com.synaptix.ai.persistence.HistoryService;
import com.synaptix.ai.intent.Intent;
import com.synaptix.ai.intent.IntentManager;
import com.synaptix.ai.safety.SafetyDecision;
import com.synaptix.ai.safety.SafetyEngine;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Architecture A — baseline.
 *
 *   capture ---> infer (blocking collect) ---> validate ---> execute ---> capture ...
 *
 * Every stage waits on the previous one. One Thread. No concurrency. This is the
 * benchmark baseline — the shape most naive computer-use demos take.
 */
@Component
public class SequentialAgent implements AgentStrategy {

    private static final Logger log = LoggerFactory.getLogger(SequentialAgent.class);

    private final FrameBuffer frames;
    private final IntentManager intents;
    private final InferenceEngine inference;
    private final StaleActionDetector staleDetector;
    private final SafetyEngine safety;
    private final RobotActionExecutor executor;
    private final ActionMemory memory;
    private final HistoryService history;
    private final ObjectMapper mapper;
    private final Timer loopTimer;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private Thread thread;

    public SequentialAgent(FrameBuffer frames,
                           IntentManager intents,
                           InferenceEngine inference,
                           StaleActionDetector staleDetector,
                           SafetyEngine safety,
                           RobotActionExecutor executor,
                           ActionMemory memory,
                           HistoryService history,
                           ObjectMapper mapper,
                           MeterRegistry meters) {
        this.frames = frames;
        this.intents = intents;
        this.inference = inference;
        this.staleDetector = staleDetector;
        this.safety = safety;
        this.executor = executor;
        this.memory = memory;
        this.history = history;
        this.mapper = mapper;
        this.loopTimer = Timer.builder("synaptix.sequential.loop")
                .publishPercentiles(0.5, 0.95, 0.99).register(meters);
    }

    @Override public String name() { return "sequential"; }
    @Override public boolean isRunning() { return running.get(); }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) return;
        thread = Thread.ofPlatform().name("synaptix-sequential").start(this::loop);
        log.info("SequentialAgent started");
    }

    @Override
    public void stop() {
        running.set(false);
        if (thread != null) thread.interrupt();
    }

    private void loop() {
        AiProvider provider = inference.provider();
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            long t0 = System.nanoTime();
            try {
                Intent intent = intents.currentActionable().orElse(null);
                if (intent == null) { sleep(50); continue; }

                Frame frame = frames.peek();
                if (frame == null) { sleep(10); continue; }

                // Blocking collect — key difference from ConcurrentAgent.
                String fullResponse = provider.stream(new InferenceRequest(intent, frame))
                        .collectList()
                        .map(parts -> String.join("", parts))
                        .block();
                if (fullResponse == null || fullResponse.isEmpty()) continue;

                var parser = new StreamingActionParser(mapper);
                final var planned = new java.util.ArrayList<Action>();
                parser.feed(fullResponse, planned::add);

                for (Action action : planned) {
                    if (!running.get()) break;
                    var staleVerdict = staleDetector.evaluate(action, executor.screenWidth(), executor.screenHeight());
                    if (staleVerdict != StaleActionDetector.Verdict.OK) {
                        log.info("sequential reject {}: {}", action.actionId(), staleVerdict);
                        continue;
                    }
                    SafetyDecision safe = safety.evaluate(action);
                    if (safe == SafetyDecision.DENY) continue;
                    if (safe == SafetyDecision.REQUIRE_CONFIRMATION) continue;
                    var result = executor.execute(action);
                    memory.record(action, result);
                    history.recordAction(intent, action, result);
                    if (action.type() == ActionType.TASK_COMPLETE) {
                        memory.forget(action.intentId());
                        intents.complete();
                        history.closeIntent(intent);
                    }
                }
            } catch (Exception e) {
                log.warn("sequential loop error", e);
            } finally {
                loopTimer.record(System.nanoTime() - t0, java.util.concurrent.TimeUnit.NANOSECONDS);
            }
        }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }
}
