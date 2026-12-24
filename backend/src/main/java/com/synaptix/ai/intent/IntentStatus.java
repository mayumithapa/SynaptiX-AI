package com.synaptix.ai.intent;

public enum IntentStatus {
    /** Partial transcript, user is still speaking. Not actionable yet. */
    DRAFTING,
    /** Finalised by endpointing — the agent should start reasoning against this. */
    ACTIONABLE,
    /** Replaced by a newer intent version. All in-flight work tagged with this must stop. */
    SUPERSEDED,
    /** User or safety engine cancelled it. */
    CANCELLED,
    /** All planned actions executed, agent reported TASK_COMPLETE. */
    COMPLETED
}
