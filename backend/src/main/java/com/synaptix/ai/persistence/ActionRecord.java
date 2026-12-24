package com.synaptix.ai.persistence;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "actions",
       indexes = {@Index(name = "idx_action_business_id", columnList = "action_id")})
public class ActionRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "intent_pk", nullable = false)
    private IntentRecord intent;

    @Column(name = "action_id", length = 64, nullable = false)
    private String actionId;

    @Column(name = "intent_version", nullable = false)
    private long intentVersion;

    @Column(name = "frame_version", nullable = false)
    private long frameVersion;

    @Column(length = 32, nullable = false)
    private String type;

    @Column(name = "target_description", length = 512)
    private String targetDescription;

    @Column(nullable = false)
    private double confidence;

    @Column(name = "executed_at", nullable = false)
    private Instant executedAt;

    @Column(nullable = false)
    private boolean success;

    @Column(name = "latency_ms", nullable = false)
    private long latencyMs;

    @Column(name = "result_message", length = 512)
    private String resultMessage;

    protected ActionRecord() {}

    public ActionRecord(String actionId, long intentVersion, long frameVersion, String type,
                        String targetDescription, double confidence, Instant executedAt,
                        boolean success, long latencyMs, String resultMessage) {
        this.actionId = actionId;
        this.intentVersion = intentVersion;
        this.frameVersion = frameVersion;
        this.type = type;
        this.targetDescription = targetDescription;
        this.confidence = confidence;
        this.executedAt = executedAt;
        this.success = success;
        this.latencyMs = latencyMs;
        this.resultMessage = resultMessage;
    }

    void setIntent(IntentRecord intent) { this.intent = intent; }

    public Long id() { return id; }
    public String actionId() { return actionId; }
    public long intentVersion() { return intentVersion; }
    public long frameVersion() { return frameVersion; }
    public String type() { return type; }
    public String targetDescription() { return targetDescription; }
    public double confidence() { return confidence; }
    public Instant executedAt() { return executedAt; }
    public boolean success() { return success; }
    public long latencyMs() { return latencyMs; }
    public String resultMessage() { return resultMessage; }
}
