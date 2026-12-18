package com.csu.loop.vo;

import java.util.List;

/**
 * X06 {@code GET /api/user/credit} 出参：本人信用总分、等级刻度与近几笔流水摘要。
 *
 * <p>完整流水与单笔申诉仍在 14 信用档案页（B22 / B25）办理；本 VO 仅供 19 个人中心
 * 展示信用概览并跳转 14 页。
 */
public record UserCreditVO(
        Integer creditScore,
        String creditLevel,
        List<Level> levelScale,
        List<CreditEntryVO> recentEntries
) {

    /** 四档等级刻度：受限 &lt;60 / 一般 60 / 良好 70 / 优秀 90+。 */
    public record Level(String code, String label, Integer minScore, Integer maxScore) {
    }
}
