package com.synaptix.ai.persistence;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Durable record of every actionable intent the agent has seen. Written at supersede or
 * on completion so the full task history survives restarts. Keyed by a surrogate so that
 * the business intentId can repeat (it won't, but we don't rely on that).
 */
@Entity
@Table(name = "intents",
       indexes = {@Index(name = "idx_intent_business_id", columnList = "intent_id")})
public class IntentRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "intent_id", nullable = false)
    @JdbcTypeCode(SqlTypes.UUID)
    private UUID intentId;

    @Column(nullable = false)
    private long version;

    @Column(length = 4000, nullable = false)
    private String transcript;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(length = 32, nullable = false)
    private String status;

    @OneToMany(mappedBy = "intent", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<ActionRecord> actions = new ArrayList<>();

    protected IntentRecord() {}

    public IntentRecord(UUID intentId, long version, String transcript, Instant createdAt, String status) {
        this.intentId = intentId;
        this.version = version;
        this.transcript = transcript;
        this.createdAt = createdAt;
        this.status = status;
    }

    public Long id() { return id; }
    public UUID intentId() { return intentId; }
    public long version() { return version; }
    public String transcript() { return transcript; }
    public Instant createdAt() { return createdAt; }
    public Instant closedAt() { return closedAt; }
    public String status() { return status; }
    public List<ActionRecord> actions() { return actions; }

    public void close(String finalStatus, Instant at) {
        this.status = finalStatus;
        this.closedAt = at;
    }

    public void addAction(ActionRecord a) {
        a.setIntent(this);
        this.actions.add(a);
    }
}
