package com.sky.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssistantReplyVO implements Serializable {

    private String reply;

    /** The assistant changed the cart, so the page should reload it. */
    private boolean cartChanged;

    /** The reply is a fallback (assistant off, limit reached or agent down), not the agent's answer. */
    private boolean degraded;
}
