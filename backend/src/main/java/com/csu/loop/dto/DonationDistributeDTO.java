package com.csu.loop.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * X11 捐赠发放登记入参。
 */
public class DonationDistributeDTO {

    @NotNull(message = "捐赠申请ID不能为空")
    private Long donationId;

    @NotNull(message = "本次发放数量不能为空")
    @Min(value = 1, message = "本次发放数量必须大于0")
    private Integer distributedTotal;

    @NotNull(message = "期望累计发放数不能为空")
    @Min(value = 0, message = "期望累计发放数不能小于0")
    private Integer expectedTotal;

    @NotBlank(message = "发放去向不能为空")
    @Size(max = 200, message = "发放去向长度不能超过200字")
    private String destination;

    @NotBlank(message = "请求幂等键不能为空")
    @Size(max = 36, message = "请求幂等键长度不能超过36位")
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
