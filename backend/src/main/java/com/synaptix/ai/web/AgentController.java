package com.synaptix.ai.web;

import com.synaptix.ai.agent.ConcurrentAgent;
import com.synaptix.ai.agent.SequentialAgent;
import com.synaptix.ai.benchmark.BenchmarkRunner;
import com.synaptix.ai.intent.IntentManager;
import com.synaptix.ai.safety.SafetyEngine;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;

@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final SequentialAgent sequential;
    private final ConcurrentAgent concurrent;
    private final IntentManager intents;
    private final SafetyEngine safety;
    private final BenchmarkRunner benchmark;

    public AgentController(SequentialAgent sequential,
                           ConcurrentAgent concurrent,
                           IntentManager intents,
                           SafetyEngine safety,
                           BenchmarkRunner benchmark) {
        this.sequential = sequential;
        this.concurrent = concurrent;
        this.intents = intents;
        this.safety = safety;
        this.benchmark = benchmark;
    }

    @PostMapping("/start/{strategy}")
    public ResponseEntity<Map<String, Object>> start(@PathVariable String strategy) {
        switch (strategy) {
            case "sequential" -> { concurrent.stop(); sequential.start(); }
            case "concurrent" -> { sequential.stop(); concurrent.start(); }
            default -> { return ResponseEntity.badRequest().body(Map.of("error", "unknown strategy")); }
        }
        return ResponseEntity.ok(Map.of("running", strategy));
    }

    @PostMapping("/stop")
    public ResponseEntity<Map<String, Object>> stop() {
        sequential.stop();
        concurrent.stop();
        return ResponseEntity.ok(Map.of("stopped", true));
    }

    @PostMapping("/intent")
    public ResponseEntity<Map<String, Object>> submitIntent(@RequestBody Map<String, String> body) {
        var t = body.getOrDefault("transcript", "").trim();
        if (t.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error", "empty"));
        var next = intents.supersedeWith(t);
        return ResponseEntity.ok(Map.of("intentId", next.intentId(), "version", next.version()));
    }

    @PostMapping("/safety/emergency-stop")
    public ResponseEntity<Map<String, Object>> estop() {
        safety.triggerEmergencyStop();
        return ResponseEntity.ok(Map.of("stopped", true));
    }

    @PostMapping("/safety/clear")
    public ResponseEntity<Map<String, Object>> clear() {
        safety.clearEmergencyStop();
        return ResponseEntity.ok(Map.of("cleared", true));
    }

    @PostMapping("/benchmark")
    public Mono<ResponseEntity<BenchmarkRunner.BenchmarkReport>> runBenchmark(
            @RequestParam(defaultValue = "20") int runs) {
        return benchmark.runAsync(runs).map(ResponseEntity::ok);
    }

    @GetMapping("/state")
    public ResponseEntity<Map<String, Object>> state() {
        var out = new java.util.HashMap<String, Object>();
        out.put("sequentialRunning", sequential.isRunning());
        out.put("concurrentRunning", concurrent.isRunning());
        out.put("emergencyStopped", safety.isEmergencyStopped());
        out.put("currentIntent", intents.current().orElse(null));
        return ResponseEntity.ok(out);
    }
}
