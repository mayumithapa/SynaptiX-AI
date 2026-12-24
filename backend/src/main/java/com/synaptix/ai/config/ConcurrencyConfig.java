package com.synaptix.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Centralised executor topology.
 *
 * - captureExecutor: platform-thread pool, pinned, fixed size. Screen capture via AWT Robot is
 *   a native blocking call; we keep it off virtual threads so it never pins a carrier thread
 *   for an unbounded duration.
 * - inferenceExecutor: virtual-thread-per-task. Inference calls are blocking network I/O
 *   with large think-time. Virtual threads scale cheaply.
 * - executionExecutor: single-threaded. Desktop mutations MUST be serialised to avoid
 *   interleaving a mouse click and a keystroke from different actions.
 * - voiceExecutor: platform-thread, low-priority. Microphone read is JNI-blocking.
 */
@Configuration
public class ConcurrencyConfig {

    @Bean("captureExecutor")
    public ScheduledExecutorService captureExecutor() {
        return Executors.newSingleThreadScheduledExecutor(named("synaptix-capture", true));
    }

    @Bean("inferenceExecutor")
    public ExecutorService inferenceExecutor() {
        return Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("synaptix-infer-", 0).factory()
        );
    }

    @Bean("executionExecutor")
    public ExecutorService executionExecutor() {
        return Executors.newSingleThreadExecutor(named("synaptix-execute", false));
    }

    @Bean("voiceExecutor")
    public ExecutorService voiceExecutor() {
        return Executors.newSingleThreadExecutor(named("synaptix-voice", true));
    }

    private static ThreadFactory named(String prefix, boolean daemon) {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, prefix + "-" + n.incrementAndGet());
            t.setDaemon(daemon);
            return t;
        };
    }
}
