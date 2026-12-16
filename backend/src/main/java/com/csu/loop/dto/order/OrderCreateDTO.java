package com.csu.loop.dto.order;

import com.csu.loop.util.DateUtil;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * B08 直接发起流转单入参 DTO（双模式：tradeMode × settlement）
 */
public class OrderCreateDTO {

    @NotNull(message = "目标物品编号不能为空")
    private Long itemId;

    @NotBlank(message = "流转方式不能为空")
    @Pattern(regexp = "^(exchange|consign)$", message = "流转方式仅支持 exchange 或 consign")
    private String tradeMode;

    /** goods(默认，以物换物) / cash(折现) / skill(技能换物) */
    @Pattern(regexp = "^(goods|cash|skill)$", message = "结算方式仅支持 goods、cash 或 skill")
    private String settlement;

    /** settlement=goods && tradeMode=exchange 时必填，须为本人名下在售物品 */
    private Long offerItemId;

    /** settlement=cash 时可选的成交金额，落库前 setScale(2, HALF_UP) */
    @DecimalMin(value = "0", message = "成交金额不能为负数")
    private BigDecimal dealPrice;

    /** settlement=skill 时必填的服务内容与交付约定 */
    @Size(max = 500, message = "服务内容与交付约定不能超过 500 字")
    private String serviceTerms;

    /** settlement=skill 时可选的约定交付期限（契约格式 yyyy-MM-dd HH:mm:ss，Asia/Shanghai） */
    @JsonDeserialize(using = ServiceDueDeserializer.class)
    private LocalDateTime serviceDue;

    /** settlement=skill 时可选的交付渠道或方式 */
    @Size(max = 100, message = "交付方式不能超过 100 字")
    private String serviceDelivery;

    @Size(max = 200, message = "留言不能超过 200 字")
    private String message;

    @NotBlank(message = "requestKey 不能为空")
    @Size(max = 36, message = "requestKey 长度不能超过 36")
    private String requestKey;

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public String getTradeMode() {
        return tradeMode;
    }

    public void setTradeMode(String tradeMode) {
        this.tradeMode = tradeMode;
    }

    public String getSettlement() {
        return settlement;
    }

    public void setSettlement(String settlement) {
        this.settlement = settlement;
    }

    public Long getOfferItemId() {
        return offerItemId;
    }

    public void setOfferItemId(Long offerItemId) {
        this.offerItemId = offerItemId;
    }

    public BigDecimal getDealPrice() {
        return dealPrice;
    }

    public void setDealPrice(BigDecimal dealPrice) {
        this.dealPrice = dealPrice;
    }

    public String getServiceTerms() {
        return serviceTerms;
    }

    public void setServiceTerms(String serviceTerms) {
        this.serviceTerms = serviceTerms;
    }

    public LocalDateTime getServiceDue() {
        return serviceDue;
    }

    public void setServiceDue(LocalDateTime serviceDue) {
        this.serviceDue = serviceDue;
    }

    public String getServiceDelivery() {
        return serviceDelivery;
    }

    public void setServiceDelivery(String serviceDelivery) {
        this.serviceDelivery = serviceDelivery;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }

    /**
     * 交付期限容错解析：契约线格式 yyyy-MM-dd HH:mm:ss，同时兼容 ISO-8601、
     * 分钟精度、epoch 毫秒与 Jackson 默认数组形态，避免前端按契约格式提交被判 400。
     */
    public static class ServiceDueDeserializer extends JsonDeserializer<LocalDateTime> {

        private static final DateTimeFormatter MINUTE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

        @Override
        public LocalDateTime deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.hasToken(JsonToken.VALUE_NULL)) {
                return null;
            }
            if (parser.hasToken(JsonToken.VALUE_STRING)) {
                String text = parser.getText() == null ? "" : parser.getText().trim();
                if (text.isEmpty()) {
                    return null;
                }
                LocalDateTime parsed = tryParse(text);
                if (parsed != null) {
                    return parsed;
                }
                throw context.weirdStringException(text, LocalDateTime.class,
                        "交付期限格式应为 yyyy-MM-dd HH:mm:ss（Asia/Shanghai）");
            }
            if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                return LocalDateTime.ofInstant(Instant.ofEpochMilli(parser.getLongValue()), DateUtil.ZONE_SHANGHAI);
            }
            if (parser.hasToken(JsonToken.START_ARRAY)) {
                List<Integer> parts = new ArrayList<>();
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    parts.add(parser.getIntValue());
                }
                if (parts.size() < 3) {
                    return context.reportInputMismatch(LocalDateTime.class, "交付期限数组形态不合法");
                }
                return LocalDateTime.of(
                        parts.get(0), parts.get(1), parts.get(2),
                        parts.size() > 3 ? parts.get(3) : 0,
                        parts.size() > 4 ? parts.get(4) : 0,
                        parts.size() > 5 ? parts.get(5) : 0,
                        parts.size() > 6 ? parts.get(6) : 0);
            }
            return context.reportInputMismatch(LocalDateTime.class,
                    "交付期限格式应为 yyyy-MM-dd HH:mm:ss（Asia/Shanghai）");
        }

        private static LocalDateTime tryParse(String text) {
            for (DateTimeFormatter formatter : new DateTimeFormatter[]{
                    DateUtil.DATETIME_FMT, DateTimeFormatter.ISO_LOCAL_DATE_TIME, MINUTE_FMT}) {
                try {
                    return LocalDateTime.parse(text, formatter);
                } catch (DateTimeParseException ignored) {
                    // 尝试下一种格式
                }
            }
            return null;
        }
    }
}
