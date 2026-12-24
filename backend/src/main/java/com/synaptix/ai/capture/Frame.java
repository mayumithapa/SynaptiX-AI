package com.synaptix.ai.capture;

import java.time.Instant;

/**
 * Immutable snapshot of the user's screen at an instant.
 *
 * @param frameId      monotonic frame id
 * @param screenVersion version number that increments only when the detector
 *                      judges the screen meaningfully different from the prior frame.
 *                      Actions carry the version they were planned against; execution
 *                      compares against the live version to reject stale plans.
 * @param capturedAt   wall-clock capture time
 * @param width        pixels
 * @param height       pixels
 * @param jpeg         JPEG-encoded bytes ready to send to a vision model
 * @param perceptualHash 64-bit average-hash used for change detection
 */
public record Frame(
        long frameId,
        long screenVersion,
        Instant capturedAt,
        int width,
        int height,
        byte[] jpeg,
        long perceptualHash
) {
    public int sizeBytes() {
        return jpeg == null ? 0 : jpeg.length;
    }
}
