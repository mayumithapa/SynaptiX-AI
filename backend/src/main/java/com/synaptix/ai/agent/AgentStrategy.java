package com.synaptix.ai.agent;

public interface AgentStrategy {
    String name();
    void start();
    void stop();
    boolean isRunning();
}
