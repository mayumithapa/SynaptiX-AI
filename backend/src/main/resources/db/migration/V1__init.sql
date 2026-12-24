-- SynaptiX AI initial schema. Compatible with PostgreSQL 16 and H2 (with PostgreSQL mode).

CREATE TABLE intents (
    id           BIGSERIAL PRIMARY KEY,
    intent_id    UUID         NOT NULL,
    version      BIGINT       NOT NULL,
    transcript   VARCHAR(4000) NOT NULL,
    created_at   TIMESTAMP    NOT NULL,
    closed_at    TIMESTAMP,
    status       VARCHAR(32)  NOT NULL
);

CREATE INDEX idx_intent_business_id ON intents(intent_id);
CREATE INDEX idx_intent_status      ON intents(status);

CREATE TABLE actions (
    id                  BIGSERIAL PRIMARY KEY,
    intent_pk           BIGINT       NOT NULL REFERENCES intents(id) ON DELETE CASCADE,
    action_id           VARCHAR(64)  NOT NULL,
    intent_version      BIGINT       NOT NULL,
    frame_version       BIGINT       NOT NULL,
    type                VARCHAR(32)  NOT NULL,
    target_description  VARCHAR(512),
    confidence          DOUBLE PRECISION NOT NULL,
    executed_at         TIMESTAMP    NOT NULL,
    success             BOOLEAN      NOT NULL,
    latency_ms          BIGINT       NOT NULL,
    result_message      VARCHAR(512)
);

CREATE INDEX idx_action_business_id ON actions(action_id);
CREATE INDEX idx_action_intent_pk   ON actions(intent_pk);
CREATE INDEX idx_action_type        ON actions(type);
