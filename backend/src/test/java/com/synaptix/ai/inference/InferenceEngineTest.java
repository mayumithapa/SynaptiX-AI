package com.synaptix.ai.inference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.synaptix.ai.action.Action;
import com.synaptix.ai.action.ActionQueue;
import com.synaptix.ai.action.ActionType;
import com.synaptix.ai.capture.Frame;
import com.synaptix.ai.capture.FrameBuffer;
import com.synaptix.ai.intent.Intent;
import com.synaptix.ai.intent.IntentManager;
import com.synaptix.ai.intent.IntentStatus;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Mocks AiProvider so we can assert that InferenceEngine:
 *   1. feeds the streamed chunks into StreamingActionParser
 *   2. pushes each complete Action onto the ActionQueue
 *   3. skips pushing when the live intent has moved past the planned one
 */
class InferenceEngineTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void streamingProviderOutputLandsInActionQueue() throws Exception {
        var provider = Mockito.mock(AiProvider.class);
        var meters = new SimpleMeterRegistry();
        var frameBuffer = new FrameBuffer(meters);
        var intents = new IntentManager(meters);
        var queue = new ActionQueue(meters, 16);
        var engine = new InferenceEngine(List.of(provider), frameBuffer, intents, queue, mapper, meters);

        Intent intent = intents.finalise("do the thing");
        Frame frame = new Frame(1, 1, Instant.now(), 1920, 1080, new byte[]{1}, 0L);

        String json = """
                [{"actionId":"a1","intentId":"%s","intentVersion":%d,"frameVersion":1,
                 "type":"CLICK","parameters":{"x":100,"y":200},"targetDescription":"btn",
                 "confidence":0.9,"requiresConfirmation":false}]"""
                .formatted(intent.intentId(), intent.version());
        when(provider.stream(any())).thenReturn(Flux.fromArray(json.split("(?<=\\G.{24})")));

        engine.dispatch(intent, frame);

        Action out = queue.poll(2, TimeUnit.SECONDS);
        assertThat(out).isNotNull();
        assertThat(out.type()).isEqualTo(ActionType.CLICK);
        assertThat(out.intParam("x", -1)).isEqualTo(100);
        assertThat(out.intParam("y", -1)).isEqualTo(200);
    }

    @Test
    void actionIsDroppedWhenItsIntentHasBeenSuperseded() throws Exception {
        var provider = Mockito.mock(AiProvider.class);
        var meters = new SimpleMeterRegistry();
        var frameBuffer = new FrameBuffer(meters);
        var intents = new IntentManager(meters);
        var queue = new ActionQueue(meters, 16);
        var engine = new InferenceEngine(List.of(provider), frameBuffer, intents, queue, mapper, meters);

        Intent stale = intents.finalise("first task");
        Frame frame = new Frame(1, 1, Instant.now(), 1920, 1080, new byte[]{1}, 0L);

        // Supersede BEFORE we tell the engine to dispatch the stale intent's planned action.
        Intent fresh = intents.supersedeWith("second task");
        assertThat(fresh.intentId()).isNotEqualTo(stale.intentId());
        assertThat(stale.status()).isEqualTo(IntentStatus.ACTIONABLE); // local copy — the live one is different

        String json = """
                [{"actionId":"zombie","intentId":"%s","intentVersion":%d,"frameVersion":1,
                 "type":"CLICK","parameters":{"x":1,"y":1},"targetDescription":"gone",
                 "confidence":0.9,"requiresConfirmation":false}]"""
                .formatted(stale.intentId(), stale.version());
        when(provider.stream(any())).thenReturn(Flux.just(json));

        engine.dispatch(stale, frame);

        Action out = queue.poll(500, TimeUnit.MILLISECONDS);
        assertThat(out).isNull();
    }

    @Test
    void intentIsStillCurrentCheckRespectsVersion() {
        var meters = new SimpleMeterRegistry();
        var intents = new IntentManager(meters);
        Intent first = intents.finalise("hello");
        assertThat(intents.isStillCurrent(first.intentId(), first.version())).isTrue();

        intents.supersedeWith("world");
        assertThat(intents.isStillCurrent(first.intentId(), first.version())).isFalse();
    }

    // Sanity — UUID generation is fine, surfacing here so Mockito mocks pick up anything odd
    @Test
    void mockitoCanMockAiProvider() {
        var p = Mockito.mock(AiProvider.class);
        when(p.name()).thenReturn("fake");
        assertThat(p.name()).isEqualTo("fake");
        assertThat(UUID.randomUUID()).isNotNull();
    }
}
