package com.synaptix.ai.persistence;

import com.synaptix.ai.action.Action;
import com.synaptix.ai.action.ActionResult;
import com.synaptix.ai.intent.Intent;
import io.micrometer.observation.annotation.Observed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * Persists intents and the actions executed under them. Writes happen asynchronously on
 * the inference virtual-thread executor so the action-execution loop is never blocked
 * on JDBC. Observed with OpenTelemetry so the spans show up alongside the agent flow.
 *
 * Transactions are managed via TransactionTemplate rather than @Transactional because the
 * entry point is a CompletableFuture lambda on a different thread; Spring's proxy would
 * not wrap self-invocations from that lambda.
 */
@Service
public class HistoryService {

    private static final Logger log = LoggerFactory.getLogger(HistoryService.class);

    private final IntentRepository intents;
    private final ActionRepository actions;
    private final ExecutorService async;
    private final TransactionTemplate tx;

    public HistoryService(IntentRepository intents,
                          ActionRepository actions,
                          @Qualifier("inferenceExecutor") ExecutorService async,
                          PlatformTransactionManager txManager) {
        this.intents = intents;
        this.actions = actions;
        this.async = async;
        this.tx = new TransactionTemplate(txManager);
    }

    /** Fire-and-forget persistence of a completed action. */
    @Observed(name = "synaptix.history.record")
    public CompletableFuture<Void> recordAction(Intent intent, Action action, ActionResult result) {
        return CompletableFuture.runAsync(() -> {
            try {
                tx.executeWithoutResult(status -> persist(intent, action, result));
            } catch (Exception e) {
                log.warn("failed to persist action {}: {}", action.actionId(), e.toString());
            }
        }, async);
    }

    public void closeIntent(Intent intent) {
        CompletableFuture.runAsync(() -> {
            try {
                tx.executeWithoutResult(status ->
                        intents.findFirstByIntentIdOrderByVersionDesc(intent.intentId())
                                .ifPresent(ir -> ir.close(intent.status().name(), Instant.now())));
            } catch (Exception e) {
                log.warn("failed to close intent {}: {}", intent.intentId(), e.toString());
            }
        }, async);
    }

    private void persist(Intent intent, Action action, ActionResult result) {
        IntentRecord ir = intents.findFirstByIntentIdOrderByVersionDesc(intent.intentId())
                .orElseGet(() -> intents.save(new IntentRecord(
                        intent.intentId(),
                        intent.version(),
                        intent.transcript(),
                        intent.createdAt(),
                        intent.status().name())));
        var ar = new ActionRecord(
                action.actionId(),
                action.intentVersion(),
                action.frameVersion(),
                action.type().name(),
                action.targetDescription(),
                action.confidence(),
                Instant.now(),
                result.success(),
                result.latencyMs(),
                result.message());
        ir.addAction(ar);
        intents.save(ir);
    }

    public long countCompleted() {
        return intents.countByStatus("COMPLETED");
    }
}
