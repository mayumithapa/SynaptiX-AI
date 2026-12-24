package com.synaptix.ai.voice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Dev-mode "transcriber": reads one line at a time from stdin and emits it as a final
 * transcript. Enables running the whole pipeline without a mic or STT API key.
 *
 * NOT for production. Mic capture + Vosk/Whisper lives behind the same interface.
 */
@Component
@ConditionalOnProperty(value = "synaptix.voice.provider", havingValue = "stdin", matchIfMissing = true)
public class StdinTranscriber implements StreamingTranscriber {

    private static final Logger log = LoggerFactory.getLogger(StdinTranscriber.class);
    private final Sinks.Many<TranscriptEvent> sink = Sinks.many().multicast().onBackpressureBuffer(64);
    private volatile Thread reader;

    @Override
    public Flux<TranscriptEvent> transcripts() {
        return sink.asFlux();
    }

    @Override
    public void start() {
        if (reader != null) return;
        reader = Thread.ofVirtual().name("synaptix-stdin").start(() -> {
            try (var r = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                String line;
                while (!Thread.currentThread().isInterrupted() && (line = r.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) continue;
                    log.info("stdin intent: '{}'", trimmed);
                    sink.tryEmitNext(TranscriptEvent.finalResult(trimmed));
                }
            } catch (Exception e) {
                log.debug("stdin transcriber ended: {}", e.toString());
            }
        });
    }

    @Override
    public void stop() {
        if (reader != null) reader.interrupt();
    }
}
