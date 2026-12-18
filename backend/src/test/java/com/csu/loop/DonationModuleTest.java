package com.csu.loop;

import com.csu.loop.dto.DonationApplyDTO;
import com.csu.loop.dto.DonationAuditDTO;
import com.csu.loop.dto.DonationDistributeDTO;
import com.csu.loop.dto.DonationQuery;
import com.csu.loop.entity.Donation;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.DonationMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.CertificateService;
import com.csu.loop.service.impl.DonationServiceImpl;
import com.csu.loop.vo.DistributeVO;
import com.csu.loop.vo.DonationApplyVO;
import com.csu.loop.vo.DonationAuditVO;
import com.csu.loop.vo.DonationSummaryVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.VerifyPublicVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 闲置快捐模块（B18–B21、X11、X12、X17）服务层单元测试。
 */
class DonationModuleTest {

    private DonationMapper donationMapper;
    private ItemMapper itemMapper;
    private UserMapper userMapper;
    private CertificateService certificateService;
    private DonationServiceImpl service;

    @BeforeEach
    void setUp() {
        donationMapper = mock(DonationMapper.class);
        itemMapper = mock(ItemMapper.class);
        userMapper = mock(UserMapper.class);
        certificateService = mock(CertificateService.class);
        service = new DonationServiceImpl(donationMapper, itemMapper, userMapper, certificateService, new ObjectMapper());
    }

    private SessionUser student(long id) {
        return new SessionUser(id, "student0" + id, "瑞同学", "student", "新校区", 1, 1);
    }

    private SessionUser club(long id) {
        return new SessionUser(id, "club0" + id, "中南大学爱心社", "club", "本部", 1, 1);
    }

    private SessionUser admin() {
        return new SessionUser(1L, "admin", "系统管理员", "admin", "本部", 1, 1);
    }

    private Item item(long id, long ownerId, int status) {
        Item item = new Item();
        item.setId(id);
        item.setOwnerId(ownerId);
        item.setTitle("旧书");
        item.setCampus("新校区");
        item.setStatus(status);
        item.setIsDeleted(0);
        return item;
    }

    private Donation donation(long id, long itemId, long donorId, long clubId, int auditStatus) {
        Donation d = new Donation();
        d.setId(id);
        d.setItemId(itemId);
        d.setDonorId(donorId);
        d.setClubId(clubId);
        d.setAuditStatus(auditStatus);
        d.setDeclaredQty(5);
        d.setDistributedQty(0);
        return d;
    }

    private User clubUser(long id) {
        User u = new User();
        u.setId(id);
        u.setUsername("club0" + id);
        u.setRealName("中南大学爱心社");
        u.setRole("club");
        u.setStatus(1);
        return u;
    }

    private DonationDistributeDTO distributeDto(long donationId, int qty, int expectedTotal, String destination,
                                               String requestKey) {
        DonationDistributeDTO dto = new DonationDistributeDTO();
        dto.setDonationId(donationId);
        dto.setDistributedTotal(qty);
        dto.setExpectedTotal(expectedTotal);
        dto.setDestination(destination);
        dto.setRequestKey(requestKey);
        return dto;
    }

    @Test
    void applyCreatesPendingDonationAndLocksItem() {
        when(itemMapper.selectById(20L)).thenReturn(item(20L, 5L, 1));
        when(userMapper.selectById(2L)).thenReturn(clubUser(2L));
        doAnswer(inv -> {
            Donation d = inv.getArgument(0);
            d.setId(100L);
            return 1;
        }).when(donationMapper).insert(any(Donation.class));
        when(itemMapper.lockForDonation(eq(20L), eq(100L), eq(5L), any(LocalDateTime.class))).thenReturn(1);

        DonationApplyDTO dto = new DonationApplyDTO();
        dto.setItemId(20L);
        dto.setClubId(2L);
        dto.setDeclaredQty(5);
        DonationApplyVO vo = service.apply(dto, student(5L)).getData();

        assertEquals(100L, vo.getDonationId());
        assertEquals(0, vo.getAuditStatus());
        ArgumentCaptor<Donation> captor = ArgumentCaptor.forClass(Donation.class);
        verify(donationMapper).insert(captor.capture());
        Donation saved = captor.getValue();
        assertEquals(5L, saved.getDonorId());
        assertEquals(2L, saved.getClubId());
        assertEquals(0, saved.getAuditStatus());
        assertEquals(5, saved.getDeclaredQty());
        assertEquals(0, saved.getDistributedQty());
        verify(itemMapper).lockForDonation(eq(20L), eq(100L), eq(5L), any(LocalDateTime.class));
    }

    @Test
    void applyRejectsItemNotOwnedByApplicant() {
        when(itemMapper.selectById(20L)).thenReturn(item(20L, 6L, 1));
        DonationApplyDTO dto = new DonationApplyDTO();
        dto.setItemId(20L);
        dto.setClubId(2L);
        dto.setDeclaredQty(5);
        BizException ex = assertThrows(BizException.class, () -> service.apply(dto, student(5L)));
        assertEquals(ErrorCode.DONATION_NOT_ALLOWED, ex.getErrorCode());
        verify(donationMapper, never()).insert(any(Donation.class));
    }

    @Test
    void applyRejectsItemNotOnSale() {
        when(itemMapper.selectById(20L)).thenReturn(item(20L, 5L, 2));
        DonationApplyDTO dto = new DonationApplyDTO();
        dto.setItemId(20L);
        dto.setClubId(2L);
        dto.setDeclaredQty(5);
        BizException ex = assertThrows(BizException.class, () -> service.apply(dto, student(5L)));
        assertEquals(ErrorCode.DONATION_NOT_ALLOWED, ex.getErrorCode());
    }

    @Test
    void applyFailsWhenItemLockedConcurrently() {
        when(itemMapper.selectById(20L)).thenReturn(item(20L, 5L, 1));
        when(userMapper.selectById(2L)).thenReturn(clubUser(2L));
        doAnswer(inv -> {
            Donation d = inv.getArgument(0);
            d.setId(100L);
            return 1;
        }).when(donationMapper).insert(any(Donation.class));
        when(itemMapper.lockForDonation(eq(20L), eq(100L), eq(5L), any(LocalDateTime.class))).thenReturn(0);

        DonationApplyDTO dto = new DonationApplyDTO();
        dto.setItemId(20L);
        dto.setClubId(2L);
        dto.setDeclaredQty(5);
        BizException ex = assertThrows(BizException.class, () -> service.apply(dto, student(5L)));
        assertEquals(ErrorCode.DONATION_NOT_ALLOWED, ex.getErrorCode());
    }

    @Test
    void applyRejectsInvalidClubAndQuantity() {
        DonationApplyDTO zero = new DonationApplyDTO();
        zero.setItemId(20L);
        zero.setClubId(2L);
        zero.setDeclaredQty(0);
        assertEquals(ErrorCode.PARAM_ERROR,
                assertThrows(BizException.class, () -> service.apply(zero, student(5L))).getErrorCode());

        when(itemMapper.selectById(20L)).thenReturn(item(20L, 5L, 1));
        User notClub = new User();
        notClub.setId(2L);
        notClub.setRole("student");
        notClub.setStatus(1);
        when(userMapper.selectById(2L)).thenReturn(notClub);
        DonationApplyDTO dto = new DonationApplyDTO();
        dto.setItemId(20L);
        dto.setClubId(2L);
        dto.setDeclaredQty(5);
        assertEquals(ErrorCode.PARAM_ERROR,
                assertThrows(BizException.class, () -> service.apply(dto, student(5L))).getErrorCode());
    }

    @Test
    void listScopesClubToOwnClubId() {
        Donation d = donation(10L, 20L, 5L, 2L, 0);
        d.setAuditTime(LocalDateTime.of(2026, 1, 2, 10, 0, 0));
        when(donationMapper.countList(2L, null)).thenReturn(1L);
        when(donationMapper.selectList(2L, null, 0, 12)).thenReturn(List.of(d));

        PageResult<DonationSummaryVO> page = service.list(new DonationQuery(), club(2L)).getData();

        assertEquals(1L, page.getTotal());
        DonationSummaryVO vo = page.getList().get(0);
        assertEquals(10L, vo.getDonationId());
        assertEquals(20L, vo.getItemId());
        assertEquals(5L, vo.getDonorId());
        assertEquals(2L, vo.getClubId());
        assertEquals(0, vo.getAuditStatus());
        assertEquals(5, vo.getDeclaredQty());
        assertEquals("2026-01-02 10:00:00", vo.getAuditTime());
        verify(donationMapper).countList(2L, null);
        verify(donationMapper).selectList(2L, null, 0, 12);
    }

    @Test
    void listAdminSeesAllClubs() {
        when(donationMapper.countList(isNull(), eq(1))).thenReturn(0L);
        DonationQuery query = new DonationQuery();
        query.setAuditStatus(1);
        PageResult<DonationSummaryVO> page = service.list(query, admin()).getData();
        assertEquals(0L, page.getTotal());
        verify(donationMapper).countList(null, 1);
    }

    @Test
    void listRejectsStudentRole() {
        BizException ex = assertThrows(BizException.class, () -> service.list(new DonationQuery(), student(5L)));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void auditApprovesReceivedQtyAndGeneratesCertificate() {
        when(donationMapper.selectById(10L)).thenReturn(donation(10L, 20L, 5L, 2L, 0));
        when(donationMapper.countByCertificateNo(anyString())).thenReturn(0);
        when(donationMapper.countByVerifyToken(anyString())).thenReturn(0);
        when(donationMapper.approveAudit(anyLong(), anyLong(), anyString(), any(LocalDateTime.class),
                isNull(), anyInt(), anyString(), anyString())).thenReturn(1);
        when(itemMapper.completeDonationItem(eq(20L), eq(10L), any(LocalDateTime.class))).thenReturn(1);

        DonationAuditDTO dto = new DonationAuditDTO();
        dto.setDonationId(10L);
        dto.setPass(true);
        dto.setReceivedQty(4);
        DonationAuditVO vo = service.audit(dto, club(2L)).getData();

        assertEquals(10L, vo.getDonationId());
        assertEquals(1, vo.getAuditStatus());
        assertNotNull(vo.getCertificateNo());
        assertTrue(vo.getCertificateNo().startsWith("CSU"));
        ArgumentCaptor<String> certCaptor = ArgumentCaptor.forClass(String.class);
        verify(donationMapper).approveAudit(eq(10L), eq(2L), eq("club02"), any(LocalDateTime.class),
                isNull(), eq(4), certCaptor.capture(), anyString());
        assertTrue(certCaptor.getValue().startsWith("CSU"));
        verify(itemMapper).completeDonationItem(eq(20L), eq(10L), any(LocalDateTime.class));
        verify(certificateService).renderPdf(10L);
    }

    @Test
    void auditRejectsReceivedQtyOverDeclaredOrZero() {
        when(donationMapper.selectById(10L)).thenReturn(donation(10L, 20L, 5L, 2L, 0));
        DonationAuditDTO over = new DonationAuditDTO();
        over.setDonationId(10L);
        over.setPass(true);
        over.setReceivedQty(6);
        BizException ex = assertThrows(BizException.class, () -> service.audit(over, club(2L)));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());

        DonationAuditDTO zero = new DonationAuditDTO();
        zero.setDonationId(10L);
        zero.setPass(true);
        zero.setReceivedQty(0);
        assertEquals(ErrorCode.PARAM_ERROR,
                assertThrows(BizException.class, () -> service.audit(zero, club(2L))).getErrorCode());
        verify(donationMapper, never()).approveAudit(anyLong(), anyLong(), anyString(),
                any(LocalDateTime.class), any(), anyInt(), anyString(), anyString());
    }

    @Test
    void auditRejectRequiresRemarkAndReleasesItemLock() {
        when(donationMapper.selectById(10L)).thenReturn(donation(10L, 20L, 5L, 2L, 0));
        DonationAuditDTO bad = new DonationAuditDTO();
        bad.setDonationId(10L);
        bad.setPass(false);
        BizException ex = assertThrows(BizException.class, () -> service.audit(bad, club(2L)));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());

        DonationAuditDTO ok = new DonationAuditDTO();
        ok.setDonationId(10L);
        ok.setPass(false);
        ok.setRemark("物品不符合要求");
        when(donationMapper.rejectAudit(eq(10L), eq(2L), eq("club02"), any(LocalDateTime.class), eq("物品不符合要求")))
                .thenReturn(1);
        when(itemMapper.releaseDonationItem(eq(20L), eq(10L), any(LocalDateTime.class))).thenReturn(1);

        DonationAuditVO vo = service.audit(ok, club(2L)).getData();
        assertEquals(10L, vo.getDonationId());
        assertEquals(2, vo.getAuditStatus());
        assertNull(vo.getCertificateNo());
        verify(itemMapper).releaseDonationItem(eq(20L), eq(10L), any(LocalDateTime.class));
        verify(certificateService, never()).renderPdf(anyLong());
    }

    @Test
    void auditCrossClubForbidden() {
        when(donationMapper.selectById(10L)).thenReturn(donation(10L, 20L, 5L, 2L, 0));
        DonationAuditDTO dto = new DonationAuditDTO();
        dto.setDonationId(10L);
        dto.setPass(true);
        dto.setReceivedQty(4);
        BizException ex = assertThrows(BizException.class, () -> service.audit(dto, club(3L)));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
        verify(donationMapper, never()).approveAudit(anyLong(), anyLong(), anyString(),
                any(LocalDateTime.class), any(), anyInt(), anyString(), anyString());
    }

    @Test
    void auditRejectsAlreadyProcessedDonation() {
        when(donationMapper.selectById(10L)).thenReturn(donation(10L, 20L, 5L, 2L, 1));
        DonationAuditDTO dto = new DonationAuditDTO();
        dto.setDonationId(10L);
        dto.setPass(true);
        dto.setReceivedQty(4);
        BizException ex = assertThrows(BizException.class, () -> service.audit(dto, club(2L)));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex.getErrorCode());
    }

    @Test
    void distributeAppendsLedgerEntryWithOptimisticVersion() {
        Donation d = donation(10L, 20L, 5L, 2L, 1);
        d.setReceivedQty(4);
        d.setDistributedQty(2);
        when(donationMapper.selectById(10L)).thenReturn(d);
        when(donationMapper.addDistribution(eq(10L), eq(2), eq(2), eq("club02"), eq("社区图书角"),
                eq("k1"), eq(4), anyString(), any(LocalDateTime.class))).thenReturn(1);

        DistributeVO vo = service.distribute(distributeDto(10L, 2, 2, "社区图书角", "k1"), club(2L)).getData();
        assertEquals(10L, vo.getDonationId());
        assertEquals(4, vo.getReceivedQty());
        assertEquals(4, vo.getDistributedQty());
        assertNotNull(vo.getDistributedAt());
    }

    @Test
    void distributeStaleExpectedTotalReturnsVersionConflict2017() {
        Donation d = donation(10L, 20L, 5L, 2L, 1);
        d.setReceivedQty(4);
        d.setDistributedQty(3);
        when(donationMapper.selectById(10L)).thenReturn(d);

        DonationDistributeDTO dto = distributeDto(10L, 3, 0, "社区图书角", "k2");
        BizException ex = assertThrows(BizException.class, () -> service.distribute(dto, club(2L)));
        assertEquals(ErrorCode.VERSION_CONFLICT, ex.getErrorCode());
        assertEquals(409, ex.getErrorCode().getHttpStatus());
        verify(donationMapper, never()).addDistribution(anyLong(), anyInt(), anyInt(), anyString(),
                anyString(), anyString(), anyInt(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void distributeExceedingReceivedQtyRejectedWith1001() {
        Donation d = donation(10L, 20L, 5L, 2L, 1);
        d.setReceivedQty(4);
        d.setDistributedQty(2);
        when(donationMapper.selectById(10L)).thenReturn(d);

        DonationDistributeDTO dto = distributeDto(10L, 3, 2, "社区图书角", "k3");
        BizException ex = assertThrows(BizException.class, () -> service.distribute(dto, club(2L)));
        assertEquals(ErrorCode.PARAM_ERROR, ex.getErrorCode());
        assertEquals("累计发放数量不能超过实收数量", ex.getMessage());
        verify(donationMapper, never()).addDistribution(anyLong(), anyInt(), anyInt(), anyString(),
                anyString(), anyString(), anyInt(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void distributeIsIdempotentByRequestKey() {
        Donation d = donation(10L, 20L, 5L, 2L, 1);
        d.setReceivedQty(3);
        d.setDistributedQty(1);
        d.setDistributionLog("[{\"by\":\"club02\",\"time\":\"2026-01-02 10:00:00\",\"dest\":\"A\",\"qty\":1,\"key\":\"k1\",\"after\":1}]");
        when(donationMapper.selectById(10L)).thenReturn(d);

        DistributeVO vo = service.distribute(distributeDto(10L, 1, 0, "A", "k1"), club(2L)).getData();
        assertEquals(10L, vo.getDonationId());
        assertEquals(3, vo.getReceivedQty());
        assertEquals(1, vo.getDistributedQty());
        assertEquals("2026-01-02 10:00:00", vo.getDistributedAt());
        verify(donationMapper, never()).addDistribution(anyLong(), anyInt(), anyInt(), anyString(),
                anyString(), anyString(), anyInt(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void distributeRejectsOtherClubAndPendingAudit() {
        when(donationMapper.selectById(10L)).thenReturn(donation(10L, 20L, 5L, 2L, 1));
        BizException forbidden = assertThrows(BizException.class,
                () -> service.distribute(distributeDto(10L, 1, 0, "A", "k9"), club(3L)));
        assertEquals(ErrorCode.FORBIDDEN, forbidden.getErrorCode());

        when(donationMapper.selectById(10L)).thenReturn(donation(10L, 20L, 5L, 2L, 0));
        BizException pending = assertThrows(BizException.class,
                () -> service.distribute(distributeDto(10L, 1, 0, "A", "k9"), club(2L)));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, pending.getErrorCode());
    }

    @Test
    void distributeMapsLostUpdateToVersionConflict() {
        Donation d = donation(10L, 20L, 5L, 2L, 1);
        d.setReceivedQty(4);
        d.setDistributedQty(1);
        when(donationMapper.selectById(10L)).thenReturn(d);
        when(donationMapper.addDistribution(eq(10L), eq(1), eq(1), eq("club02"), eq("A"),
                eq("k4"), eq(2), anyString(), any(LocalDateTime.class))).thenReturn(0);

        BizException ex = assertThrows(BizException.class,
                () -> service.distribute(distributeDto(10L, 1, 1, "A", "k4"), club(2L)));
        assertEquals(ErrorCode.VERSION_CONFLICT, ex.getErrorCode());
    }

    @Test
    void verifyReturnsSanitizedPublicProjection() throws Exception {
        Donation d = donation(10L, 20L, 5L, 2L, 1);
        d.setCertificateNo("CSU202601123456");
        d.setVerifyToken("0123456789abcdef0123456789abcdef");
        d.setReceivedQty(4);
        d.setAuditTime(LocalDateTime.of(2026, 1, 2, 10, 0, 0));
        when(donationMapper.selectByVerifyToken("tok")).thenReturn(d);
        when(itemMapper.selectById(20L)).thenReturn(item(20L, 5L, 3));
        User club = clubUser(2L);
        club.setContact("13800000000");
        club.setCampusEmail("club@example.com");
        club.setCampusEmail("club@example.com");
        when(userMapper.selectById(2L)).thenReturn(club);

        VerifyPublicVO vo = service.verify("tok").getData();
        assertEquals("CSU202601123456", vo.getCertificateNo());
        assertEquals("中南大学爱心社", vo.getClubName());
        assertEquals("旧书", vo.getItemTitle());
        assertEquals(4, vo.getReceivedQty());
        assertEquals("2026-01-02 10:00:00", vo.getAuditTime());
        assertEquals(Boolean.TRUE, vo.getValid());

        String json = new ObjectMapper().writeValueAsString(vo);
        assertFalse(json.contains("donorId"));
        assertFalse(json.contains("studentNo"));
        assertFalse(json.contains("contact"));
        assertFalse(json.contains("13800000000"));
        assertFalse(json.contains("club@example.com"));
    }

    @Test
    void verifyInvalidTokenReturnsStatusNotAllowed() {
        when(donationMapper.selectByVerifyToken("bad")).thenReturn(null);
        BizException ex = assertThrows(BizException.class, () -> service.verify("bad"));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex.getErrorCode());
        assertEquals(409, ex.getErrorCode().getHttpStatus());
    }

    @Test
    void downloadCertificateAllowedForDonorOrOwningClub() {
        Donation d = donation(10L, 20L, 5L, 2L, 1);
        d.setCertificateNo("CSU202601123456");
        when(donationMapper.selectById(10L)).thenReturn(d);
        byte[] pdf = new byte[]{1, 2, 3};
        when(certificateService.readOrRenderPdf(d)).thenReturn(pdf);

        assertArrayEquals(pdf, service.downloadCert(10L, student(5L)));
        assertArrayEquals(pdf, service.downloadCert(10L, club(2L)));

        BizException ex = assertThrows(BizException.class, () -> service.downloadCert(10L, student(6L)));
        assertEquals(ErrorCode.FORBIDDEN, ex.getErrorCode());
    }

    @Test
    void downloadCertificateRejectsPendingDonation() {
        when(donationMapper.selectById(10L)).thenReturn(donation(10L, 20L, 5L, 2L, 0));
        BizException ex = assertThrows(BizException.class, () -> service.downloadCert(10L, club(2L)));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex.getErrorCode());
    }

    @Test
    void exportLedgerProducesXlsxWithDonationColumns() throws Exception {
        Donation d = donation(10L, 20L, 5L, 2L, 1);
        d.setCertificateNo("CSU202601123456");
        d.setReceivedQty(4);
        d.setDistributedQty(2);
        d.setAuditTime(LocalDateTime.of(2026, 1, 2, 10, 0, 0));
        d.setDistributedAt(LocalDateTime.of(2026, 1, 3, 9, 0, 0));
        d.setCreateTime(LocalDateTime.of(2026, 1, 1, 8, 0, 0));
        when(donationMapper.selectForLedger(eq(2L), any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(List.of(d));
        when(itemMapper.selectById(20L)).thenReturn(item(20L, 5L, 3));
        when(userMapper.selectById(2L)).thenReturn(clubUser(2L));
        User donor = new User();
        donor.setId(5L);
        donor.setRealName("瑞同学");
        when(userMapper.selectById(5L)).thenReturn(donor);

        byte[] xlsx = service.exportLedger(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 7), club(2L));
        assertTrue(xlsx.length > 100);
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sheet = workbook.getSheetAt(0);
            assertEquals("捐赠台账", sheet.getSheetName());
            assertEquals("凭证编号", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("CSU202601123456", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("旧书", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("5", sheet.getRow(1).getCell(4).getStringCellValue());
            assertEquals("4", sheet.getRow(1).getCell(5).getStringCellValue());
            assertEquals("2", sheet.getRow(1).getCell(6).getStringCellValue());
            assertEquals("2", sheet.getRow(1).getCell(7).getStringCellValue());
        }
        verify(donationMapper).selectForLedger(eq(2L), any(LocalDateTime.class), any(LocalDateTime.class));
    }

    @Test
    void exportLedgerAllowsAdminOverAllClubs() {
        when(donationMapper.selectForLedger(isNull(), any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(List.of());
        byte[] xlsx = service.exportLedger(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 7), admin());
        assertTrue(xlsx.length > 100);
        verify(donationMapper).selectForLedger(isNull(), any(LocalDateTime.class), any(LocalDateTime.class));
    }

    @Test
    void exportLedgerRejectsInvalidDateRangeAndStudentRole() {
        BizException range = assertThrows(BizException.class,
                () -> service.exportLedger(LocalDate.of(2026, 1, 7), LocalDate.of(2026, 1, 1), club(2L)));
        assertEquals(ErrorCode.PARAM_ERROR, range.getErrorCode());

        BizException role = assertThrows(BizException.class,
                () -> service.exportLedger(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 7), student(5L)));
        assertEquals(ErrorCode.FORBIDDEN, role.getErrorCode());
    }
}
