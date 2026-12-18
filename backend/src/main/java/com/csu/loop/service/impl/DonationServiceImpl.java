package com.csu.loop.service.impl;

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
import com.csu.loop.service.DonationService;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.ExcelUtil;
import com.csu.loop.util.IdUtil;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.DistributeVO;
import com.csu.loop.vo.DonationApplyVO;
import com.csu.loop.vo.DonationAuditVO;
import com.csu.loop.vo.DonationSummaryVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.VerifyPublicVO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 闲置快捐模块服务实现。
 */
@Service
public class DonationServiceImpl implements DonationService {

    private static final Logger log = LoggerFactory.getLogger(DonationServiceImpl.class);

    private static final String LOCK_KIND_DONATION = "donation";

    private final DonationMapper donationMapper;
    private final ItemMapper itemMapper;
    private final UserMapper userMapper;
    private final CertificateService certificateService;
    private final ObjectMapper objectMapper;

    public DonationServiceImpl(DonationMapper donationMapper,
                               ItemMapper itemMapper,
                               UserMapper userMapper,
                               CertificateService certificateService,
                               ObjectMapper objectMapper) {
        this.donationMapper = donationMapper;
        this.itemMapper = itemMapper;
        this.userMapper = userMapper;
        this.certificateService = certificateService;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<DonationApplyVO> apply(DonationApplyDTO dto, SessionUser user) {
        requireVerifiedStudent(user);
        if (dto == null || dto.getItemId() == null || dto.getClubId() == null || dto.getDeclaredQty() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "申请参数不完整");
        }
        if (dto.getDeclaredQty() < 1) {
            throw new BizException(ErrorCode.PARAM_ERROR, "申报数量必须大于0");
        }
        Item item = itemMapper.selectById(dto.getItemId());
        if (item == null
                || (item.getIsDeleted() != null && item.getIsDeleted() != 0)
                || item.getStatus() == null || item.getStatus() != 1
                || item.getOwnerId() == null || !item.getOwnerId().equals(user.getUserId())) {
            throw new BizException(ErrorCode.DONATION_NOT_ALLOWED, "禁止申请捐赠");
        }
        User club = userMapper.selectById(dto.getClubId());
        if (club == null || !Const.ROLE_CLUB.equals(club.getRole())
                || club.getStatus() == null || club.getStatus() != 1) {
            throw new BizException(ErrorCode.PARAM_ERROR, "接收社团不存在或不可用");
        }
        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        Donation donation = new Donation();
        donation.setItemId(item.getId());
        donation.setDonorId(user.getUserId());
        donation.setClubId(dto.getClubId());
        donation.setAuditStatus(0);
        donation.setDeclaredQty(dto.getDeclaredQty());
        donation.setDistributedQty(0);
        donationMapper.insert(donation);
        int rows = itemMapper.lockForDonation(item.getId(), donation.getId(), user.getUserId(), now);
        if (rows != 1) {
            throw new BizException(ErrorCode.DONATION_NOT_ALLOWED, "物品已被占用，不能重复申请捐赠");
        }
        return Result.ok(new DonationApplyVO(donation.getId(), 0));
    }

    @Override
    public Result<PageResult<DonationSummaryVO>> list(DonationQuery query, SessionUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        PermissionUtil.checkRole(user, Const.ROLE_CLUB, Const.ROLE_ADMIN);
        DonationQuery q = query == null ? new DonationQuery() : query;
        Integer auditStatus = q.getAuditStatus();
        if (auditStatus != null && auditStatus != 0 && auditStatus != 1 && auditStatus != 2) {
            throw new BizException(ErrorCode.PARAM_ERROR, "审核状态只能为 0、1 或 2");
        }
        int page = q.getNormalizedPage();
        int pageSize = q.getNormalizedPageSize();
        Long clubId = Const.ROLE_CLUB.equals(user.getRole()) ? user.getUserId() : null;
        long total = donationMapper.countList(clubId, auditStatus);
        int pages = total == 0 ? 0 : (int) Math.ceil((double) total / pageSize);
        List<DonationSummaryVO> list = new ArrayList<>();
        if (total > 0) {
            List<Donation> rows = donationMapper.selectList(clubId, auditStatus, (page - 1) * pageSize, pageSize);
            if (rows != null) {
                for (Donation d : rows) {
                    list.add(toSummaryVO(d));
                }
            }
        }
        return Result.ok(new PageResult<>(list, total, pages, page, pageSize));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<DonationAuditVO> audit(DonationAuditDTO dto, SessionUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        PermissionUtil.checkRole(user, Const.ROLE_CLUB);
        if (dto == null || dto.getDonationId() == null || dto.getPass() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "审核参数不完整");
        }
        Donation donation = donationMapper.selectById(dto.getDonationId());
        if (donation == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "捐赠申请不存在或已处理");
        }
        if (!user.getUserId().equals(donation.getClubId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权审核其他社团的捐赠申请");
        }
        if (donation.getAuditStatus() == null || donation.getAuditStatus() != 0) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该捐赠申请已审核");
        }
        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        String remark = trimToNull(dto.getRemark());
        if (remark != null && remark.length() > 255) {
            throw new BizException(ErrorCode.PARAM_ERROR, "审核意见长度不能超过255字");
        }
        if (Boolean.TRUE.equals(dto.getPass())) {
            int declaredQty = donation.getDeclaredQty() == null ? 0 : donation.getDeclaredQty();
            Integer receivedQty = dto.getReceivedQty();
            if (receivedQty == null || receivedQty < 1 || receivedQty > declaredQty) {
                throw new BizException(ErrorCode.PARAM_ERROR, "实收数量必须大于 0 且不超过申报数量");
            }
            String certificateNo = generateCertificateNo();
            String verifyToken = generateVerifyToken();
            int rows = donationMapper.approveAudit(donation.getId(), user.getUserId(), user.getUsername(), now,
                    remark, receivedQty, certificateNo, verifyToken);
            if (rows != 1) {
                throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该捐赠申请已审核");
            }
            int itemRows = itemMapper.completeDonationItem(donation.getItemId(), donation.getId(), now);
            if (itemRows != 1) {
                throw new BizException(ErrorCode.DONATION_NOT_ALLOWED, "物品状态异常，无法完成捐赠");
            }
            Long donationId = donation.getId();
            runAfterCommit(() -> {
                try {
                    certificateService.renderPdf(donationId);
                } catch (Exception ex) {
                    log.error("渲染捐赠凭证 PDF 失败 donationId={}", donationId, ex);
                }
            });
            return Result.ok(new DonationAuditVO(donation.getId(), 1, certificateNo));
        }
        if (remark == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "驳回捐赠必须填写理由");
        }
        int rows = donationMapper.rejectAudit(donation.getId(), user.getUserId(), user.getUsername(), now, remark);
        if (rows != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该捐赠申请已审核");
        }
        int itemRows = itemMapper.releaseDonationItem(donation.getItemId(), donation.getId(), now);
        if (itemRows != 1) {
            throw new BizException(ErrorCode.DONATION_NOT_ALLOWED, "物品状态异常，无法释放占用");
        }
        return Result.ok(new DonationAuditVO(donation.getId(), 2, null));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result<DistributeVO> distribute(DonationDistributeDTO dto, SessionUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        PermissionUtil.checkRole(user, Const.ROLE_CLUB);
        if (dto == null || dto.getDonationId() == null
                || dto.getDistributedTotal() == null || dto.getExpectedTotal() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "发放参数不完整");
        }
        int qty = dto.getDistributedTotal();
        int expectedTotal = dto.getExpectedTotal();
        if (qty < 1) {
            throw new BizException(ErrorCode.PARAM_ERROR, "本次发放数量必须大于0");
        }
        if (expectedTotal < 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "期望累计发放数不能小于0");
        }
        String destination = trimToNull(dto.getDestination());
        if (destination == null || destination.length() > 200) {
            throw new BizException(ErrorCode.PARAM_ERROR, "发放去向不能为空且长度不能超过200字");
        }
        String requestKey = trimToNull(dto.getRequestKey());
        if (requestKey == null || requestKey.length() > 36) {
            throw new BizException(ErrorCode.PARAM_ERROR, "requestKey 不能为空且长度不能超过36位");
        }
        Donation donation = donationMapper.selectById(dto.getDonationId());
        if (donation == null || !user.getUserId().equals(donation.getClubId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权登记其他社团的发放台账");
        }
        if (donation.getAuditStatus() == null || donation.getAuditStatus() != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "捐赠申请尚未审核通过");
        }
        DistributeVO existing = findExistingDistribution(donation, requestKey);
        if (existing != null) {
            return Result.ok(existing);
        }
        int current = donation.getDistributedQty() == null ? 0 : donation.getDistributedQty();
        int received = donation.getReceivedQty() == null ? 0 : donation.getReceivedQty();
        if (expectedTotal != current) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, "台账累计值已变化，请刷新后重试");
        }
        if (current + qty > received) {
            throw new BizException(ErrorCode.PARAM_ERROR, "累计发放数量不能超过实收数量");
        }
        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        String timeText = DateUtil.format(now);
        int afterTotal = expectedTotal + qty;
        int rows = donationMapper.addDistribution(donation.getId(), qty, expectedTotal, user.getUsername(),
                destination, requestKey, afterTotal, timeText, now);
        if (rows != 1) {
            Donation latest = donationMapper.selectById(donation.getId());
            DistributeVO latestExisting = latest == null ? null : findExistingDistribution(latest, requestKey);
            if (latestExisting != null) {
                return Result.ok(latestExisting);
            }
            throw new BizException(ErrorCode.VERSION_CONFLICT, "台账累计值已变化，请刷新后重试");
        }
        return Result.ok(new DistributeVO(donation.getId(), donation.getReceivedQty(), afterTotal, timeText));
    }

    @Override
    public byte[] downloadCert(Long id, SessionUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (id == null || id <= 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "捐赠申请ID不能为空");
        }
        Donation donation = donationMapper.selectById(id);
        if (donation == null
                || donation.getAuditStatus() == null || donation.getAuditStatus() != 1
                || donation.getCertificateNo() == null || donation.getCertificateNo().isBlank()) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "捐赠凭证不存在或尚未生成");
        }
        boolean isDonor = user.getUserId().equals(donation.getDonorId());
        boolean isClub = Const.ROLE_CLUB.equals(user.getRole()) && user.getUserId().equals(donation.getClubId());
        if (!isDonor && !isClub) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权下载该捐赠凭证");
        }
        return certificateService.readOrRenderPdf(donation);
    }

    @Override
    public Result<VerifyPublicVO> verify(String token) {
        String normalizedToken = trimToNull(token);
        if (normalizedToken == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "凭证无效或尚未通过审核");
        }
        Donation donation = donationMapper.selectByVerifyToken(normalizedToken);
        if (donation == null
                || donation.getAuditStatus() == null || donation.getAuditStatus() != 1
                || donation.getCertificateNo() == null || donation.getCertificateNo().isBlank()) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "凭证无效或尚未通过审核");
        }
        Item item = itemMapper.selectById(donation.getItemId());
        User club = userMapper.selectById(donation.getClubId());
        String itemTitle = item == null ? null : item.getTitle();
        String clubName = club == null ? null : displayName(club.getRealName(), club.getUsername());
        VerifyPublicVO vo = new VerifyPublicVO(
                donation.getCertificateNo(),
                clubName,
                itemTitle,
                donation.getReceivedQty(),
                DateUtil.format(donation.getAuditTime()),
                Boolean.TRUE);
        return Result.ok(vo);
    }

    @Override
    public byte[] exportLedger(LocalDate startDate, LocalDate endDate, SessionUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        PermissionUtil.checkRole(user, Const.ROLE_CLUB, Const.ROLE_ADMIN);
        if (startDate == null || endDate == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "开始日期和结束日期不能为空");
        }
        if (startDate.isAfter(endDate)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "开始日期不能晚于结束日期");
        }
        Long clubId = Const.ROLE_CLUB.equals(user.getRole()) ? user.getUserId() : null;
        LocalDateTime startTime = startDate.atStartOfDay();
        LocalDateTime endTime = endDate.plusDays(1).atStartOfDay();
        List<Donation> donations = donationMapper.selectForLedger(clubId, startTime, endTime);
        List<String> headers = Arrays.asList("凭证编号", "捐赠物品", "接收社团", "捐赠人", "申报数量",
                "实收数量", "已发放数量", "剩余数量", "审核时间", "最近发放时间", "申请时间");
        List<List<String>> rows = new ArrayList<>();
        if (donations != null) {
            for (Donation d : donations) {
                Item item = itemMapper.selectById(d.getItemId());
                User club = userMapper.selectById(d.getClubId());
                User donor = userMapper.selectById(d.getDonorId());
                int declared = d.getDeclaredQty() == null ? 0 : d.getDeclaredQty();
                int received = d.getReceivedQty() == null ? 0 : d.getReceivedQty();
                int distributed = d.getDistributedQty() == null ? 0 : d.getDistributedQty();
                rows.add(Arrays.asList(
                        nvl(d.getCertificateNo()),
                        item == null ? "" : nvl(item.getTitle()),
                        club == null ? "" : displayName(club.getRealName(), club.getUsername()),
                        donor == null ? "" : displayName(donor.getRealName(), donor.getUsername()),
                        String.valueOf(declared),
                        String.valueOf(received),
                        String.valueOf(distributed),
                        String.valueOf(Math.max(received - distributed, 0)),
                        nvl(DateUtil.format(d.getAuditTime())),
                        nvl(DateUtil.format(d.getDistributedAt())),
                        nvl(DateUtil.format(d.getCreateTime()))
                ));
            }
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ExcelUtil.writeXlsx("捐赠台账", headers, rows, out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "导出捐赠台账失败，请稍后重试");
        }
    }

    private DistributeVO findExistingDistribution(Donation donation, String requestKey) {
        if (donation == null || requestKey == null || requestKey.isEmpty()) {
            return null;
        }
        String logJson = donation.getDistributionLog();
        if (logJson == null || logJson.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(logJson);
            if (root == null || !root.isArray()) {
                return null;
            }
            for (JsonNode node : root) {
                if (node.hasNonNull("key") && requestKey.equals(node.get("key").asText())) {
                    int after = node.hasNonNull("after") ? node.get("after").asInt() : 0;
                    String time = node.hasNonNull("time") ? node.get("time").asText() : null;
                    return new DistributeVO(donation.getId(), donation.getReceivedQty(), after, time);
                }
            }
        } catch (Exception e) {
            log.warn("解析捐赠发放日志失败 donationId={}", donation.getId());
        }
        return null;
    }

    private String generateCertificateNo() {
        for (int i = 0; i < 10; i++) {
            String candidate = IdUtil.certNo("CSU");
            if (donationMapper.countByCertificateNo(candidate) == 0) {
                return candidate;
            }
        }
        throw new BizException(ErrorCode.SYSTEM_ERROR, "凭证编号生成失败，请重试");
    }

    private String generateVerifyToken() {
        for (int i = 0; i < 10; i++) {
            String candidate = IdUtil.verifyToken();
            if (donationMapper.countByVerifyToken(candidate) == 0) {
                return candidate;
            }
        }
        throw new BizException(ErrorCode.SYSTEM_ERROR, "验真令牌生成失败，请重试");
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private DonationSummaryVO toSummaryVO(Donation d) {
        DonationSummaryVO vo = new DonationSummaryVO();
        vo.setDonationId(d.getId());
        vo.setItemId(d.getItemId());
        vo.setDonorId(d.getDonorId());
        vo.setClubId(d.getClubId());
        vo.setAuditStatus(d.getAuditStatus());
        vo.setReceivedQty(d.getReceivedQty());
        vo.setDistributedQty(d.getDistributedQty());
        vo.setCertificateNo(d.getCertificateNo());
        vo.setAuditTime(DateUtil.format(d.getAuditTime()));
        vo.setDeclaredQty(d.getDeclaredQty());
        return vo;
    }

    private void requireVerifiedStudent(SessionUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (!Const.ROLE_STUDENT.equals(user.getRole())
                || user.getAuthStatus() == null || user.getAuthStatus() != 1) {
            throw new BizException(ErrorCode.FORBIDDEN, "请先完成校园身份核对通过后再操作");
        }
    }

    private String displayName(String realName, String username) {
        if (realName != null && !realName.isBlank()) {
            return realName;
        }
        return username == null ? "" : username;
    }

    private String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String nvl(String text) {
        return text == null ? "" : text;
    }
}
