package com.sky.utils;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.JSONObject;
import com.sky.exception.AssistantUnavailableException;
import com.sky.properties.AssistantProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.util.EntityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Calls the agent service (the Python AI assistant) over HTTP.
 */
@Component
@Slf4j
public class AssistantClient {

    @Autowired
    private AssistantProperties assistantProperties;

    /** Each call holds a connection for the whole answer, so allow more than the default 2 per host. */
    private final CloseableHttpClient httpClient = HttpClients.custom()
            .setMaxConnPerRoute(20)
            .setMaxConnTotal(20)
            .build();

    /**
     * While the agent service or its LLM is down, every message would wait for a timeout and fail
     * anyway. When at least half of the last 10 calls failed (counting only once 5 calls have been
     * made), the breaker opens: calls fail at once for 30 seconds, then 2 trial calls decide whether
     * it closes again. The same settings as the Stripe breaker in StripePayUtil.
     */
    private final CircuitBreaker circuitBreaker = CircuitBreaker.of("assistant", CircuitBreakerConfig.custom()
            .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
            .slidingWindowSize(10)
            .minimumNumberOfCalls(5)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(30))
            .permittedNumberOfCallsInHalfOpenState(2)
            .recordException(e -> e instanceof AssistantUnavailableException && ((AssistantUnavailableException) e).isOutage())
            .build());

    public AssistantClient() {
        circuitBreaker.getEventPublisher().onStateTransition(
                event -> log.warn("Assistant circuit breaker: {}", event.getStateTransition()));
    }

    /**
     * Sends one customer message and returns the agent's answer: {"reply": "...", "cart_changed": true}.
     *
     * @param threadId  conversation key, which the agent uses to remember earlier messages
     * @param userToken a short-lived token the agent uses to call this backend as the customer
     */
    public JSONObject chat(String threadId, String message, String userToken) {
        String internalToken = assistantProperties.getInternalToken();
        if (internalToken == null || internalToken.isEmpty()) {
            throw new AssistantUnavailableException("The assistant's internal token is not configured", false);
        }
        try {
            return circuitBreaker.executeSupplier(() -> send(threadId, message, userToken, internalToken));
        } catch (CallNotPermittedException open) {
            throw new AssistantUnavailableException("Assistant calls are paused after repeated failures (circuit breaker open)", false);
        }
    }

    /** Circuit breaker state, for monitoring: CLOSED, OPEN or HALF_OPEN. */
    public String circuitBreakerState() {
        return circuitBreaker.getState().name();
    }

    private JSONObject send(String threadId, String message, String userToken, String internalToken) {
        String baseUrl = assistantProperties.getUrl().replaceAll("/+$", "");
        HttpPost request = new HttpPost(baseUrl + "/chat");
        request.setConfig(RequestConfig.custom()
                .setConnectTimeout(3_000)
                .setConnectionRequestTimeout(3_000)
                .setSocketTimeout(assistantProperties.getReadTimeoutSeconds() * 1_000)
                .build());
        request.setHeader("X-Internal-Token", internalToken);
        request.setHeader("X-User-Token", userToken);
        JSONObject body = new JSONObject();
        body.put("thread_id", threadId);
        body.put("message", message);
        request.setEntity(new StringEntity(body.toJSONString(), ContentType.APPLICATION_JSON));

        try (CloseableHttpResponse response = httpClient.execute(request)) {
            int status = response.getStatusLine().getStatusCode();
            String text = response.getEntity() == null ? "" : EntityUtils.toString(response.getEntity(), StandardCharsets.UTF_8);
            if (status >= 200 && status < 300) {
                JSONObject answer = JSON.parseObject(text);
                if (answer == null) {
                    throw new AssistantUnavailableException("The agent service sent an empty answer", true);
                }
                return answer;
            }
            // 5xx and 429 mean the agent or its LLM is failing; another 4xx means this backend sent a bad request.
            boolean outage = status >= 500 || status == 429;
            throw new AssistantUnavailableException("The agent service answered " + status + ": " + abbreviate(text), outage);
        } catch (IOException e) {
            throw new AssistantUnavailableException("The agent service did not answer: " + e, true);
        } catch (JSONException e) {
            throw new AssistantUnavailableException("The agent service sent something other than JSON", true);
        }
    }

    private static String abbreviate(String text) {
        return text.length() <= 200 ? text : text.substring(0, 200) + "...";
    }

    @PreDestroy
    public void close() throws IOException {
        httpClient.close();
    }
}
