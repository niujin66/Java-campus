package com.csu.loop;

import com.csu.loop.controller.DonationController;
import com.csu.loop.controller.SkillController;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.exception.GlobalExceptionHandler;
import com.csu.loop.service.DonationService;
import com.csu.loop.service.SkillService;
import com.csu.loop.util.Const;
import com.csu.loop.util.Result;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.SkillVO;
import com.csu.loop.vo.VerifyPublicVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 技能交换与闲置快捐控制器路由、参数校验与统一错误响应测试（独立 MockMvc，不依赖数据库）。
 */
class SkillDonationControllerTest {

    private SkillService skillService;
    private DonationService donationService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        skillService = mock(SkillService.class);
        donationService = mock(DonationService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new SkillController(skillService), new DonationController(donationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private SessionUser student() {
        return new SessionUser(5L, "student01", "瑞同学", "student", "新校区", 1, 1);
    }

    private SessionUser club() {
        return new SessionUser(2L, "club01", "中南大学爱心社", "club", "本部", 1, 1);
    }

    @Test
    void publishValidatesRequiredBodyFields() throws Exception {
        mockMvc.perform(post("/api/skill/publish")
                        .sessionAttr(Const.SESSION_USER, student())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skillName\":\"\",\"skillType\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void publishReturnsSkillIdAndStatus() throws Exception {
        when(skillService.publish(any(), any())).thenReturn(Result.ok(new SkillVO(88L, 1)));
        mockMvc.perform(post("/api/skill/publish")
                        .sessionAttr(Const.SESSION_USER, student())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skillName\":\"Java 辅导\",\"skillType\":1,\"level\":\"熟练\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.msg").value("ok"))
                .andExpect(jsonPath("$.data.skillId").value(88))
                .andExpect(jsonPath("$.data.status").value(1));
    }

    @Test
    void skillListRejectsNonNumericPage() throws Exception {
        mockMvc.perform(get("/api/skill/list").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void skillDetailRequiresLogin() throws Exception {
        mockMvc.perform(get("/api/skill/detail").param("skillId", "10"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    void skillDetailRejectsInvalidSkillId() throws Exception {
        mockMvc.perform(get("/api/skill/detail").param("skillId", "0")
                        .sessionAttr(Const.SESSION_USER, student()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void inviteRequiresVerifiedStudentAndValidBody() throws Exception {
        mockMvc.perform(post("/api/skill/invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skillId\":10,\"requestKey\":\"k1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));

        mockMvc.perform(post("/api/skill/invite")
                        .sessionAttr(Const.SESSION_USER, student())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skillId\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void donationVerifyIsPublicAndReturnsSanitizedProjection() throws Exception {
        VerifyPublicVO vo = new VerifyPublicVO("CSU202601123456", "中南大学爱心社", "旧书", 4,
                "2026-01-02 10:00:00", Boolean.TRUE);
        when(donationService.verify("tok")).thenReturn(Result.ok(vo));

        mockMvc.perform(get("/api/donation/verify").param("token", "tok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.certificateNo").value("CSU202601123456"))
                .andExpect(jsonPath("$.data.clubName").value("中南大学爱心社"))
                .andExpect(jsonPath("$.data.itemTitle").value("旧书"))
                .andExpect(jsonPath("$.data.receivedQty").value(4))
                .andExpect(jsonPath("$.data.auditTime").value("2026-01-02 10:00:00"))
                .andExpect(jsonPath("$.data.valid").value(true))
                .andExpect(jsonPath("$.data.donorId").doesNotExist())
                .andExpect(jsonPath("$.data.studentNo").doesNotExist())
                .andExpect(jsonPath("$.data.contact").doesNotExist());
    }

    @Test
    void donationVerifyInvalidTokenReturnsConflict2005() throws Exception {
        when(donationService.verify("bad"))
                .thenThrow(new BizException(ErrorCode.STATUS_NOT_ALLOWED, "凭证无效或尚未通过审核"));
        mockMvc.perform(get("/api/donation/verify").param("token", "bad"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2005));
    }

    @Test
    void donationCertificateRequiresLogin() throws Exception {
        mockMvc.perform(get("/api/donation/certificate/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    void donationLedgerRejectsBadDateFormat() throws Exception {
        mockMvc.perform(get("/api/donation/ledger")
                        .param("startDate", "2026-13-01")
                        .param("endDate", "2026-01-02")
                        .sessionAttr(Const.SESSION_USER, club()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void donationDistributeValidatesRequiredBody() throws Exception {
        mockMvc.perform(post("/api/donation/distribute")
                        .sessionAttr(Const.SESSION_USER, club())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
    }
}
