package com.synaptix.ai.benchmark;

import java.util.Arrays;
import java.util.List;

/**
 * Pure holder for benchmark numbers. All times in milliseconds.
 */
public record LatencyMetrics(
        String strategy,
        int runs,
        long p50,
        long p95,
        long p99,
        long min,
        long max,
        double mean
) {
    public static LatencyMetrics from(String strategy, long[] samplesMs) {
        if (samplesMs.length == 0) {
            return new LatencyMetrics(strategy, 0, 0, 0, 0, 0, 0, 0);
        }
        long[] sorted = samplesMs.clone();
        Arrays.sort(sorted);
        double sum = 0;
        for (long v : sorted) sum += v;
        return new LatencyMetrics(
                strategy,
                sorted.length,
                percentile(sorted, 0.50),
                percentile(sorted, 0.95),
                percentile(sorted, 0.99),
                sorted[0],
                sorted[sorted.length - 1],
                sum / sorted.length
        );
    }

    private static long percentile(long[] sorted, double p) {
        if (sorted.length == 0) return 0;
        int idx = (int) Math.ceil(p * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, idx))];
    }

    public List<Long> asRow() {
        return List.of(p50, p95, p99, min, max, (long) mean);
    }
}
