package com.synaptix.ai.inference;

import com.synaptix.ai.capture.Frame;
import com.synaptix.ai.intent.Intent;

public record InferenceRequest(Intent intent, Frame frame) {
    public long intentVersion() { return intent.version(); }
    public long screenVersion() { return frame.screenVersion(); }
}
