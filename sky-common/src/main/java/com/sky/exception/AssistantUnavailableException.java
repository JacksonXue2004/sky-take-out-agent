package com.sky.exception;

/**
 * The agent service did not answer usefully. The customer gets a fallback reply, never this message.
 */
public class AssistantUnavailableException extends RuntimeException {

    /**
     * True when the agent service or its LLM is failing (no answer, timeout, 5xx, 429), which counts
     * toward opening the circuit breaker. False for this backend's own mistakes, such as a 4xx.
     */
    private final boolean outage;

    public AssistantUnavailableException(String message, boolean outage) {
        super(message);
        this.outage = outage;
    }

    public boolean isOutage() {
        return outage;
    }
}
