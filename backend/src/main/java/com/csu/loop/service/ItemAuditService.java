package com.csu.loop.service;

import com.csu.loop.dto.ItemAuditRequest;
import com.csu.loop.dto.PageQuery;
import com.csu.loop.entity.Item;
import com.csu.loop.entity.Notify;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.ItemAuditMapper;
import com.csu.loop.mapper.NotifyMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.PendingItemVO;
import com.csu.loop.vo.SessionUser;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ItemAuditService {
    private static final int ON_SHELF = 1;
    private static final int OFF_SHELF = 4;

    private final ItemAuditMapper items;
    private final NotifyMapper notifications;
    private final CreditService credit;

    public ItemAuditService(ItemAuditMapper items, NotifyMapper notifications, CreditService credit) {
        this.items = items;
        this.notifications = notifications;
        this.credit = credit;
    }

    public PageResult<PendingItemVO> listPending(SessionUser admin, PageQuery query, String campus) {
        PermissionUtil.checkRole(admin, Const.ROLE_ADMIN);
        String campusFilter = campus == null ? null : campus.strip();
        if (campusFilter != null && campusFilter.length() > 30) {
            throw new BizException(ErrorCode.PARAM_ERROR, "校区名称过长");
        }
        try (Page<Item> page = PageHelper.startPage(query.getNormalizedPage(), query.getNormalizedPageSize())
                .doSelectPage(() -> items.listPending(campusFilter))) {
            List<PendingItemVO> entries = page.stream().map(PendingItemVO::from).toList();
            return new PageResult<>(entries, page.getTotal(), page.getPages(), page.getPageNum(), page.getPageSize());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public BatchResult decide(SessionUser admin, ItemAuditRequest decision) {
        PermissionUtil.checkRole(admin, Const.ROLE_ADMIN);
        String reason = decision.reason() == null ? "" : decision.reason().strip();
        if (!decision.pass() && reason.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "请填写驳回原因");
        }
        List<Long> ids = decision.itemIds();
        List<Long> lockOrder = ids.stream().distinct().sorted().toList();
        if (lockOrder.size() != ids.size()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "同一物品只能选择一次");
        }

        int status = decision.pass() ? ON_SHELF : OFF_SHELF;
        for (Long id : lockOrder) {
            if (items.decidePending(id, status) != 1) {
                throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "队列状态已变化，请刷新后重试");
            }
        }
        for (Item item : items.listDecided(lockOrder)) {
            if (decision.pass()) {
                credit.change(item.getOwnerId(), "publish", item.getId(), "publish:" + item.getId());
            }
            notifyOwner(admin, item, decision.pass(), reason);
        }
        return new BatchResult(ids.size(), List.copyOf(ids));
    }

    private void notifyOwner(SessionUser admin, Item item, boolean pass, String reason) {
        Notify notice = new Notify();
        notice.setUserId(item.getOwnerId());
        notice.setSenderId(admin.getUserId());
        notice.setRefId(item.getId());
        notice.setNotifyType("audit");
        notice.setIsRead(0);
        notice.setTitle(pass ? "物品审核通过" : "物品审核驳回");
        String subject = "「" + item.getTitle() + "」";
        notice.setContent(pass ? subject + "已上架。" : subject + "未通过审核。原因：" + reason);
        notifications.insert(notice);
    }

    public record BatchResult(int updated, List<Long> itemIds) {}
}
