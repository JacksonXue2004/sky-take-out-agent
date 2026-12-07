package com.sky.utils;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.exception.AssistantUnavailableException;
import com.sky.properties.AssistantProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs AssistantClient against a small local HTTP server that plays the agent service. */
class AssistantClientTest {

    // Test-only values; real secrets come from configuration and are never committed.
    private static final String INTERNAL_TOKEN = "test-internal-token";
    private static final String USER_TOKEN = "test-user-token";

    private HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicReference<String> seenInternalToken = new AtomicReference<>();
    private final AtomicReference<String> seenUserToken = new AtomicReference<>();
    private final AtomicReference<String> seenBody = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String answer = "{\"reply\":\"Hello\",\"cart_changed\":false}";
    private volatile long delayMillis = 0;

    private AssistantProperties properties;
    private AssistantClient client;

    @BeforeEach
    void startAgent() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat", exchange -> {
            requests.incrementAndGet();
            seenInternalToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            seenUserToken.set(exchange.getRequestHeaders().getFirst("X-User-Token"));
            seenBody.set(read(exchange.getRequestBody()));
            if (delayMillis > 0) {
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();

        properties = new AssistantProperties();
        properties.setUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        properties.setInternalToken(INTERNAL_TOKEN);
        properties.setReadTimeoutSeconds(1);
        client = new AssistantClient();
        ReflectionTestUtils.setField(client, "assistantProperties", properties);
    }

    @AfterEach
    void stopAgent() throws IOException {
        server.stop(0);
        client.close();
    }

    @Test
    void sendsTheMessageWithBothTokensAndReadsTheAnswer() {
        JSONObject reply = client.chat("user-7:conversation-1", "Two Kung Pao Chicken, please", USER_TOKEN);

        assertEquals("Hello", reply.getString("reply"));
        assertEquals(INTERNAL_TOKEN, seenInternalToken.get());
        assertEquals(USER_TOKEN, seenUserToken.get());
        JSONObject body = JSON.parseObject(seenBody.get());
        assertEquals("user-7:conversation-1", body.getString("thread_id"));
        assertEquals("Two Kung Pao Chicken, please", body.getString("message"));
    }

    @Test
    void aServerErrorCountsAsAnOutage() {
        status = 503;

        AssistantUnavailableException e = assertThrows(AssistantUnavailableException.class, this::chat);

        assertTrue(e.isOutage());
    }

    @Test
    void aRejectedRequestIsThisBackendsFaultNotAnOutage() {
        status = 401;

        AssistantUnavailableException e = assertThrows(AssistantUnavailableException.class, this::chat);

        assertFalse(e.isOutage());
    }

    @Test
    void aSlowAnswerTimesOut() {
        delayMillis = 2_000;

        AssistantUnavailableException e = assertThrows(AssistantUnavailableException.class, this::chat);

        assertTrue(e.isOutage());
    }

    @Test
    void anAnswerThatIsNotJsonCountsAsAnOutage() {
        answer = "<html>Bad Gateway</html>";

        AssistantUnavailableException e = assertThrows(AssistantUnavailableException.class, this::chat);

        assertTrue(e.isOutage());
    }

    @Test
    void afterRepeatedFailuresCallsStopReachingTheAgent() {
        status = 503;
        for (int i = 0; i < 5; i++) {
            assertThrows(AssistantUnavailableException.class, this::chat);
        }

        AssistantUnavailableException e = assertThrows(AssistantUnavailableException.class, this::chat);

        assertEquals(5, requests.get());
        assertEquals("OPEN", client.circuitBreakerState());
        assertTrue(e.getMessage().contains("circuit breaker open"));
    }

    @Test
    void refusesToCallWithoutAnInternalToken() {
        properties.setInternalToken("");

        assertThrows(AssistantUnavailableException.class, this::chat);

        assertEquals(0, requests.get());
    }

    private JSONObject chat() {
        return client.chat("user-7:conversation-1", "hi", USER_TOKEN);
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = in.read(buffer)) > 0) {
            out.write(buffer, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
