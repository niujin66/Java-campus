package com.csu.loop;

import com.csu.loop.entity.Donation;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.DonationMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 闲置快捐通道（B18～B21、X11、X12、X17）HTTP 层集成测试
 */
@SpringBootTest(properties = "spring.mail.username=campus-loop@example.test")
@AutoConfigureMockMvc
class DonationApiTest {

    private static final long STUDENT = 7L;
    private static final long CLUB_A = 20L;
    private static final long CLUB_B = 21L;
    private static final long ITEM_ID = 301L;
    private static final long DONATION_ID = 901L;
    private static final String CSRF = "donation-csrf";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserMapper users;

    @MockitoBean
    private DonationMapper donations;

    @MockitoBean
    private ItemMapper items;

    @MockitoBean
    private NotifyMapper notifies;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mail;

    @MockitoBean(name = "transactionManager")
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void clearPage() {
        PageHelper.clearPage();
    }

    @Test
    void applyDonationLocksItemAndRejectsAlreadyLockedWith2008() throws Exception {
        givenUser(STUDENT, Const.ROLE_STUDENT, "张小明", 1);
        givenUser(CLUB_A, Const.ROLE_CLUB, "青志协书籍漂流社", 1);
        Item item = itemRow(ITEM_ID, STUDENT, "高数教材一套五册", 1, null);
        lenient().when(items.selectById(ITEM_ID)).thenReturn(item);
        lenient().when(items.lockItemByDonation(ITEM_ID, STUDENT, DONATION_ID)).thenReturn(1);
        lenient().when(donations.insert(any(Donation.class))).thenAnswer(inv -> {
            Donation d = inv.getArgument(0);
            d.setId(DONATION_ID);
            return 1;
        });

        mvc.perform(post("/api/donation/apply")
                        .session(session(STUDENT, Const.ROLE_STUDENT, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemId\":301,\"clubId\":20,\"declaredQty\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.donationId").value(901))
                .andExpect(jsonPath("$.data.declaredQty").value(5))
                .andExpect(jsonPath("$.data.auditStatus").value(0));

        verify(items).lockItemByDonation(ITEM_ID, STUDENT, DONATION_ID);

        item.setLockKind("order");
        mvc.perform(post("/api/donation/apply")
                        .session(session(STUDENT, Const.ROLE_STUDENT, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemId\":301,\"clubId\":20,\"declaredQty\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2008));
    }

    @Test
    void auditPassGeneratesCertAndRejectUnlocksItemAndCrossClubForbidden1003() throws Exception {
        givenUser(CLUB_A, Const.ROLE_CLUB, "青志协", 1);
        givenUser(CLUB_B, Const.ROLE_CLUB, "外社团", 1);
        Donation pending = donationRow(DONATION_ID, ITEM_ID, STUDENT, CLUB_A, 0, 5, null, 0);
        lenient().when(donations.selectById(DONATION_ID)).thenReturn(pending);
        lenient().when(items.selectById(ITEM_ID)).thenReturn(itemRow(ITEM_ID, STUDENT, "高数教材", 2, "donation"));

        // 外社团越权审核返回 1003
        mvc.perform(post("/api/donation/audit")
                        .session(session(CLUB_B, Const.ROLE_CLUB, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":901,\"pass\":true,\"receivedQty\":4}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        // 实收 6 > 申报 5 报错 2008
        mvc.perform(post("/api/donation/audit")
                        .session(session(CLUB_A, Const.ROLE_CLUB, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":901,\"pass\":true,\"receivedQty\":6}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(2008));

        // 正常核验：申报 5 实收 4
        lenient().when(donations.updateAuditConditionally(eq(DONATION_ID), eq(CLUB_A), eq(0), eq(1),
                anyString(), any(), any(), eq(4), anyString(), anyString())).thenReturn(1);
        mvc.perform(post("/api/donation/audit")
                        .session(session(CLUB_A, Const.ROLE_CLUB, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":901,\"pass\":true,\"receivedQty\":4}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.auditStatus").value(1))
                .andExpect(jsonPath("$.data.receivedQty").value(4))
                .andExpect(jsonPath("$.data.certificateNo").isNotEmpty());
        verify(items).finishItemByDonation(DONATION_ID);

        // 驳回必须释放原物品锁定
        Donation pending2 = donationRow(902L, 302L, STUDENT, CLUB_A, 0, 2, null, 0);
        lenient().when(donations.selectById(902L)).thenReturn(pending2);
        lenient().when(donations.updateAuditConditionally(eq(902L), eq(CLUB_A), eq(0), eq(2),
                anyString(), any(), eq("书籍缺页严重"), eq(null), eq(null), eq(null))).thenReturn(1);
        mvc.perform(post("/api/donation/audit")
                        .session(session(CLUB_A, Const.ROLE_CLUB, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":902,\"pass\":false,\"remark\":\"书籍缺页严重\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auditStatus").value(2));
        verify(items).unlockItemByDonation(302L, 902L);
    }

    @Test
    void distributeCasIdempotencyAndCrossClubGuardWorkEndToEnd() throws Exception {
        givenUser(CLUB_A, Const.ROLE_CLUB, "青志协", 1);
        givenUser(CLUB_B, Const.ROLE_CLUB, "外社团", 1);
        Donation approved = donationRow(DONATION_ID, ITEM_ID, STUDENT, CLUB_A, 1, 5, 4, 0);
        lenient().when(donations.selectById(DONATION_ID)).thenReturn(approved);
        lenient().when(donations.updateDistributionConditionally(eq(DONATION_ID), eq(CLUB_A), eq(0), eq(2),
                any(), anyString())).thenReturn(1);

        // 外社团登记发放返回 1003
        mvc.perform(post("/api/donation/distribute")
                        .session(session(CLUB_B, Const.ROLE_CLUB, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":901,\"distributedTotal\":2,\"expectedTotal\":0,\"destination\":\"阅读角\",\"requestKey\":\"dist-1\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1003));

        // 正常登记向阅读角发放 2 册 -> 累计 2 余 2
        mvc.perform(post("/api/donation/distribute")
                        .session(session(CLUB_A, Const.ROLE_CLUB, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":901,\"distributedTotal\":2,\"expectedTotal\":0,\"destination\":\"阅读角\",\"requestKey\":\"dist-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.receivedQty").value(4))
                .andExpect(jsonPath("$.data.distributedQty").value(2))
                .andExpect(jsonPath("$.data.remainingQty").value(2));

        // 同一 requestKey 幂等重放 & 旧 expectedTotal=0 冲突 2017
        approved.setDistributedQty(2);
        approved.setDistributionLog("[{\"requestKey\":\"dist-1\",\"distributedTotal\":2,\"expectedTotal\":0,\"destination\":\"阅读角\"}]");
        mvc.perform(post("/api/donation/distribute")
                        .session(session(CLUB_A, Const.ROLE_CLUB, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":901,\"distributedTotal\":2,\"expectedTotal\":0,\"destination\":\"阅读角\",\"requestKey\":\"dist-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.distributedQty").value(2));

        mvc.perform(post("/api/donation/distribute")
                        .session(session(CLUB_A, Const.ROLE_CLUB, 1))
                        .header(Const.CSRF_HEADER, CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"donationId\":901,\"distributedTotal\":3,\"expectedTotal\":0,\"destination\":\"宿舍角\",\"requestKey\":\"dist-2\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(2017));

        verify(donations, never()).updateDistributionConditionally(eq(DONATION_ID), eq(CLUB_A), eq(0), eq(3), any(), any());
    }

    @Test
    void certificatePdfPublicVerifyAndXlsxLedgerWorkAndHidePrivacy() throws Exception {
        givenUser(STUDENT, Const.ROLE_STUDENT, "张小明", 1);
        givenUser(CLUB_A, Const.ROLE_CLUB, "青志协书籍漂流社", 1);
        Donation approved = donationRow(DONATION_ID, ITEM_ID, STUDENT, CLUB_A, 1, 5, 4, 2);
        approved.setCertificateNo("CSU202612000001");
        approved.setVerifyToken("verify-tok-123");
        lenient().when(donations.selectById(DONATION_ID)).thenReturn(approved);
        lenient().when(donations.selectByVerifyToken("verify-tok-123")).thenReturn(approved);
        lenient().when(items.selectById(ITEM_ID)).thenReturn(itemRow(ITEM_ID, STUDENT, "高数教材一套五册", 3, null));

        byte[] pdf = mvc.perform(get("/api/donation/certificate/901").session(session(STUDENT, Const.ROLE_STUDENT, 1)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_PDF_VALUE))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdf, 0, 4)).isEqualTo("%PDF");

        // X12 免登录公开验真：绝不返回学号或姓名
        mvc.perform(get("/api/donation/verify").param("token", "verify-tok-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.certificateNo").value("CSU202612000001"))
                .andExpect(jsonPath("$.data.clubName").value("青志协书籍漂流社"))
                .andExpect(jsonPath("$.data.receivedQty").value(4))
                .andExpect(jsonPath("$.data.studentNo").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.donorId").doesNotHaveJsonPath());

        // X17 社团台账导出 XLSX
        lenient().when(donations.selectLedgerRows(eq(CLUB_A), any(), any())).thenReturn(List.of(approved));
        byte[] xlsx = mvc.perform(get("/api/donation/ledger").session(session(CLUB_A, Const.ROLE_CLUB, 1)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(xlsx.length).isGreaterThan(100);
        assertThat(xlsx[0]).isEqualTo((byte) 'P');
        assertThat(xlsx[1]).isEqualTo((byte) 'K');

        // B19 社团作用域过滤
        lenient().when(donations.selectListByScope(CLUB_A, null, null))
                .thenAnswer(inv -> pagedRows(List.of(approved)));
        mvc.perform(get("/api/donation/list").session(session(CLUB_A, Const.ROLE_CLUB, 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.list[0].certificateNo").value("CSU202612000001"));
    }

    private void givenUser(long id, String role, String realName, int authStatus) {
        User u = new User();
        u.setId(id);
        u.setUsername(role + id);
        u.setRealName(realName);
        u.setRole(role);
        u.setCampus("新校区");
        u.setStudentNo("8209230101");
        u.setCreditScore(100);
        u.setStatus(1);
        u.setAuthStatus(authStatus);
        u.setAuthPending(0);
        lenient().when(users.selectAuthStateById(id)).thenReturn(u);
        lenient().when(users.selectById(id)).thenReturn(u);
    }

    private static Item itemRow(long id, long ownerId, String title, int status, String lockKind) {
        Item item = new Item();
        item.setId(id);
        item.setOwnerId(ownerId);
        item.setTitle(title);
        item.setStatus(status);
        item.setIsDeleted(0);
        item.setLockKind(lockKind);
        return item;
    }

    private static Donation donationRow(long id, long itemId, long donorId, long clubId, int status,
                                        int declaredQty, Integer receivedQty, int distributedQty) {
        Donation d = new Donation();
        d.setId(id);
        d.setItemId(itemId);
        d.setDonorId(donorId);
        d.setClubId(clubId);
        d.setAuditStatus(status);
        d.setDeclaredQty(declaredQty);
        d.setReceivedQty(receivedQty);
        d.setDistributedQty(distributedQty);
        d.setAuditTime(LocalDateTime.now());
        d.setCreateTime(LocalDateTime.now());
        return d;
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> pagedRows(List<T> rows) {
        Page<T> page = PageHelper.getLocalPage();
        if (page == null) {
            return rows;
        }
        page.addAll(rows);
        page.setTotal(rows.size());
        return page;
    }

    private static MockHttpSession session(long userId, String role, int authStatus) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(userId, role + userId, role + userId,
                role, "新校区", authStatus, 1));
        session.setAttribute(Const.SESSION_CSRF, CSRF);
        return session;
    }
}
