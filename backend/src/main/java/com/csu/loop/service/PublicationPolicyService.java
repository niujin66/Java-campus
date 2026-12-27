package com.csu.loop.service;

import com.csu.loop.config.CreditRuleConfig;
import com.csu.loop.dto.CreditModerationRequests.Dictionary;
import com.csu.loop.entity.Category;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.mapper.CategoryMapper;
import com.csu.loop.mapper.CreditModerationMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.vo.CreditModerationViews.CategoryList;
import com.csu.loop.vo.CreditModerationViews.CategoryUpdated;
import com.csu.loop.vo.CreditModerationViews.CategoryView;
import com.csu.loop.vo.CreditModerationViews.PublicationPolicy;
import com.csu.loop.vo.SessionUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PublicationPolicyService {
    private final CreditModerationMapper data;
    private final CategoryMapper categories;
    private final UserMapper users;

    public PublicationPolicyService(CreditModerationMapper data, CategoryMapper categories, UserMapper users) {
        this.data = data;
        this.categories = categories;
        this.users = users;
    }

    /** B03 上传前快速检查，写入时在物品事务内重新锁定账号后再读取管理员处置。 */
    public void requireItemPublisher(Long userId) {
        Integer score = users.selectCreditScoreById(userId);
        if (score == null) {
            throw new BizException(ErrorCode.FORBIDDEN, "当前账号没有发布权限");
        }
        requireNoPublishRestriction(userId);
        if (score < CreditRuleConfig.PUBLISH_LIMIT_THRESHOLD) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED,
                    "诚信分低于 " + CreditRuleConfig.PUBLISH_LIMIT_THRESHOLD + " 分，暂不能发布闲置");
        }
    }

    private void requireNoPublishRestriction(Long userId) {
        if (users.hasPublishRestriction(userId)) {
            throw new BizException(ErrorCode.FORBIDDEN, "管理员已限制该账号发布物品");
        }
    }

    public PublicationPolicy policy(SessionUser actor, Integer score) {
        int balance = score == null ? 100 : score;
        boolean restricted = users.hasPublishRestriction(actor.getUserId());
        boolean canPublish = Const.ROLE_STUDENT.equals(actor.getRole()) && Integer.valueOf(1).equals(actor.getAuthStatus())
                && balance >= CreditRuleConfig.PUBLISH_LIMIT_THRESHOLD && !restricted;
        List<Category> all = data.listCategories();
        Map<Long, Category> index = index(all);
        var available = all.stream().filter(category -> visible(category.getId(), index))
                .map(CategoryView::from).toList();
        return new PublicationPolicy(balance, canPublish, balance < CreditRuleConfig.OBSERVE_THRESHOLD,
                restricted, available);
    }

    /** Call from the publication transaction before saving a draft or batch. */
    @Transactional(rollbackFor = Exception.class)
    public void requirePublishable(SessionUser student, List<Long> categoryIds) {
        Integer score = data.lockCreditAccount(student.getUserId());
        if (!Const.ROLE_STUDENT.equals(student.getRole()) || !Integer.valueOf(1).equals(student.getAuthStatus())
                || score == null || score < CreditRuleConfig.PUBLISH_LIMIT_THRESHOLD) {
            throw new BizException(ErrorCode.FORBIDDEN, "当前账号没有发布权限");
        }
        requireNoPublishRestriction(student.getUserId());
        Map<Long, Category> index = index(data.lockCategories());
        if (categoryIds.stream().anyMatch(id -> !visible(id, index))) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "发布分类已隐藏或不存在");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Object dictionary(SessionUser admin, String type, Dictionary request) {
        PermissionUtil.checkRole(admin, Const.ROLE_ADMIN);
        if (!"category".equals(type)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "当前字典仅支持物品分类");
        }
        if ("list".equals(request.action())) {
            return new CategoryList(data.listCategories().stream().map(CategoryView::from).toList());
        }
        if (!"hide".equals(request.action()) && !"upsert".equals(request.action())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "未知字典操作");
        }
        Map<Long, Category> index = index(data.lockCategories());
        if (request.id() != null && !index.containsKey(request.id())) {
            throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "找不到该分类");
        }
        if ("hide".equals(request.action())) {
            if (request.id() == null) throw new BizException(ErrorCode.PARAM_ERROR, "请选择要隐藏的分类");
            data.hideCategory(request.id());
            return new CategoryUpdated(request.id(), 0);
        }
        if (request.name() == null || request.name().isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "请填写分类名称");
        }
        long parent = request.parentId() == null ? 0L : request.parentId();
        var visited = new HashSet<Long>();
        if (request.id() != null) visited.add(request.id());
        for (Long id = parent; id != null && id != 0L; ) {
            Category ancestor = index.get(id);
            if (ancestor == null || !visited.add(id) || !Integer.valueOf(1).equals(ancestor.getIsShow())) {
                throw new BizException(ErrorCode.STATUS_NOT_ALLOWED, "上级分类不可用或形成循环");
            }
            id = ancestor.getParentId();
        }
        var saved = new Category();
        saved.setId(request.id());
        saved.setCategoryName(request.name().strip());
        saved.setParentId(parent);
        saved.setSortNo(request.sortNo() == null ? 0 : request.sortNo());
        saved.setIsShow(1);
        if (saved.getId() == null) {
            categories.insert(saved);
        } else {
            data.saveCategory(saved);
        }
        return new CategoryUpdated(saved.getId(), 1);
    }

    private static boolean visible(Long id, Map<Long, Category> index) {
        if (id == null || id <= 0) return false;
        var visited = new HashSet<Long>();
        while (id != null && id != 0L) {
            Category category = index.get(id);
            if (category == null || !visited.add(id) || !Integer.valueOf(1).equals(category.getIsShow())) {
                return false;
            }
            id = category.getParentId();
        }
        return true;
    }

    private static Map<Long, Category> index(List<Category> all) {
        return all.stream().collect(Collectors.toMap(Category::getId, Function.identity()));
    }
}
