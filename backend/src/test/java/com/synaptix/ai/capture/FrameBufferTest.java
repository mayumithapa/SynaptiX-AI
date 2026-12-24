package com.synaptix.ai.capture;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class FrameBufferTest {

    @Test
    void publishReplacesPriorUnconsumedFrame_latestWins() {
        var buf = new FrameBuffer(new SimpleMeterRegistry());
        buf.publish(frame(1));
        buf.publish(frame(2));
        buf.publish(frame(3));
        Frame taken = buf.tryTake();
        assertThat(taken).isNotNull();
        assertThat(taken.frameId()).isEqualTo(3);
        assertThat(buf.tryTake()).isNull();
    }

    @Test
    void tryTakeReturnsNullWhenEmpty() {
        var buf = new FrameBuffer(new SimpleMeterRegistry());
        assertThat(buf.tryTake()).isNull();
    }

    @Test
    void peekDoesNotConsume() {
        var buf = new FrameBuffer(new SimpleMeterRegistry());
        buf.publish(frame(42));
        assertThat(buf.peek().frameId()).isEqualTo(42);
        assertThat(buf.peek().frameId()).isEqualTo(42);
        assertThat(buf.tryTake().frameId()).isEqualTo(42);
        assertThat(buf.peek()).isNull();
    }

    private static Frame frame(long id) {
        return new Frame(id, id, Instant.now(), 1920, 1080, new byte[]{1, 2, 3}, id * 17L);
    }
}
