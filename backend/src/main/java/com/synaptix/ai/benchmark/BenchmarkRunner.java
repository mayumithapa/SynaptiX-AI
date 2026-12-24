package com.synaptix.ai.benchmark;

import com.synaptix.ai.action.ActionQueue;
import com.synaptix.ai.action.StreamingActionParser;
import com.synaptix.ai.capture.Frame;
import com.synaptix.ai.capture.FrameBuffer;
import com.synaptix.ai.inference.AiProvider;
import com.synaptix.ai.inference.InferenceEngine;
import com.synaptix.ai.inference.InferenceRequest;
import com.synaptix.ai.intent.Intent;
import com.synaptix.ai.intent.IntentManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Qualifier;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Measures first-action latency for both agent strategies against the same mocked
 * provider workload.
 *
 * "First-action latency" is defined as the wall-clock time from publishing an intent
 * to the FIRST executable action being emitted by the inference pipeline. That is the
 * metric that defines agent responsiveness; a user feels the time until the first
 * mouse move, not the time until the whole plan is executed.
 *
 * We do NOT drive the real RobotActionExecutor during benchmarks — we read directly
 * from the ActionQueue so the numbers aren't contaminated by native OS input latency.
 *
 * This runner does NOT CLAIM any specific latency number. Run it on your hardware,
 * publish your numbers. The architecture is what's being demonstrated.
 */
@Component
public class BenchmarkRunner {

    private static final Logger log = LoggerFactory.getLogger(BenchmarkRunner.class);

    private final AiProvider provider;
    private final InferenceEngine inference;
    private final IntentManager intents;
    private final FrameBuffer frames;
    private final ActionQueue actionQueue;
    private final ObjectMapper mapper;
    private final ExecutorService worker;

    public BenchmarkRunner(InferenceEngine inference,
                           IntentManager intents,
                           FrameBuffer frames,
                           ActionQueue actionQueue,
                           ObjectMapper mapper,
                           @Qualifier("inferenceExecutor") ExecutorService worker) {
        this.inference = inference;
        this.provider = inference.provider();
        this.intents = intents;
        this.frames = frames;
        this.actionQueue = actionQueue;
        this.mapper = mapper;
        this.worker = worker;
    }

    /** Run on a boundedElastic worker so the Netty event loop is never blocked. */
    public Mono<BenchmarkReport> runAsync(int runs) {
        return Mono.fromCallable(() -> run(runs))
                .subscribeOn(Schedulers.boundedElastic());
    }

    /**
     * Executes the two strategies on independent CompletableFutures off a virtual-thread executor.
     * Both futures own their own intent / action-queue state via a shared synchronized gate so the
     * IntentManager never sees interleaved writes. {@link CompletableFuture#allOf} joins them before
     * the report is assembled.
     */
    public BenchmarkReport run(int runs) throws InterruptedException {
        log.info("benchmark starting: runs={}, provider={}", runs, provider.name());

        final Object gate = new Object();
        CompletableFuture<long[]> seqFuture = CompletableFuture.supplyAsync(
                () -> measureAll(runs, 0, this::measureSequential, gate), worker);
        CompletableFuture<long[]> conFuture = CompletableFuture.supplyAsync(
                () -> measureAll(runs, runs, this::measureConcurrentAwait, gate), worker);

        try {
            CompletableFuture.allOf(seqFuture, conFuture).join();
        } catch (Exception e) {
            throw new RuntimeException("benchmark aborted", e);
        }

        var sMetrics = LatencyMetrics.from("sequential-first-action-ms", seqFuture.join());
        var cMetrics = LatencyMetrics.from("concurrent-first-action-ms", conFuture.join());
        log.info("sequential: {}", sMetrics);
        log.info("concurrent: {}", cMetrics);
        return new BenchmarkReport(runs, sMetrics, cMetrics);
    }

    private long[] measureAll(int runs, int seedOffset,
                              java.util.function.BiFunction<Intent, Frame, Long> step,
                              Object gate) {
        long[] samples = new long[runs];
        for (int i = 0; i < runs; i++) {
            Frame f = syntheticFrame(i + seedOffset);
            long ms;
            synchronized (gate) {
                frames.publish(f);
                Intent intent = intents.finalise("sample instruction " + i);
                ms = step.apply(intent, f);
                intents.cancel();
                actionQueue.drain();
            }
            samples[i] = ms;
        }
        return samples;
    }

    private Long measureConcurrentAwait(Intent intent, Frame frame) {
        try { return measureConcurrent(intent, frame); }
        catch (InterruptedException ie) { Thread.currentThread().interrupt(); return -1L; }
    }

    /** Sequential: wait for the full stream, THEN parse, THEN measure first action. */
    private long measureSequential(Intent intent, Frame frame) {
        long t0 = System.nanoTime();
        String full = provider.stream(new InferenceRequest(intent, frame))
                .collectList()
                .map(parts -> String.join("", parts))
                .block();
        AtomicReference<Long> firstAt = new AtomicReference<>();
        new StreamingActionParser(mapper).feed(full, a -> firstAt.compareAndSet(null, System.nanoTime()));
        Long t1 = firstAt.get();
        return t1 == null ? -1 : TimeUnit.NANOSECONDS.toMillis(t1 - t0);
    }

    /** Concurrent: streaming parser emits the first action as soon as its JSON closes. */
    private long measureConcurrent(Intent intent, Frame frame) throws InterruptedException {
        long t0 = System.nanoTime();
        AtomicReference<Long> firstAt = new AtomicReference<>();
        var parser = new StreamingActionParser(mapper);
        provider.stream(new InferenceRequest(intent, frame))
                .doOnNext(chunk -> parser.feed(chunk, a -> firstAt.compareAndSet(null, System.nanoTime())))
                .blockLast();
        Long t1 = firstAt.get();
        return t1 == null ? -1 : TimeUnit.NANOSECONDS.toMillis(t1 - t0);
    }

    private Frame syntheticFrame(long seed) {
        byte[] placeholder = new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff, (byte) 0xd9}; // valid empty JPEG
        return new Frame(seed, seed, Instant.now(), 1920, 1080, placeholder, seed * 31L);
    }

    public record BenchmarkReport(int runs, LatencyMetrics sequential, LatencyMetrics concurrent) {}
}
