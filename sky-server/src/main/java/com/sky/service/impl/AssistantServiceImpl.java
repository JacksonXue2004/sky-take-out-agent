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
import com.sky.service.AssistantService;
import com.sky.utils.AssistantClient;
import com.sky.utils.JwtUtil;
import com.sky.vo.AssistantReplyVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The backend's gate in front of the AI assistant. The browser never talks to the agent service:
 * this class checks who is asking, how much they have used today, and copes when the agent fails.
 */
@Service
@Slf4j
public class AssistantServiceImpl implements AssistantService {

    static final int MAX_MESSAGE_LENGTH = 500;
    private static final Pattern CONVERSATION_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");

    /** The agent gets its own short-lived token for each message, never the customer's own token. */
    static final long AGENT_TOKEN_TTL_MILLIS = 5 * 60 * 1000;

    static final String UNAVAILABLE = "The assistant is unavailable right now. You can still order from the menu.";
    static final String USER_LIMIT_REACHED = "You have used the assistant as much as allowed for today. You can still order from the menu.";
    static final String TOTAL_LIMIT_REACHED = "The assistant has answered all it can for today. You can still order from the menu.";

    @Autowired
    private AssistantProperties assistantProperties;
    @Autowired
    private AssistantClient assistantClient;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public AssistantReplyVO chat(AssistantChatDTO dto) {
        String message = dto.getMessage() == null ? "" : dto.getMessage().trim();
        if (message.isEmpty() || message.length() > MAX_MESSAGE_LENGTH) {
            throw new AssistantBusinessException(MessageConstant.ASSISTANT_MESSAGE_INVALID);
        }
        if (dto.getConversationId() == null || !CONVERSATION_ID.matcher(dto.getConversationId()).matches()) {
            throw new AssistantBusinessException(MessageConstant.ASSISTANT_CONVERSATION_INVALID);
        }
        if (!assistantProperties.isEnabled()) {
            return fallback(UNAVAILABLE);
        }

        Long userId = BaseContext.getCurrentId();
        String refusal = useDailyAllowance(userId);
        if (refusal != null) {
            return fallback(refusal);
        }

        // The user id comes from the verified token, so one customer can never reach another's conversation.
        String threadId = "user-" + userId + ":" + dto.getConversationId();
        try {
            JSONObject answer = assistantClient.chat(threadId, message, agentToken(userId));
            String reply = answer.getString("reply");
            if (reply == null || reply.trim().isEmpty()) {
                return fallback(UNAVAILABLE);
            }
            return AssistantReplyVO.builder()
                    .reply(reply)
                    .cartChanged(answer.getBooleanValue("cart_changed"))
                    .degraded(false)
                    .build();
        } catch (AssistantUnavailableException e) {
            log.warn("The assistant could not answer: {}", e.getMessage());
            return fallback(UNAVAILABLE);
        }
    }

    /**
     * Counts this message against the customer's and everyone's allowance for today (UTC) and returns
     * why it is refused, or null. The counters live in Redis under keys that contain the date, so a
     * new day starts from zero; the expiry only cleans up old keys.
     */
    private String useDailyAllowance(Long userId) {
        String day = LocalDate.now(ZoneOffset.UTC).toString();
        try {
            if (increment("assistant:messages:" + day + ":user:" + userId) > assistantProperties.getDailyLimitPerUser()) {
                return USER_LIMIT_REACHED;
            }
            // Counted only for customers within their own limit, so one customer cannot use up everyone's.
            if (increment("assistant:messages:" + day + ":total") > assistantProperties.getDailyLimitTotal()) {
                return TOTAL_LIMIT_REACHED;
            }
            return null;
        } catch (Exception e) {
            // Without the counters nothing limits the LLM bill, so refuse instead of guessing.
            log.warn("Could not count assistant messages, refusing this one: {}", e.toString());
            return UNAVAILABLE;
        }
    }

    private long increment(String key) {
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count == null) {
            throw new IllegalStateException("Redis returned no count for " + key);
        }
        if (count == 1) {
            stringRedisTemplate.expire(key, Duration.ofDays(2));
        }
        return count;
    }

    /** A token for the same customer that expires in minutes, so a leak from the agent side is short-lived. */
    private String agentToken(Long userId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.USER_ID, userId);
        return JwtUtil.createJWT(jwtProperties.getUserSecretKey(), AGENT_TOKEN_TTL_MILLIS, claims);
    }

    private static AssistantReplyVO fallback(String reply) {
        return AssistantReplyVO.builder().reply(reply).cartChanged(false).degraded(true).build();
    }
}
