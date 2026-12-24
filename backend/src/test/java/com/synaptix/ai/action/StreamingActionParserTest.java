package com.synaptix.ai.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StreamingActionParserTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void emitsEachObjectAsSoonAsItCloses() {
        var parser = new StreamingActionParser(mapper);
        List<Action> emitted = new ArrayList<>();
        // Arrives in deliberately unaligned chunks — never on object boundaries.
        String[] chunks = new String[]{
                "[{\"actionId\":\"a1\",\"intentId\":\"00000000-0000-0000-0000-000000000000\",",
                "\"intentVersion\":1,\"frameVersion\":2,\"type\":\"CLICK\",",
                "\"parameters\":{\"x\":450,\"y\":300},\"targetDescription\":\"x\",",
                "\"confidence\":0.9,\"requiresConfirmation\":false},",
                "{\"actionId\":\"a2\",\"intentId\":\"00000000-0000-0000-0000-000000000000\",",
                "\"intentVersion\":1,\"frameVersion\":2,\"type\":\"PRESS_KEY\",",
                "\"parameters\":{\"key\":\"ENTER\"},\"targetDescription\":\"y\",",
                "\"confidence\":0.9,\"requiresConfirmation\":false}]"
        };
        for (int i = 0; i < chunks.length; i++) {
            parser.feed(chunks[i], emitted::add);
            // After chunk index 3 the first object has fully arrived.
            if (i == 3) assertThat(emitted).hasSize(1);
        }
        assertThat(emitted).hasSize(2);
        assertThat(emitted.get(0).type()).isEqualTo(ActionType.CLICK);
        assertThat(emitted.get(1).type()).isEqualTo(ActionType.PRESS_KEY);
    }

    @Test
    void ignoresStringBracesInsideJson() {
        var parser = new StreamingActionParser(mapper);
        List<Action> emitted = new ArrayList<>();
        // The "text" contains a '}' that MUST NOT be read as object close.
        String one = "[{\"actionId\":\"a\",\"intentId\":\"00000000-0000-0000-0000-000000000000\","
                + "\"intentVersion\":1,\"frameVersion\":2,\"type\":\"TYPE_TEXT\","
                + "\"parameters\":{\"text\":\"look ma } braces\"},\"targetDescription\":\"t\","
                + "\"confidence\":0.9,\"requiresConfirmation\":false}]";
        parser.feed(one, emitted::add);
        assertThat(emitted).hasSize(1);
        assertThat(emitted.get(0).stringParam("text", "")).isEqualTo("look ma } braces");
    }
}
