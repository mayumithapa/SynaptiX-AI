package com.synaptix.ai.voice;

import java.time.Instant;

public record TranscriptEvent(
        String text,
        boolean isFinal,
        double confidence,
        Instant at
) {
    public static TranscriptEvent partial(String text) {
        return new TranscriptEvent(text, false, Double.NaN, Instant.now());
    }
    public static TranscriptEvent finalResult(String text) {
        return new TranscriptEvent(text, true, 1.0, Instant.now());
    }
}
