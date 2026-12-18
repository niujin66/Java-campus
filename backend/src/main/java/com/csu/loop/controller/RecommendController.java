package com.csu.loop.controller;

import com.csu.loop.service.RecommendService;
import com.csu.loop.util.Const;
import com.csu.loop.util.Result;
import com.csu.loop.vo.RecommendResultVO;
import com.csu.loop.vo.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * B26 首页推荐接口：{@code GET /api/item/recommend?campus=新校区}。
 *
 * <p>公开只读接口，不注入 Mapper。未登录时 {@code viewer=null}，仍可按校区读取
 * hot / MySQL 兜底；已登录时由 Service 使用会话 userId 读取个性化标签与推荐缓存。
 * 参数声明为非必填，仅为让缺参走 Service 的 1001，而不是全局 500。
 */
@RestController
@RequestMapping("/api/item")
public class RecommendController {

    private final RecommendService recommendService;

    public RecommendController(RecommendService recommendService) {
        this.recommendService = recommendService;
    }

    @GetMapping("/recommend")
    public Result<RecommendResultVO> recommend(
            @RequestParam(value = "campus", required = false) String campus,
            HttpServletRequest request) {
        // 公开只读接口：用 getSession(false)，不为匿名推荐请求额外创建会话。
        HttpSession session = request.getSession(false);
        return Result.ok(recommendService.recommend(currentUserOrNull(session), campus));
    }

    /** 公开接口不能抛 1002，未登录时以 null 主体进入热门路径。 */
    private static SessionUser currentUserOrNull(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object principal = session.getAttribute(Const.SESSION_USER);
        return principal instanceof SessionUser user ? user : null;
    }
}
