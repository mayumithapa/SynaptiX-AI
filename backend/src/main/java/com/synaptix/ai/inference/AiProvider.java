package com.synaptix.ai.inference;

import reactor.core.publisher.Flux;

/**
 * Provider boundary. One implementation per AI backend. Swapping a provider must not
 * require touching anything else in the agent.
 *
 * Contract: stream() returns a Flux of raw model text chunks. The InferenceEngine owns
 * parsing them into structured Actions via StreamingActionParser. Keeping parsing
 * outside the provider means a new provider only needs HTTP streaming + prompt assembly;
 * action semantics stay centralised.
 */
public interface AiProvider {
    String name();
    Flux<String> stream(InferenceRequest request);
}
