package com.sky.controller.user;

import com.sky.dto.AssistantChatDTO;
import com.sky.result.Result;
import com.sky.service.AssistantService;
import com.sky.vo.AssistantReplyVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/user/assistant")
@Api(tags = "AI Ordering Assistant API")
public class AssistantController {

    @Autowired
    private AssistantService assistantService;

    /**
     * Sends one message to the AI ordering assistant. The assistant can read the menu, the cart and
     * the customer's orders, and set cart quantities. It cannot place, pay for or cancel orders.
     * Messages are not logged: customers may mention allergies or other personal details.
     */
    @PostMapping("/chat")
    @ApiOperation("Chat")
    public Result<AssistantReplyVO> chat(@RequestBody AssistantChatDTO assistantChatDTO) {
        return Result.success(assistantService.chat(assistantChatDTO));
    }
}
