package com.synaptix.ai.persistence;

import com.synaptix.ai.action.Action;
import com.synaptix.ai.action.ActionResult;
import com.synaptix.ai.action.ActionType;
import com.synaptix.ai.intent.Intent;
import com.synaptix.ai.intent.IntentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.transaction.TransactionAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Spins up a real Postgres via Testcontainers, runs Flyway migrations, and exercises the
 * persist path end-to-end. Sliced test — does NOT boot the full Spring app, so GUI beans
 * (ScreenCaptureEngine, RobotActionExecutor, VoiceRecognitionEngine) are never loaded.
 */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({HistoryService.class, HistoryServiceIT.TestExecConfig.class})
class HistoryServiceIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TestExecConfig {
        @Bean("inferenceExecutor")
        @Primary
        ExecutorService inferenceExecutor() {
            return Executors.newSingleThreadExecutor();
        }
    }

    @Autowired HistoryService history;
    @Autowired IntentRepository intents;
    @Autowired ActionRepository actions;

    @Test
    void persistsIntentAndItsActions() {
        var intentId = UUID.randomUUID();
        var intent = new Intent(intentId, 1L, "open notepad", Instant.now(), Instant.now(), IntentStatus.ACTIONABLE);
        var action = new Action("a-1", intentId, 1L, 7L, ActionType.CLICK,
                Map.of("x", 400, "y", 300), "start menu", 0.95, false,
                Instant.now(), Instant.now().plusMillis(1500));

        history.recordAction(intent, action, ActionResult.ok(action, 12)).join();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            var ir = intents.findFirstByIntentIdOrderByVersionDesc(intentId);
            assertThat(ir).isPresent();
            assertThat(ir.get().actions()).hasSize(1);
            assertThat(ir.get().actions().get(0).type()).isEqualTo("CLICK");
            assertThat(actions.count()).isGreaterThanOrEqualTo(1);
        });
    }
}
