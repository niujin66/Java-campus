package com.csu.loop.controller;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.notify.ConversationActionDTO;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.service.TradeConversationService;
import com.csu.loop.util.Result;
import com.csu.loop.vo.ConversationActionVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 交易会话与结构化报价 HTTP 层（X08、X09）。
 *
 * <p>X08 一个路径两种出参（概要设计原文：{@code Page<ConversationView>} 或
 * {@code {conversation, history:Page<MessageView>}}）：不传 {@code conversationId} 返回会话清单，
 * 传了则返回该会话 + 历史分页。</p>
 *
 * <p>操作人一律取自 {@code @RequestAttribute(LoginService.REQUEST_ACCOUNT)} 的会话主体；
 * 本层不注入 Mapper，只调用 {@link TradeConversationService}。</p>
 */
@RestController
@RequestMapping("/api")
public class TradeConversationController {

    private final TradeConversationService conversations;

    public TradeConversationController(TradeConversationService conversations) {
        this.conversations = conversations;
    }

    /** X08 会话清单（conversationId 缺省）或单会话历史（带 conversationId） */
    @GetMapping("/notify/conversations")
    public Result<?> conversations(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                   PageQuery query,
                                   @RequestParam(name = "conversationId", required = false) Long conversationId) {
        if (conversationId == null) {
            return Result.ok(conversations.list(query, account.principal()));
        }
        return Result.ok(conversations.detail(conversationId, query, account.principal()));
    }

    /** X09 统一动作：发送消息 / 发起报价 / 接受报价 / 拒绝报价 / 撤回报价 */
    @PostMapping("/notify/conversation/action")
    public Result<ConversationActionVO> act(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                            @Valid @RequestBody ConversationActionDTO request) {
        return Result.ok(conversations.act(request, account.principal()));
    }
}
