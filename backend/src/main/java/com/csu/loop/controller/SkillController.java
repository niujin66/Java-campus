package com.csu.loop.controller;

import com.csu.loop.dto.PageQuery;
import com.csu.loop.dto.skill.SkillInviteDTO;
import com.csu.loop.dto.skill.SkillInviteRespondDTO;
import com.csu.loop.dto.skill.SkillPublishDTO;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.service.SkillService;
import com.csu.loop.util.Result;
import com.csu.loop.vo.PageResult;
import com.csu.loop.vo.SkillDetailVO;
import com.csu.loop.vo.SkillInviteResultVO;
import com.csu.loop.vo.SkillPublishResultVO;
import com.csu.loop.vo.SkillSummaryVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 技能交换板块 HTTP 层（B14～B17、X16）
 */
@RestController
@RequestMapping("/api")
public class SkillController {

    private final SkillService skills;

    public SkillController(SkillService skills) {
        this.skills = skills;
    }

    /** B14 发布技能（学生，同方向有效上限 3 条） */
    @PostMapping("/skill/publish")
    public Result<SkillPublishResultVO> publish(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                                @Valid @RequestBody SkillPublishDTO request) {
        return Result.ok(skills.publish(request, account.principal()));
    }

    /** B15 技能公开分页列表（免登录放行） */
    @GetMapping("/skill/list")
    public Result<PageResult<SkillSummaryVO>> list(PageQuery query,
                                                   @RequestParam(name = "keyword", required = false) String keyword,
                                                   @RequestParam(name = "skillType", required = false) Integer skillType) {
        return Result.ok(skills.list(keyword, skillType, query));
    }

    /** B16 技能详情（含供需互补分析） */
    @GetMapping("/skill/detail")
    public Result<SkillDetailVO> detail(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                        @RequestParam(name = "skillId", required = false) Long skillId) {
        return Result.ok(skills.detail(skillId, account.principal()));
    }

    /** B17 发起技能互换邀约 */
    @PostMapping("/skill/invite")
    public Result<SkillInviteResultVO> invite(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                              @Valid @RequestBody SkillInviteDTO request) {
        return Result.ok(skills.invite(request, account.principal()));
    }

    /** X16 受邀方答复技能邀约 */
    @PostMapping("/skill/invite/respond")
    public Result<SkillInviteResultVO> respond(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                               @Valid @RequestBody SkillInviteRespondDTO request) {
        return Result.ok(skills.respondInvite(request, account.principal()));
    }

    /** 查询本人有效技能与配额 */
    @GetMapping("/skill/my")
    public Result<List<SkillSummaryVO>> my(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account) {
        return Result.ok(skills.mySkills(account.principal()));
    }
}
