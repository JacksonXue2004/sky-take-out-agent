package com.sky.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.sky.constant.JwtClaimsConstant;
import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.AssistantChatDTO;
import com.sky.exception.AssistantBusinessException;
import com.sky.exception.AssistantUnavailableException;
import com.sky.properties.AssistantProperties;
import com.sky.properties.JwtProperties;
import com.sky.utils.AssistantClient;
import com.sky.utils.JwtUtil;
import com.sky.vo.AssistantReplyVO;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssistantServiceImplTest {

    private static final Long USER_ID = 7L;
    private static final String CONVERSATION = "3f2b6c1e-9a4d-4c3b-8e2f-1a2b3c4d5e6f";
    // Test-only secret; real secrets come from configuration and are never committed.
    private static final String USER_SECRET = "test-user-secret";

    @Spy
    private AssistantProperties assistantProperties = new AssistantProperties();
    @Spy
    private JwtProperties jwtProperties = new JwtProperties();
    @Mock
    private AssistantClient assistantClient;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> counters;

    @InjectMocks
    private AssistantServiceImpl assistantService;

    @BeforeEach
    void setUp() {
        assistantProperties.setEnabled(true);
        assistantProperties.setDailyLimitPerUser(30);
        assistantProperties.setDailyLimitTotal(300);
        jwtProperties.setUserSecretKey(USER_SECRET);
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(counters);
        BaseContext.setCurrentId(USER_ID);
    }

    @AfterEach
    void signOut() {
        BaseContext.removeCurrentId();
    }

    @Test
    void passesTheMessageInTheCustomersOwnConversationWithAShortLivedToken() {
        when(counters.increment(anyString())).thenReturn(1L);
        JSONObject answer = new JSONObject();
        answer.put("reply", "Added 2 Kung Pao Chicken (Mild) to your cart.");
        answer.put("cart_changed", true);
        when(assistantClient.chat(anyString(), anyString(), anyString())).thenReturn(answer);

        AssistantReplyVO reply = assistantService.chat(request("  two kung pao chicken, mild  "));

        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(assistantClient).chat(eq("user-7:" + CONVERSATION), eq("two kung pao chicken, mild"), token.capture());
        Claims claims = JwtUtil.parseJWT(USER_SECRET, token.getValue());
        assertEquals(USER_ID.toString(), claims.get(JwtClaimsConstant.USER_ID).toString());
        long lifetime = claims.getExpiration().getTime() - System.currentTimeMillis();
        assertTrue(lifetime > 0 && lifetime <= AssistantServiceImpl.AGENT_TOKEN_TTL_MILLIS);
        assertEquals("Added 2 Kung Pao Chicken (Mild) to your cart.", reply.getReply());
        assertTrue(reply.isCartChanged());
        assertFalse(reply.isDegraded());
    }

    @Test
    void theFirstMessageOfTheDayStartsCountersThatExpire() {
        when(counters.increment(anyString())).thenReturn(1L, 2L);
        when(assistantClient.chat(anyString(), anyString(), anyString())).thenReturn(JSONObject.parseObject("{\"reply\":\"Hi\"}"));

        assistantService.chat(request("hi"));

        // Only the counter that was just created (count 1) gets an expiry.
        verify(stringRedisTemplate).expire(eq(userKeyForToday()), eq(Duration.ofDays(2)));
        verify(stringRedisTemplate, never()).expire(eq(totalKeyForToday()), any(Duration.class));
    }

    @Test
    void refusesACustomerOverTheirDailyLimitWithoutTouchingTheSharedCounter() {
        when(counters.increment(userKeyForToday())).thenReturn(31L);

        AssistantReplyVO reply = assistantService.chat(request("hi"));

        assertEquals(AssistantServiceImpl.USER_LIMIT_REACHED, reply.getReply());
        assertTrue(reply.isDegraded());
        verify(counters, never()).increment(totalKeyForToday());
        verifyNoInteractions(assistantClient);
    }

    @Test
    void refusesEveryoneOnceTheSharedDailyLimitIsUsed() {
        when(counters.increment(anyString())).thenReturn(1L, 301L);

        AssistantReplyVO reply = assistantService.chat(request("hi"));

        assertEquals(AssistantServiceImpl.TOTAL_LIMIT_REACHED, reply.getReply());
        verifyNoInteractions(assistantClient);
    }

    @Test
    void refusesWhenTheCountersCannotBeReached() {
        when(counters.increment(anyString())).thenThrow(new RedisConnectionFailureException("Redis is down"));

        AssistantReplyVO reply = assistantService.chat(request("hi"));

        assertEquals(AssistantServiceImpl.UNAVAILABLE, reply.getReply());
        assertTrue(reply.isDegraded());
        verifyNoInteractions(assistantClient);
    }

    @Test
    void answersWithAFallbackWhenTheAgentFails() {
        when(counters.increment(anyString())).thenReturn(1L);
        when(assistantClient.chat(anyString(), anyString(), anyString()))
                .thenThrow(new AssistantUnavailableException("The agent service answered 503", true));

        AssistantReplyVO reply = assistantService.chat(request("hi"));

        assertEquals(AssistantServiceImpl.UNAVAILABLE, reply.getReply());
        assertTrue(reply.isDegraded());
        assertFalse(reply.isCartChanged());
    }

    @Test
    void answersWithAFallbackWhenTheAssistantIsTurnedOff() {
        assistantProperties.setEnabled(false);

        AssistantReplyVO reply = assistantService.chat(request("hi"));

        assertTrue(reply.isDegraded());
        verifyNoInteractions(assistantClient, stringRedisTemplate);
    }

    @Test
    void rejectsEmptyOrOverlongMessages() {
        StringBuilder overlong = new StringBuilder();
        for (int i = 0; i <= AssistantServiceImpl.MAX_MESSAGE_LENGTH; i++) {
            overlong.append('a');
        }
        for (String message : new String[]{null, "   ", overlong.toString()}) {
            AssistantBusinessException e = assertThrows(AssistantBusinessException.class,
                    () -> assistantService.chat(request(message)));
            assertEquals(MessageConstant.ASSISTANT_MESSAGE_INVALID, e.getMessage());
        }
        verifyNoInteractions(assistantClient, stringRedisTemplate);
    }

    @Test
    void rejectsConversationIdsThatCouldBreakOutOfTheThreadKey() {
        AssistantChatDTO request = request("hi");
        request.setConversationId("abc:user-8:xyz");

        AssistantBusinessException e = assertThrows(AssistantBusinessException.class, () -> assistantService.chat(request));

        assertEquals(MessageConstant.ASSISTANT_CONVERSATION_INVALID, e.getMessage());
    }

    private static AssistantChatDTO request(String message) {
        AssistantChatDTO request = new AssistantChatDTO();
        request.setConversationId(CONVERSATION);
        request.setMessage(message);
        return request;
    }

    private static String userKeyForToday() {
        return "assistant:messages:" + LocalDate.now(ZoneOffset.UTC) + ":user:" + USER_ID;
    }

    private static String totalKeyForToday() {
        return "assistant:messages:" + LocalDate.now(ZoneOffset.UTC) + ":total";
    }
}
