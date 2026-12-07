package com.sky.properties;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Settings for the AI ordering assistant, which runs as the separate agent-service (Python).
 */
@Component
@ConfigurationProperties(prefix = "sky.assistant")
@Data
public class AssistantProperties {

    /** Off by default: the assistant needs the agent service and an LLM API key. */
    private boolean enabled = false;

    /** Base URL of the agent service, for example http://agent-service:8000. */
    private String url = "http://localhost:8000";

    /** Shared secret the agent service checks, so that only this backend can call it. */
    @ToString.Exclude
    private String internalToken;

    /** One answer can take several LLM calls, so this is much longer than for other HTTP calls. */
    private int readTimeoutSeconds = 60;

    /** Messages one customer may send per day (UTC). Every message costs LLM tokens. */
    private int dailyLimitPerUser = 30;

    /** Messages all customers together may send per day, a cap on the whole LLM bill. */
    private int dailyLimitTotal = 300;
}
