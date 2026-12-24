package com.synaptix.ai.inference;

import com.synaptix.ai.action.Action;
import com.synaptix.ai.action.ActionResult;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bounded per-intent memory of (action, result) so the brain knows what it just did.
 *
 * Capped at 5 entries per intent so the prompt doesn't grow without bound. On supersede
 * we clear the entry — the new task shouldn't inherit the prior task's actions.
 */
@Component
public class ActionMemory {

    private static final int CAP = 5;

    private final Map<UUID, Deque<Entry>> byIntent = new ConcurrentHashMap<>();

    public void record(Action action, ActionResult result) {
        Deque<Entry> dq = byIntent.computeIfAbsent(action.intentId(), k -> new ArrayDeque<>());
        synchronized (dq) {
            dq.addLast(new Entry(action.type().name(), action.targetDescription(),
                    result.success(), result.message()));
            while (dq.size() > CAP) dq.removeFirst();
        }
    }

    public void forget(UUID intentId) {
        byIntent.remove(intentId);
    }

    /** Compact string for injection into the system prompt. "" if nothing recorded yet. */
    public String recent(UUID intentId, int max) {
        Deque<Entry> dq = byIntent.get(intentId);
        if (dq == null || dq.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nPrevious actions in this task (oldest first):\n");
        int i = 0;
        synchronized (dq) {
            for (Entry e : dq) {
                if (i++ >= max) break;
                sb.append("  - ").append(e.type);
                if (e.target != null && !e.target.isBlank()) sb.append(" on \"").append(e.target).append('"');
                sb.append(e.ok ? " [ok]" : " [failed: " + e.message + "]").append('\n');
            }
        }
        return sb.toString();
    }

    private record Entry(String type, String target, boolean ok, String message) {}
}
