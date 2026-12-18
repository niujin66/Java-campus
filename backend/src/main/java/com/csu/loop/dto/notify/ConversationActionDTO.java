package com.csu.loop.dto.notify;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * X09 会话统一动作入参 DTO（发文本 / 报价 / 接受 / 拒绝 / 撤回）。
 *
 * <p>契约真源：概要设计 V1.5 第四章 X09 与关键接口详述「4、从会话报价到正式单」。
 * 五个动作共用一条报文，分支字段按 {@code action} 取用：</p>
 *
 * <ul>
 *   <li>{@code send}：{@code conversationId} 或首条用 {@code itemId}，配 {@code content}；</li>
 *   <li>{@code quote}：{@code conversationId + expectedVersion + settlement}
 *       （cash 带 {@code dealPrice}；goods 带 {@code offerItemId}；skill 带 {@code serviceTerms/serviceDue/serviceDelivery}）；</li>
 *   <li>{@code accept}/{@code reject}：{@code conversationId + quoteId + expectedVersion}；</li>
 *   <li>{@code withdraw}：{@code conversationId + expectedVersion}（撤回本人当前报价）。</li>
 * </ul>
 *
 * <p>{@code requestKey} 必填且 ≤36：写库列 {@code trade_message.request_key char(36) NOT NULL}，
 * 由 {@code uk_message_request(thread_id, sender_id, request_key)} 兜底防重。</p>
 */
public class ConversationActionDTO {

    /** 动作：send / quote / accept / reject / withdraw */
    @NotBlank(message = "action 不能为空")
    @Pattern(regexp = "^(send|quote|accept|reject|withdraw)$",
            message = "action 仅支持 send、quote、accept、reject、withdraw")
    private String action;

    /** 去重键：同一动作重试必须复用同一个 key */
    @NotBlank(message = "requestKey 不能为空")
    @Size(max = 36, message = "requestKey 不能超过 36 字符")
    private String requestKey;

    /** 已有会话编号；首条 send 可缺省并改用 itemId 建/复用会话 */
    private Long conversationId;

    /** 首条 send 的目标物品编号（用于按 uk_trade_thread 建或复用会话） */
    private Long itemId;

    /** 文本消息正文（≤500，对齐 trade_message.content） */
    @Size(max = 500, message = "消息内容不能超过 500 字")
    private String content;

    /** 乐观锁：接受/拒绝/撤回/新报价都必须回传当前协商版本 */
    @Min(value = 0, message = "协商版本号不合法")
    private Integer expectedVersion;

    /** 被接受/拒绝的报价消息编号 */
    private Long quoteId;

    /** 结算方式：goods / cash / skill */
    @Pattern(regexp = "^(goods|cash|skill)$", message = "结算方式仅支持 goods、cash 或 skill")
    private String settlement;

    /** cash 报价金额（落库前 setScale(2, HALF_UP)，必须为正） */
    private BigDecimal dealPrice;

    /** goods 报价的换取物编号（必须为报价人本人名下在售物品） */
    private Long offerItemId;

    /** skill 报价的服务内容与交付约定（≤500） */
    @Size(max = 500, message = "服务内容不能超过 500 字")
    private String serviceTerms;

    /** skill 报价的交付期限：yyyy-MM-dd HH:mm:ss（Asia/Shanghai） */
    @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}(:\\d{2})?$",
            message = "交付期限格式应为 yyyy-MM-dd HH:mm:ss")
    private String serviceDue;

    /** skill 报价的交付渠道或方式（≤100） */
    @Size(max = 100, message = "交付方式不能超过 100 字")
    private String serviceDelivery;

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }

    public Long getConversationId() {
        return conversationId;
    }

    public void setConversationId(Long conversationId) {
        this.conversationId = conversationId;
    }

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Integer getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Integer expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public Long getQuoteId() {
        return quoteId;
    }

    public void setQuoteId(Long quoteId) {
        this.quoteId = quoteId;
    }

    public String getSettlement() {
        return settlement;
    }

    public void setSettlement(String settlement) {
        this.settlement = settlement;
    }

    public BigDecimal getDealPrice() {
        return dealPrice;
    }

    public void setDealPrice(BigDecimal dealPrice) {
        this.dealPrice = dealPrice;
    }

    public Long getOfferItemId() {
        return offerItemId;
    }

    public void setOfferItemId(Long offerItemId) {
        this.offerItemId = offerItemId;
    }

    public String getServiceTerms() {
        return serviceTerms;
    }

    public void setServiceTerms(String serviceTerms) {
        this.serviceTerms = serviceTerms;
    }

    public String getServiceDue() {
        return serviceDue;
    }

    public void setServiceDue(String serviceDue) {
        this.serviceDue = serviceDue;
    }

    public String getServiceDelivery() {
        return serviceDelivery;
    }

    public void setServiceDelivery(String serviceDelivery) {
        this.serviceDelivery = serviceDelivery;
    }
}
