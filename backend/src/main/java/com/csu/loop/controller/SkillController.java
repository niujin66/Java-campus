package com.csu.loop.controller;

import com.csu.loop.dto.SkillCloseDTO;
import com.csu.loop.dto.SkillDTO;
import com.csu.loop.dto.SkillInviteDTO;
import com.csu.loop.dto.SkillInviteRespondDTO;
import com.csu.loop.dto.SkillQuery;
import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.SkillService;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.InviteVO;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.SkillDetailVO;
import com.csu.loop.vo.SkillQuotaVO;
import com.csu.loop.vo.SkillSummaryVO;
import com.csu.loop.vo.SkillVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 技能交换模块控制器（B14–B17、X16 及模块内关闭/配额查询）。
 */
@RestController
@RequestMapping("/api/skill")
public class SkillController {

    private final SkillService skillService;

    public SkillController(SkillService skillService) {
        this.skillService = skillService;
    }

    /** B14 发布技能 */
    @PostMapping("/publish")
    public Result<SkillVO> publish(@Valid @RequestBody SkillDTO dto, HttpSession session) {
        return skillService.publish(dto, PermissionUtil.requireVerifiedStudent(session));
    }

    /** B15 技能列表（公开，可选按互补过滤） */
    @GetMapping("/list")
    public Result<PageResult<SkillSummaryVO>> list(
            @RequestParam(value = "page", required = false) String page,
            @RequestParam(value = "pageSize", required = false) String pageSize,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "skillType", required = false) String skillType,
            @RequestParam(value = "level", required = false) String level,
            @RequestParam(value = "onlyComplementary", required = false) String onlyComplementary,
            HttpServletRequest request) {
        SkillQuery query = new SkillQuery();
        if (page != null && !page.isBlank()) {
            query.setPage(parseInt(page, "page"));
        }
        if (pageSize != null && !pageSize.isBlank()) {
            query.setPageSize(parseInt(pageSize, "pageSize"));
        }
        query.setKeyword(keyword);
        if (skillType != null && !skillType.isBlank()) {
            query.setSkillType(parseInt(skillType, "skillType"));
        }
        query.setLevel(level);
        if (onlyComplementary != null && !onlyComplementary.isBlank()) {
            query.setOnlyComplementary(parseBoolean(onlyComplementary, "onlyComplementary"));
        }
        return skillService.list(query, optionalUser(request));
    }

    /** B16 技能详情（含互补标记与匹配依据） */
    @GetMapping("/detail")
    public Result<SkillDetailVO> detail(@RequestParam(value = "skillId", required = false) String skillId,
                                        HttpSession session) {
        SessionUser user = PermissionUtil.requireLogin(session);
        if (skillId == null || skillId.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "skillId 不能为空");
        }
        return skillService.detail(parseLong(skillId, "skillId"), user);
    }

    /** B17 发起技能邀约 */
    @PostMapping("/invite")
    public Result<InviteVO> invite(@Valid @RequestBody SkillInviteDTO dto, HttpSession session) {
        return skillService.invite(dto, PermissionUtil.requireVerifiedStudent(session));
    }

    /** X16 答复技能邀约 */
    @PostMapping("/invite/respond")
    public Result<InviteVO> respond(@Valid @RequestBody SkillInviteRespondDTO dto, HttpSession session) {
        return skillService.respondInvite(dto.getNotifyId(), dto.getDecision(),
                PermissionUtil.requireVerifiedStudent(session));
    }

    /** 关闭本人有效技能，释放同方向发布配额 */
    @PostMapping("/close")
    public Result<SkillVO> close(@Valid @RequestBody SkillCloseDTO dto, HttpSession session) {
        return skillService.close(dto.getSkillId(), PermissionUtil.requireVerifiedStudent(session));
    }

    /** 查询当前用户两方向有效技能配额 */
    @GetMapping("/quota")
    public Result<SkillQuotaVO> quota(HttpSession session) {
        return skillService.quota(PermissionUtil.requireVerifiedStudent(session));
    }

    private SessionUser optionalUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        Object attr = session.getAttribute(Const.SESSION_USER);
        if (!(attr instanceof SessionUser)) {
            return null;
        }
        SessionUser user = (SessionUser) attr;
        if (user.getStatus() != null && user.getStatus() == 0) {
            return null;
        }
        return user;
    }

    private Integer parseInt(String text, String label) {
        try {
            return Integer.valueOf(text.trim());
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + " 必须为整数");
        }
    }

    private Long parseLong(String text, String label) {
        try {
            long value = Long.parseLong(text.trim());
            if (value <= 0) {
                throw new BizException(ErrorCode.PARAM_ERROR, label + " 必须为正整数");
            }
            return value;
        } catch (NumberFormatException e) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + " 必须为正整数");
        }
    }

    private Boolean parseBoolean(String text, String label) {
        String t = text.trim();
        if ("true".equalsIgnoreCase(t) || "1".equals(t)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(t) || "0".equals(t)) {
            return Boolean.FALSE;
        }
        throw new BizException(ErrorCode.PARAM_ERROR, label + " 只能为 true 或 false");
    }
}
