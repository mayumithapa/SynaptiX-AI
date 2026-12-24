package com.synaptix.ai.voice;

import reactor.core.publisher.Flux;

/**
 * Adapter boundary between SynaptiX and whatever streaming STT service is wired up.
 *
 * Implementations:
 *   - StdinTranscriber (bundled)              — paste a line, treated as final transcript.
 *                                               Lets the pipeline be driven in tests and demos.
 *   - VoskStreamingTranscriber (TODO)         — offline, zero-cost.
 *   - DeepgramStreamingTranscriber (TODO)     — low-latency streaming cloud STT.
 *
 * Contract: emit TranscriptEvent as speech accumulates. Partial events are DRAFTING;
 * emit a final event when endpointing fires. Downstream (VoiceRecognitionEngine)
 * decides what to do.
 */
public interface StreamingTranscriber {
    Flux<TranscriptEvent> transcripts();
    void start();
    void stop();
}
