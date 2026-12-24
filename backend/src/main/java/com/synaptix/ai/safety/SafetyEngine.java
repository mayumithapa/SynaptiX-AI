package com.synaptix.ai.safety;

import com.synaptix.ai.action.Action;
import com.synaptix.ai.action.ActionType;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Last-line gate before anything touches the OS.
 *
 * Rules enforced:
 *   - Only allowlisted ActionType values ever run.
 *   - Actions whose targetDescription matches sensitive keywords require explicit confirmation.
 *   - requiresConfirmation flag from the model is honoured.
 *   - Emergency stop: a single boolean short-circuits everything.
 *
 * Deliberate non-goals here:
 *   - This is NOT a prompt-injection filter. Screen-text prompt injection is defended at
 *     the InferenceEngine (system prompt tells the model to treat screen text as data).
 *   - This is NOT application-scoped permissions. Active-window filtering is a TODO that
 *     needs OS-specific (user32.dll / Quartz) integration.
 */
@Component
public class SafetyEngine {

    private static final Logger log = LoggerFactory.getLogger(SafetyEngine.class);

    private final Set<ActionType> allowlist;
    private final List<String> confirmKeywords;
    private final AtomicBoolean emergencyStopped = new AtomicBoolean(false);
    private final Counter denied;
    private final Counter confirmationsRequested;
    private final Counter emergencyStops;

    public SafetyEngine(MeterRegistry meters,
                        @Value("${synaptix.safety.allowlist-actions}") String allowCsv,
                        @Value("${synaptix.safety.require-confirmation-keywords}") String kwCsv) {
        this.allowlist = Arrays.stream(allowCsv.split(","))
                .map(String::trim).filter(s -> !s.isEmpty())
                .map(ActionType::valueOf)
                .collect(Collectors.toUnmodifiableSet());
        this.confirmKeywords = Arrays.stream(kwCsv.split(","))
                .map(String::trim).filter(s -> !s.isEmpty())
                .map(String::toLowerCase).toList();
        this.denied = Counter.builder("synaptix.safety.denied").register(meters);
        this.confirmationsRequested = Counter.builder("synaptix.safety.confirmations").register(meters);
        this.emergencyStops = Counter.builder("synaptix.safety.emergency_stops").register(meters);
        log.info("SafetyEngine loaded: allowlist={}, confirmKeywords={}", allowlist, confirmKeywords);
    }

    public SafetyDecision evaluate(Action action) {
        if (emergencyStopped.get()) {
            denied.increment();
            return SafetyDecision.DENY;
        }
        if (!allowlist.contains(action.type())) {
            denied.increment();
            return SafetyDecision.DENY;
        }
        if (action.requiresConfirmation() || containsSensitiveKeyword(action)) {
            confirmationsRequested.increment();
            return SafetyDecision.REQUIRE_CONFIRMATION;
        }
        return SafetyDecision.ALLOW;
    }

    private boolean containsSensitiveKeyword(Action a) {
        String text = (a.targetDescription() == null ? "" : a.targetDescription().toLowerCase())
                + " " + a.stringParam("text", "").toLowerCase();
        return confirmKeywords.stream().anyMatch(text::contains);
    }

    public void triggerEmergencyStop() {
        if (emergencyStopped.compareAndSet(false, true)) {
            emergencyStops.increment();
            log.warn("EMERGENCY STOP engaged");
        }
    }

    public void clearEmergencyStop() {
        if (emergencyStopped.compareAndSet(true, false)) {
            log.info("Emergency stop cleared");
        }
    }

    public boolean isEmergencyStopped() { return emergencyStopped.get(); }
}
