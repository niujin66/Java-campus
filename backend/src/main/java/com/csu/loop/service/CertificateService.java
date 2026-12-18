package com.csu.loop.service;

import com.csu.loop.entity.Donation;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.DonationMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.PdfUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

/**
 * 捐赠凭证服务：CSU 凭证号对应的 PDF 渲染、落盘与按原编号重绘。
 */
@Service
public class CertificateService {

    private static final Logger log = LoggerFactory.getLogger(CertificateService.class);

    private final DonationMapper donationMapper;
    private final ItemMapper itemMapper;
    private final UserMapper userMapper;
    private final String certRoot;
    private final String verifyBaseUrl;

    public CertificateService(DonationMapper donationMapper,
                              ItemMapper itemMapper,
                              UserMapper userMapper,
                              @Value("${app.cert-root}") String certRoot,
                              @Value("${app.verify-base-url:http://localhost:8080}") String verifyBaseUrl) {
        this.donationMapper = donationMapper;
        this.itemMapper = itemMapper;
        this.userMapper = userMapper;
        this.certRoot = certRoot;
        this.verifyBaseUrl = verifyBaseUrl;
    }

    /**
     * 将指定捐赠单的凭证 PDF 渲染并落盘到 app.cert-root/{certificateNo}.pdf。
     * 事务提交后调用；失败抛出 BizException(DEPENDENCY_UNAVAILABLE)。
     */
    public void renderPdf(Long donationId) {
        Donation donation = donationMapper.selectById(donationId);
        if (donation == null || donation.getAuditStatus() == null || donation.getAuditStatus() != 1
                || donation.getCertificateNo() == null || donation.getCertificateNo().isBlank()) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "捐赠凭证尚未生成");
        }
        Item item = itemMapper.selectById(donation.getItemId());
        User donor = userMapper.selectById(donation.getDonorId());
        User club = userMapper.selectById(donation.getClubId());
        String itemTitle = item != null && item.getTitle() != null && !item.getTitle().isBlank()
                ? item.getTitle() : "捐赠物品";
        String donorAlias = donor != null ? displayName(donor.getRealName(), donor.getUsername()) : "爱心捐赠人";
        String clubName = club != null ? displayName(club.getRealName(), club.getUsername()) : "接收社团";
        String auditTime = DateUtil.format(donation.getAuditTime());
        String verifyUrl = buildVerifyUrl(donation.getVerifyToken(), donation.getCertificateNo());
        int receivedQty = donation.getReceivedQty() == null ? 0 : donation.getReceivedQty();
        PdfUtil.CertData certData = new PdfUtil.CertData(
                donation.getCertificateNo(),
                donorAlias,
                clubName,
                itemTitle,
                receivedQty,
                auditTime == null ? "" : auditTime,
                verifyUrl);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            PdfUtil.renderDonationPdf(certData, out);
            Path dir = Paths.get(certRoot);
            Files.createDirectories(dir);
            Path target = dir.resolve(donation.getCertificateNo() + ".pdf");
            Files.write(target, out.toByteArray(),
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "生成捐赠凭证 PDF 失败，请稍后重试");
        }
    }

    /**
     * 读取凭证 PDF；磁盘缺失时按原凭证编号与验真令牌即时重绘（不更换编号）。
     */
    public byte[] readOrRenderPdf(Donation donation) {
        if (donation == null || donation.getCertificateNo() == null || donation.getCertificateNo().isBlank()) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "捐赠凭证尚未生成");
        }
        Path target = Paths.get(certRoot).resolve(donation.getCertificateNo() + ".pdf");
        try {
            if (!Files.exists(target) || Files.size(target) == 0) {
                log.info("凭证文件缺失，按原编号重新渲染 donationId={} certificateNo={}",
                        donation.getId(), donation.getCertificateNo());
                renderPdf(donation.getId());
            }
            return Files.readAllBytes(target);
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "读取捐赠凭证失败，请稍后重试");
        }
    }

    private String buildVerifyUrl(String token, String certificateNo) {
        String content = (token == null || token.isBlank()) ? certificateNo : token;
        String base = verifyBaseUrl == null ? "" : verifyBaseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/api/donation/verify?token=" + content;
    }

    private String displayName(String realName, String username) {
        if (realName != null && !realName.isBlank()) {
            return realName;
        }
        return username == null ? "" : username;
    }
}
