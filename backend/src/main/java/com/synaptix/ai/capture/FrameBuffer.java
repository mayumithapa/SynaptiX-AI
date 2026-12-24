package com.synaptix.ai.capture;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Latest-wins frame buffer.
 *
 * Problem: the capture loop runs at 30 FPS, the inference loop at 2 FPS.
 * An unbounded queue would grow without limit and worse, would feed the model
 * stale frames — by the time frame 1 is processed, frame 15 is already on screen.
 *
 * Design: a single AtomicReference holding the latest frame. Capture does an
 * unconditional replace. Inference does take(), which CAS-swaps null in. The
 * only contention is a single CAS on a reference. No locks, no allocations
 * past the frame itself, no queue-management code.
 *
 * Trade-off accepted: intermediate frames are discarded. That is the correct
 * behaviour for a vision agent — the model should always reason about the
 * NOW, not the moment the capture happened to be sampled.
 */
@Component
public class FrameBuffer {

    private final AtomicReference<Frame> latest = new AtomicReference<>();
    private final Counter captured;
    private final Counter dropped;
    private final Counter consumed;

    public FrameBuffer(MeterRegistry meters) {
        this.captured = Counter.builder("synaptix.frames.captured").register(meters);
        this.dropped  = Counter.builder("synaptix.frames.dropped").register(meters);
        this.consumed = Counter.builder("synaptix.frames.consumed").register(meters);
    }

    /** Replace the buffer with the newest frame. Prior unread frame is discarded. */
    public void publish(Frame frame) {
        Frame prior = latest.getAndSet(frame);
        captured.increment();
        if (prior != null) {
            dropped.increment();
        }
    }

    /** Non-blocking take. Returns null if no fresh frame since the last take. */
    public Frame tryTake() {
        Frame f = latest.getAndSet(null);
        if (f != null) consumed.increment();
        return f;
    }

    /** Peek without consuming. */
    public Frame peek() {
        return latest.get();
    }
}
