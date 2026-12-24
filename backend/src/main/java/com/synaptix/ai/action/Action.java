package com.synaptix.ai.action;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Structured action emitted by the AI model. Jackson-deserialisable from the JSON
 * format in the spec:
 *
 * {
 *   "actionId": "action-001",
 *   "intentVersion": 3,
 *   "frameVersion": 42,
 *   "type": "CLICK",
 *   "parameters": { "x": 450, "y": 300 },
 *   "targetDescription": "Search button",
 *   "confidence": 0.95,
 *   "requiresConfirmation": false
 * }
 *
 * Carries the (intentId, intentVersion, frameVersion) it was planned against so the
 * executor can reject stale plans without a second AI call.
 */
public record Action(
        String actionId,
        UUID intentId,
        long intentVersion,
        long frameVersion,
        ActionType type,
        Map<String, Object> parameters,
        String targetDescription,
        double confidence,
        boolean requiresConfirmation,
        Instant plannedAt,
        Instant expiresAt
) {
    @JsonCreator
    public Action(
            @JsonProperty("actionId") String actionId,
            @JsonProperty("intentId") UUID intentId,
            @JsonProperty("intentVersion") long intentVersion,
            @JsonProperty("frameVersion") long frameVersion,
            @JsonProperty("type") ActionType type,
            @JsonProperty("parameters") Map<String, Object> parameters,
            @JsonProperty("targetDescription") String targetDescription,
            @JsonProperty("confidence") double confidence,
            @JsonProperty("requiresConfirmation") boolean requiresConfirmation,
            @JsonProperty("plannedAt") Instant plannedAt,
            @JsonProperty("expiresAt") Instant expiresAt) {
        this.actionId = actionId;
        this.intentId = intentId;
        this.intentVersion = intentVersion;
        this.frameVersion = frameVersion;
        this.type = type;
        this.parameters = parameters == null ? Map.of() : parameters;
        this.targetDescription = targetDescription;
        this.confidence = confidence;
        this.requiresConfirmation = requiresConfirmation;
        this.plannedAt = plannedAt == null ? Instant.now() : plannedAt;
        this.expiresAt = expiresAt == null ? this.plannedAt.plusMillis(1200) : expiresAt;
    }

    public int intParam(String key, int fallback) {
        Object v = parameters.get(key);
        if (v instanceof Number n) return n.intValue();
        return fallback;
    }

    public String stringParam(String key, String fallback) {
        Object v = parameters.get(key);
        return v == null ? fallback : v.toString();
    }
}
