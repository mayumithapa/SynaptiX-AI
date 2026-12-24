package com.synaptix.ai.intent;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IntentManagerTest {

    @Test
    void supersedeRaisesVersionAndInvalidatesPrior() {
        var m = new IntentManager(new SimpleMeterRegistry());
        var first = m.finalise("Open Gmail");
        assertThat(m.isStillCurrent(first.intentId(), first.version())).isTrue();

        var second = m.supersedeWith("Actually, open GitHub");
        assertThat(second.intentId()).isNotEqualTo(first.intentId());
        assertThat(m.isStillCurrent(first.intentId(), first.version())).isFalse();
        assertThat(m.isStillCurrent(second.intentId(), second.version())).isTrue();
    }

    @Test
    void draftThenFinaliseKeepsSameIntentId() {
        var m = new IntentManager(new SimpleMeterRegistry());
        var d = m.updateDraft("open gmai");
        var f = m.finalise("open gmail");
        assertThat(f.intentId()).isEqualTo(d.intentId());
        assertThat(f.version()).isGreaterThan(d.version());
    }
}
