package com.synaptix.ai.action;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Bounded blocking queue between the inference loop (producer) and the executor
 * loop (consumer).
 *
 * Bounded by design — if the model emits actions faster than the OS can execute them,
 * we want the pressure visible at the producer (so inference can throttle itself or
 * decline to continue), not hidden in unbounded memory growth.
 *
 * offer() returns false on full; the inference engine treats this as a signal to
 * cancel its current stream and wait.
 */
@Component
public class ActionQueue {

    private final BlockingQueue<Action> queue;

    public ActionQueue(MeterRegistry meters,
                       @Value("${synaptix.action.queue-capacity:128}") int capacity) {
        this.queue = new ArrayBlockingQueue<>(capacity);
        meters.gauge("synaptix.action.queue.size", queue, BlockingQueue::size);
        meters.gauge("synaptix.action.queue.capacity", capacity);
    }

    public boolean offer(Action action) {
        return queue.offer(action);
    }

    public Action take() throws InterruptedException {
        return queue.take();
    }

    public Action poll(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }

    public void drain() {
        queue.clear();
    }

    public int size() {
        return queue.size();
    }
}
