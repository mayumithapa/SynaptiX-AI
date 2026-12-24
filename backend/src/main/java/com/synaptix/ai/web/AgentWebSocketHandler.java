package com.synaptix.ai.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.synaptix.ai.intent.IntentManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Map;

/**
 * WebSocket feed. One multiplexed stream per client: intent events + periodic
 * agent-state heartbeat. Frontend parses the "type" field and routes.
 *
 * Deliberately not accepting incoming client messages yet — the REST endpoints handle
 * commands. Could be bidirectional later if we add low-latency intent push from the UI.
 */
@Component("agentWebSocketHandler")
public class AgentWebSocketHandler implements WebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(AgentWebSocketHandler.class);

    private final IntentManager intents;
    private final ObjectMapper mapper;

    public AgentWebSocketHandler(IntentManager intents, ObjectMapper mapper) {
        this.intents = intents;
        this.mapper = mapper;
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        Flux<String> intentStream = intents.events().map(this::wrapIntent);
        Flux<String> heartbeat = Flux.interval(Duration.ofSeconds(2))
                .map(tick -> toJson(Map.of("type", "heartbeat", "t", System.currentTimeMillis())));
        Flux<String> merged = Flux.merge(intentStream, heartbeat);
        return session.send(merged.map(session::textMessage));
    }

    private String wrapIntent(com.synaptix.ai.intent.Intent intent) {
        return toJson(Map.of("type", "intent", "payload", intent));
    }

    private String toJson(Object o) {
        try { return mapper.writeValueAsString(o); }
        catch (Exception e) { log.warn("ws serialise failed", e); return "{}"; }
    }
}
