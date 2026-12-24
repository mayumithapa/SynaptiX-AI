package com.synaptix.ai.action;

import java.time.Instant;

public record ActionResult(
        String actionId,
        boolean success,
        String message,
        Instant executedAt,
        long latencyMs
) {
    public static ActionResult ok(Action a, long latency) {
        return new ActionResult(a.actionId(), true, "ok", Instant.now(), latency);
    }
    public static ActionResult rejected(Action a, String reason) {
        return new ActionResult(a.actionId(), false, "rejected:" + reason, Instant.now(), 0);
    }
    public static ActionResult failed(Action a, String reason, long latency) {
        return new ActionResult(a.actionId(), false, "failed:" + reason, Instant.now(), latency);
    }
}
