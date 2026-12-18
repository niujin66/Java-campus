package com.csu.loop.dto.donation;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * X11 社团登记累计发放数量请求参数
 */
public class DonationDistributeDTO {

    @NotNull(message = "捐赠单编号不能为空")
    private Long donationId;

    @NotNull(message = "累计发放总数不能为空")
    @Min(value = 1, message = "累计发放数量须大于 0")
    private Integer distributedTotal;

    @NotNull(message = "乐观锁 expectedTotal 不能为空")
    @Min(value = 0, message = "expectedTotal 不能为负数")
    private Integer expectedTotal;

    @NotBlank(message = "发放去向不能为空")
    @Size(max = 100, message = "发放去向不能超过 100 字")
    private String destination;

    @NotBlank(message = "requestKey 不能为空")
    @Size(max = 36, message = "requestKey 长度不能超过 36")
    private String requestKey;

    public Long getDonationId() {
        return donationId;
    }

    public void setDonationId(Long donationId) {
        this.donationId = donationId;
    }

    public Integer getDistributedTotal() {
        return distributedTotal;
    }

    public void setDistributedTotal(Integer distributedTotal) {
        this.distributedTotal = distributedTotal;
    }

    public Integer getExpectedTotal() {
        return expectedTotal;
    }

    public void setExpectedTotal(Integer expectedTotal) {
        this.expectedTotal = expectedTotal;
    }

    public String getDestination() {
        return destination;
    }

    public void setDestination(String destination) {
        this.destination = destination;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public void setRequestKey(String requestKey) {
        this.requestKey = requestKey;
    }
}
