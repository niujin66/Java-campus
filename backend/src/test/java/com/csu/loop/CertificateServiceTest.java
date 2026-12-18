package com.csu.loop;

import com.csu.loop.entity.Donation;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.DonationMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.service.CertificateService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 捐赠凭证 PDF 渲染、落盘与按原编号重绘测试。
 */
class CertificateServiceTest {

    private Donation donationWithCertificate() {
        Donation d = new Donation();
        d.setId(10L);
        d.setItemId(20L);
        d.setDonorId(5L);
        d.setClubId(2L);
        d.setAuditStatus(1);
        d.setCertificateNo("CSU202601123456");
        d.setVerifyToken("0123456789abcdef0123456789abcdef");
        d.setReceivedQty(4);
        d.setAuditTime(LocalDateTime.of(2026, 1, 2, 10, 0, 0));
        return d;
    }

    @Test
    void rendersPdfWithChineseFontAndQrAndKeepsCertificateNumberOnRedraw(@TempDir Path tempDir) throws Exception {
        DonationMapper donationMapper = mock(DonationMapper.class);
        ItemMapper itemMapper = mock(ItemMapper.class);
        UserMapper userMapper = mock(UserMapper.class);
        CertificateService service = new CertificateService(donationMapper, itemMapper, userMapper,
                tempDir.toString(), "http://example.test");

        Donation donation = donationWithCertificate();
        when(donationMapper.selectById(10L)).thenReturn(donation);
        Item item = new Item();
        item.setId(20L);
        item.setTitle("旧书");
        when(itemMapper.selectById(20L)).thenReturn(item);
        User donor = new User();
        donor.setId(5L);
        donor.setRealName("瑞同学");
        when(userMapper.selectById(5L)).thenReturn(donor);
        User club = new User();
        club.setId(2L);
        club.setRealName("中南大学爱心社");
        when(userMapper.selectById(2L)).thenReturn(club);

        service.renderPdf(10L);
        Path pdf = tempDir.resolve("CSU202601123456.pdf");
        assertTrue(Files.exists(pdf));
        byte[] first = Files.readAllBytes(pdf);
        assertTrue(first.length > 1000);
        assertEquals('%', (char) first[0]);
        assertEquals('P', (char) first[1]);
        assertEquals('D', (char) first[2]);
        assertEquals('F', (char) first[3]);

        byte[] read = service.readOrRenderPdf(donation);
        assertArrayEquals(first, read);

        Files.delete(pdf);
        byte[] redrawn = service.readOrRenderPdf(donation);
        assertTrue(Files.exists(pdf));
        assertTrue(redrawn.length > 1000);
        assertEquals("CSU202601123456", donation.getCertificateNo());
        assertEquals("0123456789abcdef0123456789abcdef", donation.getVerifyToken());
    }

    @Test
    void renderPdfRejectsDonationWithoutCertificate(@TempDir Path tempDir) {
        DonationMapper donationMapper = mock(DonationMapper.class);
        ItemMapper itemMapper = mock(ItemMapper.class);
        UserMapper userMapper = mock(UserMapper.class);
        CertificateService service = new CertificateService(donationMapper, itemMapper, userMapper,
                tempDir.toString(), "");

        Donation pending = new Donation();
        pending.setId(11L);
        pending.setAuditStatus(0);
        when(donationMapper.selectById(11L)).thenReturn(pending);
        BizException ex = assertThrows(BizException.class, () -> service.renderPdf(11L));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, ex.getErrorCode());

        BizException download = assertThrows(BizException.class, () -> service.readOrRenderPdf(pending));
        assertEquals(ErrorCode.STATUS_NOT_ALLOWED, download.getErrorCode());
    }
}
