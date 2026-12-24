package com.synaptix.ai.agent;

import com.synaptix.ai.action.*;
import com.synaptix.ai.capture.Frame;
import com.synaptix.ai.capture.FrameBuffer;
import com.synaptix.ai.inference.ActionMemory;
import com.synaptix.ai.inference.InferenceEngine;
import com.synaptix.ai.intent.Intent;
import com.synaptix.ai.intent.IntentManager;
import com.synaptix.ai.persistence.HistoryService;
import com.synaptix.ai.safety.SafetyDecision;
import com.synaptix.ai.safety.SafetyEngine;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Architecture B — concurrent.
 *
 *   capture loop ---> FrameBuffer (latest-wins)
 *   voice loop   ---> IntentManager
 *                         |
 *                         v
 *   infer scheduler ----> InferenceEngine ---> ActionQueue ---> execute loop
 *
 * Four cooperating loops:
 *   1. Capture — already running under ScreenCaptureEngine.
 *   2. Voice — already running under VoiceRecognitionEngine.
 *   3. Infer scheduler — this class owns it. Watches (intent version, screen version)
 *      and triggers a new inference shot only when something meaningfully changed
 *      AND the minimum-interval budget has elapsed. This solves the "don't burn credits"
 *      problem from the brief.
 *   4. Execute — this class owns it. Blocking take() on ActionQueue + validate +
 *      run on the single-threaded execution executor.
 *
 * The decoupling means: a new user instruction mid-task immediately bumps the intent
 * version, the scheduler notices on its next wakeup, the InferenceEngine disposes the
 * old streaming subscription, actions from the old intent are rejected by StaleActionDetector
 * at execution time, and the new shot fires against the newest frame — not the one in
 * the queue behind seven older ones.
 */
@Component
public class ConcurrentAgent implements AgentStrategy {

    private static final Logger log = LoggerFactory.getLogger(ConcurrentAgent.class);

    private final FrameBuffer frames;
    private final IntentManager intents;
    private final InferenceEngine inference;
    private final ActionQueue actions;
    private final StaleActionDetector staleDetector;
    private final SafetyEngine safety;
    private final RobotActionExecutor executor;
    private final ExecutorService executionExecutor;
    private final ActionMemory memory;
    private final HistoryService history;

    private final long minIntervalMs;
    private final Timer actionTimer;
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile Disposable inferScheduler;
    private volatile java.util.concurrent.Future<?> executeTask;

    // Plan de-dup: don't trigger another inference for the same (intent version, screen version)
    private volatile long lastIntentVersion = -1;
    private volatile long lastScreenVersion = -1;
    private volatile long lastDispatchAt = 0;

    public ConcurrentAgent(FrameBuffer frames,
                           IntentManager intents,
                           InferenceEngine inference,
                           ActionQueue actions,
                           StaleActionDetector staleDetector,
                           SafetyEngine safety,
                           RobotActionExecutor executor,
                           ActionMemory memory,
                           HistoryService history,
                           @Qualifier("executionExecutor") ExecutorService executionExecutor,
                           MeterRegistry meters,
                           @Value("${synaptix.inference.min-interval-ms:300}") long minIntervalMs) {
        this.frames = frames;
        this.intents = intents;
        this.inference = inference;
        this.actions = actions;
        this.staleDetector = staleDetector;
        this.safety = safety;
        this.executor = executor;
        this.memory = memory;
        this.history = history;
        this.executionExecutor = executionExecutor;
        this.minIntervalMs = minIntervalMs;
        this.actionTimer = Timer.builder("synaptix.concurrent.action_latency")
                .publishPercentiles(0.5, 0.95, 0.99).register(meters);
    }

    @Override public String name() { return "concurrent"; }
    @Override public boolean isRunning() { return running.get(); }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) return;
        inferScheduler = reactor.core.publisher.Flux.interval(Duration.ofMillis(50))
                .onBackpressureDrop()
                .subscribe(tick -> tryDispatch());
        executeTask = executionExecutor.submit(this::executeLoop);
        log.info("ConcurrentAgent started");
    }

    @Override
    public void stop() {
        running.set(false);
        if (inferScheduler != null) inferScheduler.dispose();
        if (executeTask != null) executeTask.cancel(true);
        inference.cancelAll();
        actions.drain();
    }

    /** Scheduler tick — may fire a new inference shot if the preconditions are met. */
    private void tryDispatch() {
        if (!running.get()) return;
        Intent intent = intents.currentActionable().orElse(null);
        if (intent == null) return;
        Frame frame = frames.peek();
        if (frame == null) return;

        // Throttle: don't call the model more often than min-interval, unless the intent
        // version changed (which always deserves a fresh shot).
        long now = System.currentTimeMillis();
        boolean intentChanged = intent.version() != lastIntentVersion;
        boolean screenChanged = frame.screenVersion() != lastScreenVersion;
        if (!intentChanged && !screenChanged) return;
        if (!intentChanged && (now - lastDispatchAt) < minIntervalMs) return;

        lastIntentVersion = intent.version();
        lastScreenVersion = frame.screenVersion();
        lastDispatchAt = now;
        inference.dispatch(intent, frame);
    }

    /** Execute loop — consumes the bounded queue on the dedicated single-thread executor. */
    private void executeLoop() {
        while (running.get()) {
            try {
                Action action = actions.poll(100, TimeUnit.MILLISECONDS);
                if (action == null) continue;

                long started = System.nanoTime();
                var stale = staleDetector.evaluate(action, executor.screenWidth(), executor.screenHeight());
                if (stale != StaleActionDetector.Verdict.OK) {
                    log.info("concurrent reject {}: {}", action.actionId(), stale);
                    continue;
                }
                var decision = safety.evaluate(action);
                if (decision == SafetyDecision.DENY) continue;
                if (decision == SafetyDecision.REQUIRE_CONFIRMATION) {
                    log.info("confirmation required for {} — skipping until UI approval wired",
                            action.actionId());
                    continue;
                }
                var result = executor.execute(action);
                memory.record(action, result);
                Intent live = intents.current().orElse(null);
                if (live != null) history.recordAction(live, action, result);
                actionTimer.record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
                if (action.type() == ActionType.TASK_COMPLETE) {
                    memory.forget(action.intentId());
                    intents.complete();
                    if (live != null) history.closeIntent(live);
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("execute loop error", e);
            }
        }
    }
}
