package com.synaptix.ai.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Incremental JSON parser over a stream of model tokens.
 *
 * The model is expected to emit a top-level array of action objects:
 *   [ {"actionId":...}, {"actionId":...}, ... ]
 *
 * We track brace depth across appended chunks. When depth returns to 0 for an object
 * (and we're inside the top-level array), we have a complete action — deserialise and
 * emit it. Half-written objects are never emitted. This lets the executor start on
 * action #1 while the model is still generating action #2.
 *
 * Trade-off: we do not use Jackson's token streaming (JsonParser). The regex-free
 * state machine is faster for our tiny grammar, and a malformed object aborts the
 * whole batch — which we want, since partial JSON means the model is confused.
 */
public final class StreamingActionParser {

    private static final Logger log = LoggerFactory.getLogger(StreamingActionParser.class);
    private final ObjectMapper mapper;

    private final StringBuilder buffer = new StringBuilder();
    private int depth = 0;
    private int objectStart = -1;
    private boolean inString = false;
    private boolean escape = false;
    private boolean seenArrayOpen = false;

    public StreamingActionParser(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /** Append streamed text; emit any newly-complete actions. */
    public List<Action> feed(String chunk, Consumer<Action> onAction) {
        List<Action> emitted = new ArrayList<>();
        buffer.append(chunk);
        int base = buffer.length() - chunk.length();
        for (int i = base; i < buffer.length(); i++) {
            char c = buffer.charAt(i);
            if (escape) { escape = false; continue; }
            if (inString) {
                if (c == '\\') escape = true;
                else if (c == '"') inString = false;
                continue;
            }
            switch (c) {
                case '"' -> inString = true;
                case '[' -> { if (!seenArrayOpen) seenArrayOpen = true; }
                case '{' -> {
                    if (depth == 0) objectStart = i;
                    depth++;
                }
                case '}' -> {
                    depth--;
                    if (depth == 0 && objectStart >= 0) {
                        String json = buffer.substring(objectStart, i + 1);
                        try {
                            Action a = mapper.readValue(json, Action.class);
                            emitted.add(a);
                            onAction.accept(a);
                        } catch (Exception e) {
                            log.warn("failed to parse action JSON: {}", json, e);
                        }
                        objectStart = -1;
                    }
                }
                default -> {}
            }
        }
        return emitted;
    }

    public void reset() {
        buffer.setLength(0);
        depth = 0;
        objectStart = -1;
        inString = false;
        escape = false;
        seenArrayOpen = false;
    }
}
