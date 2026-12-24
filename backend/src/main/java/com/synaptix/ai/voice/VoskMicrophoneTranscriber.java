package com.synaptix.ai.voice;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import javax.sound.sampled.*;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Microphone-driven STT via Vosk, offline, no API key.
 *
 * Audio format: 16 kHz, 16-bit signed LE, mono — Vosk's expected input.
 * Chunk size 4096 bytes (~128 ms at 16 kHz / 16-bit mono). Partials emit on every chunk,
 * finals emit when Vosk declares a sentence boundary.
 *
 * NOT started until this provider is Spring-enabled AND the model is on disk. Mic failure
 * (no device, denied, bad format) logs loudly and leaves the Flux empty; stdin transcriber
 * can be used as fallback via a profile swap.
 */
@Component
@ConditionalOnProperty(value = "synaptix.voice.provider", havingValue = "vosk")
public class VoskMicrophoneTranscriber implements StreamingTranscriber {

    private static final Logger log = LoggerFactory.getLogger(VoskMicrophoneTranscriber.class);
    private static final int SAMPLE_RATE = 16_000;
    private static final int BYTES_PER_READ = 4096;

    private final Sinks.Many<TranscriptEvent> sink = Sinks.many().multicast().onBackpressureBuffer(256);
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final String modelName;
    private final String modelUrl;

    private Thread readerThread;
    private TargetDataLine line;
    private Model model;
    private Recognizer recognizer;

    public VoskMicrophoneTranscriber(
            @Value("${synaptix.voice.vosk.model-name:vosk-model-small-en-us-0.15}") String modelName,
            @Value("${synaptix.voice.vosk.model-url:https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip}") String modelUrl) {
        this.modelName = modelName;
        this.modelUrl = modelUrl;
    }

    @Override public Flux<TranscriptEvent> transcripts() { return sink.asFlux(); }

    @Override
    public void start() {
        if (!running.compareAndSet(false, true)) return;
        LibVosk.setLogLevel(LogLevel.WARNINGS);
        readerThread = Thread.ofVirtual().name("synaptix-vosk-mic").start(this::run);
    }

    @PreDestroy
    @Override
    public void stop() {
        if (!running.compareAndSet(true, false)) return;
        if (line != null) { line.stop(); line.close(); }
        if (recognizer != null) recognizer.close();
        if (model != null) model.close();
        if (readerThread != null) readerThread.interrupt();
    }

    private void run() {
        try {
            var provisioner = new VoskModelProvisioner(modelName, modelUrl);
            var modelPath = provisioner.ensureAvailable();
            this.model = new Model(modelPath.toString());
            this.recognizer = new Recognizer(model, SAMPLE_RATE);

            AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
            if (!AudioSystem.isLineSupported(info)) {
                log.error("Microphone not available or 16kHz/16-bit/mono unsupported");
                return;
            }
            this.line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(format, BYTES_PER_READ * 4);
            line.start();
            log.info("Vosk mic capture started ({} Hz)", SAMPLE_RATE);

            byte[] buf = new byte[BYTES_PER_READ];
            String lastPartial = "";
            while (running.get() && !Thread.currentThread().isInterrupted()) {
                int n = line.read(buf, 0, buf.length);
                if (n <= 0) continue;
                if (recognizer.acceptWaveForm(buf, n)) {
                    String text = extractField(recognizer.getResult(), "text");
                    if (!text.isBlank()) sink.tryEmitNext(TranscriptEvent.finalResult(text));
                    lastPartial = "";
                } else {
                    String partial = extractField(recognizer.getPartialResult(), "partial");
                    if (!partial.isBlank() && !partial.equals(lastPartial)) {
                        sink.tryEmitNext(TranscriptEvent.partial(partial));
                        lastPartial = partial;
                    }
                }
            }
        } catch (IOException | LineUnavailableException e) {
            log.error("Vosk mic transcriber failed to start: {}", e.toString());
        } catch (Throwable t) {
            log.error("Vosk mic transcriber crashed", t);
        }
    }

    private String extractField(String json, String field) {
        try {
            JsonNode n = mapper.readTree(json);
            JsonNode v = n.get(field);
            return v == null ? "" : v.asText("");
        } catch (Exception e) {
            return "";
        }
    }
}
