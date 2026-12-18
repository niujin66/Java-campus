package com.csu.loop.util;

import com.csu.loop.entity.Notify;

/**
 * 站内通知模板渲染（纯函数，便于单测）。
 *
 * <p>契约真源：{@code sql/schema.sql} 的 {@code notify} 表（{@code title varchar(100)}、
 * {@code content varchar(500)}、{@code notify_type ∈ order/audit/credit/system}、
 * {@code decision} 普通通知为 NULL）与概要设计 V1.5 第四章 B32～B34/X04。</p>
 *
 * <p><b>requestKey 口径（重要）</b>：{@code uk_invite_request(sender_id, request_key)} 是唯一键，
 * 因此只有「与本次提交一一对应」的首个通知（B08 建单）才携带业务 requestKey；
 * 后续节点（确认/取消/完成/核销/预约/超时/接受报价）一律置 NULL——唯一索引允许多个 NULL，
 * 既不会互相撞键丢失通知，也不会把下游事件错误地当成同一次提交。</p>
 */
public final class NotifyTemplates {

    /** notify.notify_type：交易/流转类通知 */
    public static final String TYPE_ORDER = "order";
    /** notify.notify_type：审核类通知（含捐赠审核等） */
    public static final String TYPE_AUDIT = "audit";
    /** notify.notify_type：系统类通知（含技能互换邀约/答复等） */
    public static final String TYPE_SYSTEM = "system";

    /** notify.title 上限（varchar(100)） */
    public static final int TITLE_MAX_LENGTH = 100;
    /** notify.content 上限（varchar(500)，schema 定义；落库前截断） */
    public static final int CONTENT_MAX_LENGTH = 500;

    public static final int UNREAD = 0;

    private static final String NO_MESSAGE_HINT = "（未留言）";
    private static final String DEFAULT_ITEM_TITLE = "你的物品";

    private NotifyTemplates() {
    }

    /** 兜底归一：非空校验外的字段补齐与截断，保证落库永不因超长/空值失败。 */
    public static void normalize(Notify notify) {
        if (notify == null) {
            return;
        }
        if (notify.getNotifyType() == null) {
            notify.setNotifyType(TYPE_ORDER);
        }
        if (notify.getIsRead() == null) {
            notify.setIsRead(UNREAD);
        }
        notify.setTitle(truncate(notify.getTitle(), TITLE_MAX_LENGTH));
        notify.setContent(truncate(notify.getContent(), CONTENT_MAX_LENGTH));
    }

    public static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }

    // ------------------------------------------------------------------ 订单节点

    /** B08 建单：通知物品所有者（留言在此真正投递，不再被静默丢弃）。 */
    public static Notify orderRequest(Long toUserId, Long senderId, Long orderId, String orderNo,
                                      String itemTitle, String message, boolean skill, String requestKey) {
        String suffix = skill ? "发起了技能互助申请" : "发起了流转申请";
        String content = "对方对你发布的「" + safeItemTitle(itemTitle) + "」" + suffix
                + "，流转单号 " + orderNo + "。留言：" + (message == null || message.isBlank() ? NO_MESSAGE_HINT : message);
        return order(toUserId, senderId, orderId, "收到新的流转申请", content, requestKey);
    }

    /** B09 确认：通知发起方。 */
    public static Notify orderConfirmed(Long toUserId, Long senderId, Long orderId, String orderNo) {
        String content = "流转单 " + orderNo + " 已被对方确认，请继续约定面交时间与地点。";
        return order(toUserId, senderId, orderId, "流转申请已确认", content, null);
    }

    /** B10 取消：通知对方（物品已按持锁归属释放）。 */
    public static Notify orderCancelled(Long toUserId, Long senderId, Long orderId, String orderNo, String reason) {
        String content = "流转单 " + orderNo + " 已由对方取消。原因："
                + (reason == null || reason.isBlank() ? "用户取消" : reason) + "。物品占用已释放。";
        return order(toUserId, senderId, orderId, "流转单已取消", content, null);
    }

    /** B11 完成：通知对方（可进入履约评价）。 */
    public static Notify orderFinished(Long toUserId, Long senderId, Long orderId, String orderNo) {
        String content = "流转单 " + orderNo + " 已确认完成，双方可进行履约评价。";
        return order(toUserId, senderId, orderId, "流转单已完成", content, null);
    }

    /** B30 扫码核销：通知对方。 */
    public static Notify orderVerified(Long toUserId, Long senderId, Long orderId, String orderNo) {
        String content = "流转单 " + orderNo + " 已现场扫码核销完成，物品状态已更新为已完成。";
        return order(toUserId, senderId, orderId, "现场核销已完成", content, null);
    }

    /** B29 预约/改约：通知对方当前版本与时间地点。 */
    public static Notify appointUpdated(Long toUserId, Long senderId, Long orderId, String orderNo,
                                        String appointTime, String appointPlace, int version) {
        String content = "流转单 " + orderNo + " 的面交预约已更新为 V" + version
                + "：" + appointTime + " · " + appointPlace
                + "。请按同一版本到场，改约后旧二维码立即失效，现场出示当前版本二维码核销。";
        return order(toUserId, senderId, orderId, "面交预约已更新", content, null);
    }

    /** CloseOrderTask 超时关单（终态 5 已违约）：通知双方。 */
    public static Notify orderBreached(Long toUserId, Long orderId, String orderNo, String reason) {
        String content = "流转单 " + orderNo + " 因超过 24 小时未面交被系统自动关闭（"
                + (reason == null || reason.isBlank() ? "超时未面交" : reason) + "）。如需继续交易请重新发起流转。";
        return order(toUserId, null, orderId, "流转单已超时关闭", content, null);
    }

    /** X09 接受报价：通知报价发出方（成交条件已整体复制到正式单）。 */
    public static Notify quoteAccepted(Long toUserId, Long senderId, Long orderId, String orderNo, String itemTitle) {
        String content = "对方已接受你在「" + safeItemTitle(itemTitle) + "」会话中的报价，"
                + "已生成流转单 " + orderNo + "，请到流转单详情确认面交安排。";
        return order(toUserId, senderId, orderId, "会话报价已被接受", content, null);
    }

    /** X16 技能邀约答复：通知原邀约发起方。 */
    public static Notify skillInviteResponded(Long toUserId, Long responderId, Long skillId,
                                             String skillName, String decision) {
        boolean accepted = "accept".equals(decision);
        String title = accepted ? "技能互换邀约已被接受" : "技能互换邀约已被婉拒";
        String name = (skillName == null || skillName.isBlank()) ? "技能" : skillName;
        String content = "对方已" + (accepted ? "接受" : "婉拒") + "你关于「" + name + "」的技能互换邀约。";
        Notify notify = new Notify();
        notify.setUserId(toUserId);
        notify.setSenderId(responderId);
        notify.setTitle(title);
        notify.setContent(content);
        notify.setNotifyType(TYPE_SYSTEM);
        notify.setIsRead(UNREAD);
        notify.setRefId(skillId);
        notify.setRequestKey(null);
        normalize(notify);
        return notify;
    }

    /** B18 捐赠申请提交：通知接收社团。 */
    public static Notify donationApplied(Long clubId, Long donorId, Long donationId,
                                         String itemTitle, int declaredQty) {
        String content = "收到同学提交的闲置捐赠申请：物品「" + safeItemTitle(itemTitle)
                + "」，申报数量 " + declaredQty + "，请尽快审核并核验实物。";
        return typed(clubId, donorId, TYPE_AUDIT, donationId, "收到新的捐赠申请", content, null);
    }

    /** B20 捐赠审核结果：通知捐赠人。 */
    public static Notify donationAudited(Long donorId, Long clubId, Long donationId,
                                         boolean pass, String itemTitle, Integer receivedQty,
                                         String certificateNo, String remark) {
        String title = pass ? "捐赠申请已审核通过" : "捐赠申请未通过";
        String content;
        if (pass) {
            content = "你捐赠的「" + safeItemTitle(itemTitle) + "」已通过社团核验，实收数量 "
                    + (receivedQty == null ? 1 : receivedQty) + "，电子凭证号 "
                    + (certificateNo == null ? "" : certificateNo) + "。";
        } else {
            content = "你捐赠的「" + safeItemTitle(itemTitle) + "」未通过审核，原因："
                    + (remark == null || remark.isBlank() ? "未说明" : remark) + "。物品占用已释放。";
        }
        Notify notify = typed(donorId, clubId, TYPE_AUDIT, donationId, title, content, null);
        notify.setDecision(pass ? "accept" : "decline");
        return notify;
    }

    private static Notify order(Long toUserId, Long senderId, Long orderId, String title, String content,
                               String requestKey) {
        return typed(toUserId, senderId, TYPE_ORDER, orderId, title, content, requestKey);
    }

    private static Notify typed(Long toUserId, Long senderId, String notifyType, Long refId,
                               String title, String content, String requestKey) {
        Notify notify = new Notify();
        notify.setUserId(toUserId);
        notify.setSenderId(senderId);
        notify.setTitle(title);
        notify.setContent(content);
        notify.setNotifyType(notifyType);
        notify.setIsRead(UNREAD);
        notify.setRefId(refId);
        notify.setRequestKey(requestKey);
        normalize(notify);
        return notify;
    }

    private static String safeItemTitle(String itemTitle) {
        return itemTitle == null || itemTitle.isBlank() ? DEFAULT_ITEM_TITLE : itemTitle;
    }
}
