package com.synaptix.ai.voice;

import com.synaptix.ai.intent.IntentManager;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;

/**
 * Bridges the transcriber to the IntentManager.
 *
 * Partial transcripts: update the draft (no action triggers).
 * Final transcripts: if an actionable intent already exists and the new transcript is
 *   materially different, call supersedeWith to force a fresh intent id and cancel
 *   downstream work. Otherwise call finalize.
 *
 * The "materially different" judgement is simple here (string inequality after trim).
 * A more sophisticated implementation could embed and cosine-distance.
 */
@Component
public class VoiceRecognitionEngine {

    private static final Logger log = LoggerFactory.getLogger(VoiceRecognitionEngine.class);

    private final StreamingTranscriber transcriber;
    private final IntentManager intentManager;
    private Disposable subscription;

    public VoiceRecognitionEngine(StreamingTranscriber transcriber, IntentManager intentManager) {
        this.transcriber = transcriber;
        this.intentManager = intentManager;
    }

    @PostConstruct
    public void start() {
        subscription = transcriber.transcripts().subscribe(this::onTranscript, err ->
                log.error("transcript stream failed", err));
        transcriber.start();
        log.info("Voice recognition started");
    }

    @PreDestroy
    public void stop() {
        if (subscription != null) subscription.dispose();
        transcriber.stop();
    }

    private void onTranscript(TranscriptEvent ev) {
        String text = ev.text() == null ? "" : ev.text().trim();
        if (text.isEmpty()) return;

        if (!ev.isFinal()) {
            intentManager.updateDraft(text);
            return;
        }

        var current = intentManager.current();
        if (current.isPresent()
                && current.get().isActionable()
                && !current.get().transcript().equalsIgnoreCase(text)) {
            log.info("Mid-task instruction change — superseding: '{}' -> '{}'",
                    current.get().transcript(), text);
            intentManager.supersedeWith(text);
        } else {
            intentManager.finalise(text);
        }
    }
}
