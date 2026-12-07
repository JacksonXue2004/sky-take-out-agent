package com.sky.service;

import com.sky.dto.AssistantChatDTO;
import com.sky.vo.AssistantReplyVO;

public interface AssistantService {

    /** Passes the signed-in customer's message to the AI assistant and returns its reply. */
    AssistantReplyVO chat(AssistantChatDTO assistantChatDTO);
}
