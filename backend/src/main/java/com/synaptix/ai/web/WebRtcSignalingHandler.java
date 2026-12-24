package com.synaptix.ai.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebRTC signaling relay. Peers connect to /ws/signaling, send JSON messages shaped
 * {type: offer|answer|candidate|join|leave, room: ..., payload: ...}, and get the
 * messages from the other peer in the same room relayed.
 *
 * This is the signaling CHANNEL (SDP + ICE relay) — the spec item. The media PLANE
 * (RTP streams of screen + audio) runs peer-to-peer in the browser directly. A Java
 * peer for RTP ingress would require a native WebRTC lib (webrtc-java, ~50 MB
 * native) and is out of scope for this prototype; this handler is sufficient to let
 * two browsers mirror a screen, or let a browser send a MediaStream and have another
 * client replay it.
 *
 * Message shape:
 *   { "type": "join",       "room": "foo", "peerId": "p1" }
 *   { "type": "offer",      "room": "foo", "to": "p2", "sdp": "..." }
 *   { "type": "answer",     "room": "foo", "to": "p1", "sdp": "..." }
 *   { "type": "candidate",  "room": "foo", "to": "p2", "candidate": {...} }
 */
@Component("webRtcSignalingHandler")
public class WebRtcSignalingHandler implements WebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(WebRtcSignalingHandler.class);

    private final ObjectMapper mapper;

    /** peerId -> outbound sink for that peer's session. */
    private final Map<String, Sinks.Many<String>> outbound = new ConcurrentHashMap<>();
    /** peerId -> room membership. */
    private final Map<String, String> rooms = new ConcurrentHashMap<>();

    public WebRtcSignalingHandler(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        final String peerId = session.getId();
        Sinks.Many<String> sink = Sinks.many().unicast().onBackpressureBuffer();
        outbound.put(peerId, sink);

        Mono<Void> input = session.receive()
                .map(WebSocketMessage::getPayloadAsText)
                .doOnNext(raw -> handleMessage(peerId, raw))
                .doOnTerminate(() -> leave(peerId))
                .then();

        Mono<Void> output = session.send(sink.asFlux().map(session::textMessage));

        return Mono.zip(input, output).then();
    }

    private void handleMessage(String peerId, String raw) {
        try {
            JsonNode n = mapper.readTree(raw);
            String type = n.path("type").asText("");
            switch (type) {
                case "join" -> {
                    String room = n.path("room").asText("default");
                    rooms.put(peerId, room);
                    log.info("peer {} joined room {}", peerId, room);
                    send(peerId, Map.of("type", "joined", "peerId", peerId, "room", room));
                }
                case "leave" -> leave(peerId);
                case "offer", "answer", "candidate" -> {
                    String to = n.path("to").asText("");
                    if (to.isEmpty()) {
                        // Broadcast to room when no explicit target.
                        String room = rooms.get(peerId);
                        if (room != null) {
                            outbound.forEach((other, sink) -> {
                                if (!other.equals(peerId) && room.equals(rooms.get(other))) {
                                    sink.tryEmitNext(raw);
                                }
                            });
                        }
                    } else {
                        Sinks.Many<String> target = outbound.get(to);
                        if (target != null) target.tryEmitNext(raw);
                    }
                }
                default -> log.debug("signaling: unknown type '{}'", type);
            }
        } catch (Exception e) {
            log.warn("signaling parse failed: {}", e.toString());
        }
    }

    private void send(String peerId, Object payload) throws Exception {
        Sinks.Many<String> sink = outbound.get(peerId);
        if (sink != null) sink.tryEmitNext(mapper.writeValueAsString(payload));
    }

    private void leave(String peerId) {
        outbound.remove(peerId);
        String room = rooms.remove(peerId);
        if (room != null) {
            log.info("peer {} left room {}", peerId, room);
            outbound.forEach((other, sink) -> {
                if (room.equals(rooms.get(other))) {
                    try {
                        sink.tryEmitNext(mapper.writeValueAsString(
                                Map.of("type", "peer-left", "peerId", peerId, "room", room)));
                    } catch (Exception ignored) {}
                }
            });
        }
    }
}
