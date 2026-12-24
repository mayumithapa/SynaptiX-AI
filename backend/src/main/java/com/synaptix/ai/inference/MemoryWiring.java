package com.synaptix.ai.inference;

import com.synaptix.ai.intent.IntentManager;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

/**
 * Wires IntentManager supersede events to ActionMemory cleanup. Lives in its own bean so
 * IntentManager keeps zero knowledge of what listens to it.
 */
@Component
class MemoryWiring {
    private final IntentManager intents;
    private final ActionMemory memory;

    MemoryWiring(IntentManager intents, ActionMemory memory) {
        this.intents = intents;
        this.memory = memory;
    }

    @PostConstruct
    void start() {
        intents.onSupersede(memory::forget);
    }
}
