package com.csu.loop.service;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.donation.DonationApplyDTO;
import com.csu.loop.dto.donation.DonationAuditDTO;
import com.csu.loop.dto.donation.DonationDistributeDTO;
import com.csu.loop.entity.Donation;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.User;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.DonationMapper;
import com.csu.loop.mapper.ItemMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.DateUtil;
import com.csu.loop.util.ExcelUtil;
import com.csu.loop.util.IdUtil;
import com.csu.loop.util.NotifyTemplates;
import com.csu.loop.util.PdfUtil;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.vo.ClubOptionVO;
import com.csu.loop.vo.DonationAuditResultVO;
import com.csu.loop.vo.DonationDistributeResultVO;
import com.csu.loop.vo.DonationSummaryVO;
import com.csu.loop.vo.DonationVerifyVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 闲置快捐通道业务实现（B18～B21、X11、X12、X17）
 */
@Service
public class DonationServiceImpl implements DonationService {

    public static final int AUDIT_PENDING = 0;
    public static final int AUDIT_PASS = 1;
    public static final int AUDIT_REJECT = 2;

    private static final int ITEM_ON_SALE = 1;
    private static final TypeReference<List<Map<String, Object>>> LOG_LIST_TYPE = new TypeReference<>() {};

    private final DonationMapper donations;
    private final ItemMapper items;
    private final UserMapper users;
    private final NotifySender notifySender;
    private final ObjectMapper objectMapper;

    public DonationServiceImpl(DonationMapper donations, ItemMapper items, UserMapper users,
                               NotifySender notifySender, ObjectMapper objectMapper) {
        this.donations = donations;
        this.items = items;
        this.users = users;
        this.notifySender = notifySender;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DonationSummaryVO apply(DonationApplyDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_STUDENT);
        if (dto == null || dto.getItemId() == null || dto.getClubId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "物品与接收社团不能为空");
        }
        if (dto.getDeclaredQty() == null || dto.getDeclaredQty() < 1) {
            throw new BizException(ErrorCode.PARAM_ERROR, "申报数量须大于 0");
        }
        Long actorId = actor.getUserId();

        Item item = items.selectById(dto.getItemId());
        if (item == null || Integer.valueOf(1).equals(item.getIsDeleted())) {
            throw new BizException(ErrorCode.DONATION_NOT_ALLOWED, "物品不存在或已删除");
        }
        if (!actorId.equals(item.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能捐赠本人名下的物品");
        }
        if (!Integer.valueOf(ITEM_ON_SALE).equals(item.getStatus()) || item.getLockKind() != null) {
            throw new BizException(ErrorCode.DONATION_NOT_ALLOWED);
        }

        User club = users.selectById(dto.getClubId());
        if (club == null || !Const.ROLE_CLUB.equals(club.getRole()) || !Integer.valueOf(1).equals(club.getStatus())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "指定的接收社团不存在或未启用");
        }

        Donation record = new Donation();
        record.setItemId(item.getId());
        record.setDonorId(actorId);
        record.setClubId(club.getId());
        record.setAuditStatus(AUDIT_PENDING);
        record.setDeclaredQty(dto.getDeclaredQty());
        record.setDistributedQty(0);
        record.setCreateTime(LocalDateTime.now(DateUtil.ZONE_SHANGHAI));
        if (donations.insert(record) != 1 || record.getId() == null) {
            throw new BizException(ErrorCode.SYSTEM_ERROR);
        }
        if (items.lockItemByDonation(item.getId(), actorId, record.getId()) != 1) {
            throw new BizException(ErrorCode.DONATION_NOT_ALLOWED, "物品已被占用，暂无法提交捐赠");
        }

        notifySender.sendAfterCommit(NotifyTemplates.donationApplied(
                club.getId(), actorId, record.getId(), item.getTitle(), dto.getDeclaredQty()));
        return toSummary(record, item, club);
    }

    @Override
    public PageResult<DonationSummaryVO> list(Integer auditStatus, PageQuery query, SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (auditStatus != null && auditStatus != AUDIT_PENDING && auditStatus != AUDIT_PASS && auditStatus != AUDIT_REJECT) {
            throw new BizException(ErrorCode.PARAM_ERROR, "auditStatus 仅支持 0、1 或 2");
        }
        Long clubScope = null;
        Long donorScope = null;
        if (Const.ROLE_CLUB.equals(actor.getRole())) {
            clubScope = actor.getUserId();
        } else if (Const.ROLE_STUDENT.equals(actor.getRole())) {
            donorScope = actor.getUserId();
        } else if (!Const.ROLE_ADMIN.equals(actor.getRole())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }

        final Long fClub = clubScope;
        final Long fDonor = donorScope;
        PageQuery pageQuery = query == null ? new PageQuery() : query;
        Page<Donation> page = PageHelper.startPage(pageQuery.getNormalizedPage(), pageQuery.getNormalizedPageSize())
                .doSelectPage(() -> donations.selectListByScope(fClub, fDonor, auditStatus));
        Map<Long, Item> itemCache = new HashMap<>();
        Map<Long, User> userCache = new HashMap<>();
        List<DonationSummaryVO> entries = page.stream()
                .map(d -> toSummary(d, resolveItem(d.getItemId(), itemCache), resolveUser(d.getClubId(), userCache)))
                .toList();
        return new PageResult<>(entries, page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DonationAuditResultVO audit(DonationAuditDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_CLUB);
        if (dto == null || dto.getDonationId() == null || dto.getPass() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "审核参数不完整");
        }
        Donation record = requireDonation(dto.getDonationId());
        Long clubId = actor.getUserId();
        if (!clubId.equals(record.getClubId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权审核其他社团的捐赠申请");
        }
        if (!Integer.valueOf(AUDIT_PENDING).equals(record.getAuditStatus())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "该捐赠申请已审核，请勿重复操作");
        }

        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        String remark = trimToNull(dto.getRemark());
        boolean pass = Boolean.TRUE.equals(dto.getPass());
        Integer receivedQty = null;
        String certNo = null;
        String verifyToken = null;
        int targetStatus;

        if (pass) {
            int declared = record.getDeclaredQty() == null ? 1 : record.getDeclaredQty();
            if (dto.getReceivedQty() == null || dto.getReceivedQty() < 1 || dto.getReceivedQty() > declared) {
                throw new BizException(ErrorCode.DONATION_NOT_ALLOWED, "实收数量必须为正整数且不超过申报数量");
            }
            receivedQty = dto.getReceivedQty();
            certNo = IdUtil.certNo("CSU");
            verifyToken = IdUtil.verifyToken();
            targetStatus = AUDIT_PASS;
        } else {
            if (remark == null) {
                throw new BizException(ErrorCode.PARAM_ERROR, "驳回捐赠必须填写审核意见");
            }
            targetStatus = AUDIT_REJECT;
        }

        if (donations.updateAuditConditionally(record.getId(), clubId, AUDIT_PENDING, targetStatus,
                actor.getUsername(), now, remark, receivedQty, certNo, verifyToken) != 1) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "捐赠状态已变化，请刷新后重试");
        }

        if (pass) {
            items.finishItemByDonation(record.getId());
        } else {
            items.unlockItemByDonation(record.getItemId(), record.getId());
        }

        Item item = record.getItemId() == null ? null : items.selectById(record.getItemId());
        if (record.getDonorId() != null) {
            notifySender.sendAfterCommit(NotifyTemplates.donationAudited(
                    record.getDonorId(), clubId, record.getId(), pass,
                    item == null ? null : item.getTitle(), receivedQty, certNo, remark));
        }

        DonationAuditResultVO vo = new DonationAuditResultVO();
        vo.setDonationId(record.getId());
        vo.setAuditStatus(targetStatus);
        vo.setReceivedQty(receivedQty);
        vo.setCertificateNo(certNo);
        vo.setVerifyToken(verifyToken);
        return vo;
    }

    @Override
    public byte[] certificatePdf(Long donationId, SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        Donation record = requireDonation(donationId);
        Long actorId = actor.getUserId();
        boolean allowed = actorId.equals(record.getDonorId())
                || actorId.equals(record.getClubId())
                || Const.ROLE_ADMIN.equals(actor.getRole());
        if (!allowed) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅捐赠人本人、接收社团或管理员可下载凭证");
        }
        if (!Integer.valueOf(AUDIT_PASS).equals(record.getAuditStatus())
                || record.getCertificateNo() == null || record.getCertificateNo().isBlank()) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "捐赠尚未通过审核，暂不可下载凭证");
        }

        User donor = record.getDonorId() == null ? null : users.selectById(record.getDonorId());
        User club = record.getClubId() == null ? null : users.selectById(record.getClubId());
        Item item = record.getItemId() == null ? null : items.selectById(record.getItemId());

        String donorAlias = maskDonorName(donor);
        String clubName = displayName(club, "校园公益社团");
        String itemTitle = item == null || item.getTitle() == null ? "闲置物品" : item.getTitle();
        int receivedQty = record.getReceivedQty() == null ? 1 : record.getReceivedQty();
        String auditTimeText = DateUtil.format(record.getAuditTime());
        String verifyUrl = record.getVerifyToken() == null
                ? record.getCertificateNo()
                : "/api/donation/verify?token=" + record.getVerifyToken();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        PdfUtil.CertData data = new PdfUtil.CertData(
                record.getCertificateNo(), donorAlias, clubName, itemTitle, receivedQty,
                auditTimeText == null ? "-" : auditTimeText, verifyUrl);
        PdfUtil.renderDonationPdf(data, baos);
        return baos.toByteArray();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DonationDistributeResultVO distribute(DonationDistributeDTO dto, SessionUser actor) {
        PermissionUtil.checkRole(actor, Const.ROLE_CLUB);
        if (dto == null || dto.getDonationId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "捐赠单编号不能为空");
        }
        String destination = trimToNull(dto.getDestination());
        String requestKey = trimToNull(dto.getRequestKey());
        if (destination == null || requestKey == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "发放去向与 requestKey 不能为空");
        }

        Donation record = requireDonation(dto.getDonationId());
        Long clubId = actor.getUserId();
        if (!clubId.equals(record.getClubId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作其他社团的捐赠记录");
        }
        if (!Integer.valueOf(AUDIT_PASS).equals(record.getAuditStatus()) || record.getReceivedQty() == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "仅已审核通过且确认实收的捐赠可登记发放");
        }

        List<Map<String, Object>> logs = parseDistributionLog(record.getDistributionLog());
        for (Map<String, Object> entry : logs) {
            if (requestKey.equals(entry.get("requestKey"))) {
                int savedTotal = toInt(entry.get("distributedTotal"),
                        record.getDistributedQty() == null ? 0 : record.getDistributedQty());
                int recv = record.getReceivedQty();
                return distributeResult(record.getId(), recv, savedTotal, record.getDistributedAt());
            }
        }

        int currentDistributed = record.getDistributedQty() == null ? 0 : record.getDistributedQty();
        int expectedTotal = dto.getExpectedTotal() == null ? -1 : dto.getExpectedTotal();
        if (expectedTotal != currentDistributed) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, "累计发放总数已被他人更新，请刷新后重试");
        }

        int receivedQty = record.getReceivedQty();
        int nextTotal = dto.getDistributedTotal() == null ? 0 : dto.getDistributedTotal();
        if (nextTotal <= currentDistributed || nextTotal > receivedQty) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED,
                    "累计发放总数须大于当前已发放数且不超过实收数量(" + receivedQty + ")");
        }

        LocalDateTime now = LocalDateTime.now(DateUtil.ZONE_SHANGHAI);
        Map<String, Object> newEntry = new LinkedHashMap<>();
        newEntry.put("requestKey", requestKey);
        newEntry.put("expectedTotal", expectedTotal);
        newEntry.put("distributedTotal", nextTotal);
        newEntry.put("delta", nextTotal - expectedTotal);
        newEntry.put("destination", destination);
        newEntry.put("operator", actor.getUsername());
        newEntry.put("at", DateUtil.format(now));
        logs.add(newEntry);

        String updatedJson = writeDistributionLog(logs);
        if (donations.updateDistributionConditionally(
                record.getId(), clubId, expectedTotal, nextTotal, now, updatedJson) != 1) {
            throw new BizException(ErrorCode.VERSION_CONFLICT, "发放进度并发冲突，请刷新后重试");
        }
        return distributeResult(record.getId(), receivedQty, nextTotal, now);
    }

    @Override
    public DonationVerifyVO verify(String token) {
        String cleanToken = trimToNull(token);
        if (cleanToken == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "验真令牌 token 不能为空");
        }
        Donation record = donations.selectByVerifyToken(cleanToken);
        if (record == null || !Integer.valueOf(AUDIT_PASS).equals(record.getAuditStatus())
                || record.getCertificateNo() == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "验真令牌无效或对应凭证未生效");
        }
        User club = record.getClubId() == null ? null : users.selectById(record.getClubId());
        Item item = record.getItemId() == null ? null : items.selectById(record.getItemId());

        DonationVerifyVO vo = new DonationVerifyVO();
        vo.setCertificateNo(record.getCertificateNo());
        vo.setClubName(displayName(club, "校园公益社团"));
        vo.setItemTitle(item == null || item.getTitle() == null ? "闲置公益物资" : item.getTitle());
        vo.setReceivedQty(record.getReceivedQty());
        vo.setAuditTime(record.getAuditTime());
        return vo;
    }

    @Override
    public byte[] exportLedger(LocalDate startDate, LocalDate endDate, SessionUser actor) {
        if (actor == null || actor.getUserId() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        Long clubScope;
        if (Const.ROLE_CLUB.equals(actor.getRole())) {
            clubScope = actor.getUserId();
        } else if (Const.ROLE_ADMIN.equals(actor.getRole())) {
            clubScope = null;
        } else {
            throw new BizException(ErrorCode.FORBIDDEN, "仅接收社团或管理员可导出捐赠台账");
        }
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "开始日期不能晚于结束日期");
        }
        LocalDateTime start = startDate == null ? null : startDate.atStartOfDay();
        LocalDateTime end = endDate == null ? null : endDate.atTime(LocalTime.MAX);

        List<Donation> list = donations.selectLedgerRows(clubScope, start, end);
        Map<Long, Item> itemCache = new HashMap<>();
        Map<Long, User> userCache = new HashMap<>();
        List<String> headers = List.of("凭证编号", "接收社团", "捐赠物品", "申报数量", "核验实收", "累计发放", "余量", "审核时间", "最近发放时间");
        List<List<String>> rows = new ArrayList<>();
        if (list != null) {
            for (Donation d : list) {
                Item item = resolveItem(d.getItemId(), itemCache);
                User club = resolveUser(d.getClubId(), userCache);
                int received = d.getReceivedQty() == null ? 0 : d.getReceivedQty();
                int dist = d.getDistributedQty() == null ? 0 : d.getDistributedQty();
                rows.add(List.of(
                        safeStr(d.getCertificateNo()),
                        displayName(club, "公益社团"),
                        item == null ? "-" : safeStr(item.getTitle()),
                        String.valueOf(d.getDeclaredQty() == null ? 1 : d.getDeclaredQty()),
                        String.valueOf(received),
                        String.valueOf(dist),
                        String.valueOf(Math.max(0, received - dist)),
                        safeStr(DateUtil.format(d.getAuditTime())),
                        safeStr(DateUtil.format(d.getDistributedAt()))
                ));
            }
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            ExcelUtil.writeXlsx("捐赠发放台账", headers, rows, baos);
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.DEPENDENCY_UNAVAILABLE, "导出捐赠台账失败: " + ex.getMessage());
        }
    }

    @Override
    public List<ClubOptionVO> clubs() {
        List<User> list = users.selectActiveClubs();
        if (list == null) {
            return List.of();
        }
        return list.stream()
                .map(u -> new ClubOptionVO(u.getId(), displayName(u, "公益社团"), u.getCampus()))
                .toList();
    }

    // ------------------------------------------------------------------ 内部工具

    private Donation requireDonation(Long donationId) {
        if (donationId == null) {
            throw new BizException(ErrorCode.PARAM_ERROR, "捐赠单编号不能为空");
        }
        Donation record = donations.selectById(donationId);
        if (record == null) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "捐赠记录不存在");
        }
        return record;
    }

    private Item resolveItem(Long itemId, Map<Long, Item> cache) {
        if (itemId == null) {
            return null;
        }
        if (cache.containsKey(itemId)) {
            return cache.get(itemId);
        }
        Item item = items.selectById(itemId);
        cache.put(itemId, item);
        return item;
    }

    private User resolveUser(Long userId, Map<Long, User> cache) {
        if (userId == null) {
            return null;
        }
        if (cache.containsKey(userId)) {
            return cache.get(userId);
        }
        User user = users.selectById(userId);
        cache.put(userId, user);
        return user;
    }

    private DonationSummaryVO toSummary(Donation record, Item item, User club) {
        DonationSummaryVO vo = new DonationSummaryVO();
        vo.setDonationId(record.getId());
        vo.setItemId(record.getItemId());
        vo.setItemTitle(item == null ? null : item.getTitle());
        vo.setDonorId(record.getDonorId());
        vo.setClubId(record.getClubId());
        vo.setClubName(displayName(club, null));
        vo.setAuditStatus(record.getAuditStatus());
        vo.setDeclaredQty(record.getDeclaredQty());
        vo.setReceivedQty(record.getReceivedQty());
        vo.setDistributedQty(record.getDistributedQty());
        vo.setCertificateNo(record.getCertificateNo());
        vo.setVerifyToken(record.getVerifyToken());
        vo.setAuditRemark(record.getAuditRemark());
        vo.setAuditTime(record.getAuditTime());
        vo.setDistributedAt(record.getDistributedAt());
        vo.setCreateTime(record.getCreateTime());
        return vo;
    }

    private static DonationDistributeResultVO distributeResult(Long donationId, int receivedQty,
                                                               int distributedQty, LocalDateTime at) {
        DonationDistributeResultVO vo = new DonationDistributeResultVO();
        vo.setDonationId(donationId);
        vo.setReceivedQty(receivedQty);
        vo.setDistributedQty(distributedQty);
        vo.setRemainingQty(Math.max(0, receivedQty - distributedQty));
        vo.setDistributedAt(at);
        return vo;
    }

    private List<Map<String, Object>> parseDistributionLog(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<Map<String, Object>> parsed = objectMapper.readValue(json, LOG_LIST_TYPE);
            return parsed == null ? new ArrayList<>() : new ArrayList<>(parsed);
        } catch (IOException ex) {
            return new ArrayList<>();
        }
    }

    private String writeDistributionLog(List<Map<String, Object>> logs) {
        try {
            return objectMapper.writeValueAsString(logs);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "序列化发放日志失败");
        }
    }

    private static int toInt(Object val, int fallback) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        return fallback;
    }

    private static String maskDonorName(User donor) {
        if (donor == null) {
            return "校园捐赠者";
        }
        String raw = donor.getRealName();
        if (raw == null || raw.isBlank()) {
            return "校园捐赠者";
        }
        String trimmed = raw.trim();
        return trimmed.substring(0, 1) + "**";
    }

    private static String displayName(User user, String fallback) {
        if (user == null) {
            return fallback;
        }
        if (user.getRealName() != null && !user.getRealName().isBlank()) {
            return user.getRealName();
        }
        return user.getUsername() == null || user.getUsername().isBlank() ? fallback : user.getUsername();
    }

    private static String safeStr(String s) {
        return s == null ? "" : s;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
