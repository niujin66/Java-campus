package com.csu.loop.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;

/**
 * 面交核销令牌（B29/B30/B31）生成、比较与二维码载荷工具。
 *
 * <p>冻结决策（见 {@code docs/04-实现/04-10_预约面交与扫码核销模块_B29-B31_接口与实现契约_本阶段.md}）：
 * {@code exchange_order.verify_code} 存放<b>当前版本的 32 位十六进制随机令牌</b>本身，而不是其摘要——
 * 因为 B31 必须对双方「反复、幂等地」返回同一版本的核销码（页面刷新、对方取码都要拿到同一个），
 * 若只存摘要则无法在改约前后稳定还原出可展示的码。安全性由以下四点共同兜底：
 * ① 唯一键 {@code uk_order_verify}；② {@code verify_expires_at} 24 小时有效期；
 * ③ B31 仅本单双方可读（第三人 1003）；④ 令牌永不进入 {@code OrderDetailVO}、审计日志与操作日志。</p>
 */
public final class VerifyCodeUtil {

    /** 核销令牌长度：{@link IdUtil#verifyToken()} 生成的 UUID 去横线形态，32 位十六进制。 */
    public static final int CODE_LENGTH = 32;

    /** 二维码载荷前缀：便于通用扫码器识别，也是前端提取令牌的锚点。 */
    private static final String PAYLOAD_SCHEME = "campus-loop://order/verify";

    private VerifyCodeUtil() {
    }

    /** 生成一个新的当前版本核销令牌（32 位十六进制）。 */
    public static String generate() {
        return IdUtil.verifyToken();
    }

    /**
     * 核销令牌比较：非空且逐字节常量时间相等才算匹配。
     *
     * <p>用 {@link MessageDigest#isEqual} 而不是 {@code equals}，避免按字节短路比较泄露前缀信息。</p>
     */
    public static boolean matches(String storedCode, String submittedCode) {
        String stored = trimToNull(storedCode);
        String submitted = trimToNull(submittedCode);
        if (stored == null || submitted == null) {
            return false;
        }
        return MessageDigest.isEqual(
                stored.getBytes(StandardCharsets.UTF_8),
                submitted.getBytes(StandardCharsets.UTF_8));
    }

    /** 令牌是否已过有效期；未登记有效期（null）视为不因过期而失效，由订单状态兜底。 */
    public static boolean isExpired(LocalDateTime expiresAt, LocalDateTime now) {
        return expiresAt != null && now != null && expiresAt.isBefore(now);
    }

    /**
     * 从用户输入中提取核销令牌：兼容「整段二维码载荷粘贴」与「只贴令牌」两种现场操作。
     *
     * <p>顺序：先 trim；若含 {@code code=} 则取其后到 {@code &} 或空白为止的子串；否则原样返回。</p>
     */
    public static String extractCode(String raw) {
        String text = trimToNull(raw);
        if (text == null) {
            return null;
        }
        int marker = text.indexOf("code=");
        if (marker >= 0) {
            String rest = text.substring(marker + "code=".length());
            int end = rest.length();
            for (int i = 0; i < rest.length(); i++) {
                char ch = rest.charAt(i);
                if (ch == '&' || Character.isWhitespace(ch)) {
                    end = i;
                    break;
                }
            }
            String extracted = trimToNull(rest.substring(0, end));
            if (extracted != null) {
                return extracted;
            }
        }
        return text;
    }

    /**
     * 二维码承载的字符串：{@code campus-loop://order/verify?orderId=..&version=..&code=..}。
     *
     * <p>核销入口以 {@code verifyCode} 为准，二维码只是便于现场出示的载体。</p>
     */
    public static String qrPayload(Long orderId, Integer appointVersion, String verifyCode) {
        return PAYLOAD_SCHEME
                + "?orderId=" + (orderId == null ? "" : orderId)
                + "&version=" + (appointVersion == null ? 0 : appointVersion)
                + "&code=" + (verifyCode == null ? "" : verifyCode);
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
