package com.synaptix.ai.inference;

import com.synaptix.ai.action.ActionType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Deterministic stand-in for benchmarking and demos. Emits a canned action script
 * one chunk at a time with a small simulated per-token delay, modelling a streaming
 * cloud API without requiring an API key or burning credits.
 *
 * This is what lets the architecture be benchmarked end-to-end — sequential vs
 * concurrent — WITHOUT the noise of real network variance on every run.
 */
@Component
@ConditionalOnProperty(value = "synaptix.inference.provider", havingValue = "mock", matchIfMissing = true)
public class MockAiProvider implements AiProvider {

    private static final Duration FIRST_TOKEN_DELAY = Duration.ofMillis(180);
    private static final Duration PER_CHUNK_DELAY = Duration.ofMillis(20);
    private static final int CHUNK_SIZE = 32;

    private final AtomicLong actionCounter = new AtomicLong();

    @Override public String name() { return "mock"; }

    @Override
    public Flux<String> stream(InferenceRequest req) {
        UUID intentId = req.intent().intentId();
        long iv = req.intentVersion();
        long fv = req.screenVersion();
        String transcript = req.intent().transcript().toLowerCase();
        ActionType type = decideType(transcript);
        String body = switch (type) {
            case TYPE_TEXT -> "\"parameters\":{\"text\":\"hello\"},\"targetDescription\":\"generic input\"";
            case PRESS_KEY -> "\"parameters\":{\"key\":\"ENTER\"},\"targetDescription\":\"submit\"";
            case SCROLL -> "\"parameters\":{\"amount\":3},\"targetDescription\":\"page\"";
            case TASK_COMPLETE -> "\"parameters\":{},\"targetDescription\":\"done\"";
            default -> "\"parameters\":{\"x\":450,\"y\":300},\"targetDescription\":\"mock target\"";
        };
        // Three-action plan — matches the system prompt's cap in SpringAiChatProvider.
        // A multi-action plan is where the concurrent architecture shows its win: the
        // first action becomes executable 1/3 of the way through the stream instead of
        // waiting for the final token.
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < 3; i++) {
            if (i > 0) json.append(',');
            String id = "mock-" + actionCounter.incrementAndGet();
            json.append("{")
                .append("\"actionId\":\"").append(id).append("\",")
                .append("\"intentId\":\"").append(intentId).append("\",")
                .append("\"intentVersion\":").append(iv).append(',')
                .append("\"frameVersion\":").append(fv).append(',')
                .append("\"type\":\"").append(type.name()).append("\",")
                .append(body).append(',')
                .append("\"confidence\":0.92,")
                .append("\"requiresConfirmation\":false")
                .append("}");
        }
        json.append("]");
        List<String> chunks = chunk(json.toString(), CHUNK_SIZE);
        return Flux.fromIterable(chunks)
                .delayElements(PER_CHUNK_DELAY)
                .delaySubscription(FIRST_TOKEN_DELAY);
    }

    private ActionType decideType(String t) {
        if (t.contains("type") || t.contains("write")) return ActionType.TYPE_TEXT;
        if (t.contains("press") || t.contains("enter") || t.contains("submit")) return ActionType.PRESS_KEY;
        if (t.contains("scroll")) return ActionType.SCROLL;
        if (t.contains("done") || t.contains("complete")) return ActionType.TASK_COMPLETE;
        return ActionType.CLICK;
    }

    private static List<String> chunk(String s, int size) {
        var out = new java.util.ArrayList<String>(s.length() / size + 1);
        for (int i = 0; i < s.length(); i += size) {
            out.add(s.substring(i, Math.min(s.length(), i + size)));
        }
        return out;
    }
}
