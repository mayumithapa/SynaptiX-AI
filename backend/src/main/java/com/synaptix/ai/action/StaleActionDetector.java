package com.synaptix.ai.action;

import com.synaptix.ai.capture.ScreenCaptureEngine;
import com.synaptix.ai.intent.IntentManager;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Checks, just before execution, whether a model-planned action is still safe to run.
 *
 * Rejection reasons (in order of cheap → expensive):
 *   1. Intent superseded or cancelled.
 *   2. Action expired (plannedAt + staleWindow < now).
 *   3. Screen version drifted by more than permitted.
 *   4. Coordinates outside current screen bounds.
 *
 * Trade-off: strictness vs latency. If we reject on ANY screen change, a transient
 * notification toast would invalidate every pending click — the agent would never
 * execute. We allow a small screen-version window; the model itself is responsible
 * for re-planning if a rejection fires.
 *
 * NOT checked here (deliberately): the target region's pixels. That requires another
 * screenshot and image diff, which costs ~5-20ms. We only do that if the InferenceEngine
 * asks (confidence < threshold). For high-confidence actions, the version check is good
 * enough and ~100x cheaper.
 */
@Component
public class StaleActionDetector {

    public enum Verdict { OK, SUPERSEDED, EXPIRED, SCREEN_DRIFT, OUT_OF_BOUNDS }

    private final IntentManager intents;
    private final ScreenCaptureEngine capture;
    private final long staleWindowMs;
    private final Counter accepted;
    private final Counter rejected;

    public StaleActionDetector(IntentManager intents,
                               ScreenCaptureEngine capture,
                               MeterRegistry meters,
                               @Value("${synaptix.action.stale-window-ms:1200}") long staleWindowMs) {
        this.intents = intents;
        this.capture = capture;
        this.staleWindowMs = staleWindowMs;
        this.accepted = Counter.builder("synaptix.action.accepted").register(meters);
        this.rejected = Counter.builder("synaptix.action.rejected").register(meters);
    }

    public Verdict evaluate(Action action, int screenWidth, int screenHeight) {
        if (!intents.isStillCurrent(action.intentId(), action.intentVersion())) {
            rejected.increment();
            return Verdict.SUPERSEDED;
        }
        if (Instant.now().isAfter(action.expiresAt())) {
            rejected.increment();
            return Verdict.EXPIRED;
        }
        long live = capture.currentScreenVersion();
        // Allow the live screen to be at most 2 versions ahead of what was planned.
        // Any more and the model was planning against stale pixels.
        if (live - action.frameVersion() > 2) {
            rejected.increment();
            return Verdict.SCREEN_DRIFT;
        }
        if (needsCoords(action.type())) {
            int x = action.intParam("x", Integer.MIN_VALUE);
            int y = action.intParam("y", Integer.MIN_VALUE);
            if (x < 0 || y < 0 || x >= screenWidth || y >= screenHeight) {
                rejected.increment();
                return Verdict.OUT_OF_BOUNDS;
            }
        }
        accepted.increment();
        return Verdict.OK;
    }

    private static boolean needsCoords(ActionType t) {
        return switch (t) {
            case CLICK, DOUBLE_CLICK, RIGHT_CLICK, MOVE_MOUSE, SCROLL -> true;
            default -> false;
        };
    }
}
