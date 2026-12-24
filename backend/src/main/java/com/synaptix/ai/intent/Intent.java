package com.synaptix.ai.intent;

import java.time.Instant;
import java.util.UUID;

public record Intent(
        UUID intentId,
        long version,
        String transcript,
        Instant createdAt,
        Instant updatedAt,
        IntentStatus status
) {
    public Intent withTranscript(String newTranscript, IntentStatus newStatus) {
        return new Intent(intentId, version + 1, newTranscript, createdAt, Instant.now(), newStatus);
    }

    public Intent withStatus(IntentStatus newStatus) {
        return new Intent(intentId, version, transcript, createdAt, Instant.now(), newStatus);
    }

    public boolean isActionable() {
        return status == IntentStatus.ACTIONABLE;
    }

    public boolean isTerminal() {
        return status == IntentStatus.SUPERSEDED || status == IntentStatus.CANCELLED || status == IntentStatus.COMPLETED;
    }
}
