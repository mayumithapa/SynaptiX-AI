package com.synaptix.ai.inference;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tool-calling surface the AI model can invoke directly. Each @Tool method appends a
 * plan entry to {@link #plan()}; the provider drains it into an Action-JSON stream at
 * end-of-response. Not thread-safe — one instance per in-flight AI call.
 *
 * Trade-off vs JSON-output providers: tool-calling guarantees type safety at the model
 * boundary (no malformed JSON possible) but loses the mid-stream dispatch benefit —
 * actions are collected, not streamed per object. The concurrent-vs-sequential
 * benchmark is unaffected because that measures first-action latency regardless of
 * provider shape; the ActionQueue still receives each action individually.
 */
public class ComputerControlTools {

    private final List<Map<String, Object>> plan = new ArrayList<>();

    public List<Map<String, Object>> plan() { return plan; }

    @Tool(description = "Move the mouse to the given screen pixel and left-click once.")
    public String click(
            @ToolParam(description = "absolute X pixel") int x,
            @ToolParam(description = "absolute Y pixel") int y,
            @ToolParam(description = "short human-readable target") String targetDescription) {
        record("CLICK", Map.of("x", x, "y", y), targetDescription);
        return "queued CLICK(" + x + "," + y + ") on \"" + targetDescription + "\"";
    }

    @Tool(description = "Double-click at the given screen pixel.")
    public String doubleClick(
            @ToolParam(description = "absolute X pixel") int x,
            @ToolParam(description = "absolute Y pixel") int y,
            @ToolParam(description = "short human-readable target") String targetDescription) {
        record("DOUBLE_CLICK", Map.of("x", x, "y", y), targetDescription);
        return "queued DOUBLE_CLICK(" + x + "," + y + ")";
    }

    @Tool(description = "Right-click at the given screen pixel (opens context menu).")
    public String rightClick(
            @ToolParam(description = "absolute X pixel") int x,
            @ToolParam(description = "absolute Y pixel") int y,
            @ToolParam(description = "short human-readable target") String targetDescription) {
        record("RIGHT_CLICK", Map.of("x", x, "y", y), targetDescription);
        return "queued RIGHT_CLICK(" + x + "," + y + ")";
    }

    @Tool(description = "Type a string of characters into the currently focused control.")
    public String typeText(
            @ToolParam(description = "text to type") String text,
            @ToolParam(description = "short human-readable target") String targetDescription) {
        record("TYPE_TEXT", Map.of("text", text), targetDescription);
        return "queued TYPE_TEXT (" + text.length() + " chars)";
    }

    @Tool(description = "Press a single named key, e.g. ENTER, TAB, ESC, SPACE, BACKSPACE.")
    public String pressKey(
            @ToolParam(description = "key name") String key,
            @ToolParam(description = "short human-readable target") String targetDescription) {
        record("PRESS_KEY", Map.of("key", key), targetDescription);
        return "queued PRESS_KEY " + key;
    }

    @Tool(description = "Press a key combination like CTRL+S, CTRL+SHIFT+T.")
    public String keyCombination(
            @ToolParam(description = "combo spec, '+'-separated") String keys,
            @ToolParam(description = "short human-readable target") String targetDescription) {
        record("KEY_COMBINATION", Map.of("keys", keys), targetDescription);
        return "queued KEY_COMBINATION " + keys;
    }

    @Tool(description = "Scroll the mouse wheel by N notches (positive=down, negative=up).")
    public String scroll(
            @ToolParam(description = "wheel notches") int amount,
            @ToolParam(description = "short human-readable target") String targetDescription) {
        record("SCROLL", Map.of("amount", amount), targetDescription);
        return "queued SCROLL " + amount;
    }

    @Tool(description = "Call when the user's task is complete; no further actions needed.")
    public String taskComplete(
            @ToolParam(description = "summary") String summary) {
        record("TASK_COMPLETE", Map.of(), summary);
        return "task complete";
    }

    private void record(String type, Map<String, Object> params, String target) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("type", type);
        entry.put("parameters", params);
        entry.put("targetDescription", target);
        entry.put("confidence", 0.9);
        entry.put("requiresConfirmation", false);
        plan.add(entry);
    }
}
