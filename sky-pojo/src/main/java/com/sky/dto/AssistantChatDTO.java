package com.sky.dto;

import lombok.Data;

import java.io.Serializable;

@Data
public class AssistantChatDTO implements Serializable {

    /** Chosen by the browser (a UUID); a new value starts a new conversation. */
    private String conversationId;

    /** What the customer typed, at most 500 characters. */
    private String message;
}
