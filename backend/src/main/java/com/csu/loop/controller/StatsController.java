package com.csu.loop.controller;

import com.csu.loop.exception.BizException;
import com.csu.loop.exception.ErrorCode;
import com.csu.loop.service.LoginService;
import com.csu.loop.service.LoginService.AuthenticatedAccount;
import com.csu.loop.service.StatsService;
import com.csu.loop.util.Const;
import com.csu.loop.util.PermissionUtil;
import com.csu.loop.util.Result;
import com.csu.loop.vo.StatsViews.CampusStats;
import com.csu.loop.vo.StatsViews.CategoryStats;
import com.csu.loop.vo.StatsViews.DonationStats;
import com.csu.loop.vo.StatsViews.Funnel;
import com.csu.loop.vo.StatsViews.Overview;
import com.csu.loop.vo.StatsViews.TradeModeStats;
import com.csu.loop.vo.StatsViews.Trend;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * 页面 16「统计分析与数据看板」接口。
 *
 * <p>契约接口：B35 总览、B36 趋势、B37 漏斗、X05 CSV 导出；
 * 为支撑 16 页面展示，增补校区/分类/捐赠/流转方式四个只读下钻接口，
 * 参数与权限口径与 B35~B37 完全一致（管理员 + startDate ≤ endDate）。</p>
 *
 * <p>所有接口先校验 admin 角色，再解析日期；失败统一抛
 * {@link BizException}，由全局异常处理器返回 {@code Result}。</p>
 */
@RestController
@RequestMapping("/api/admin/stats")
public class StatsController {

    private static final String CSV_CONTENT_TYPE = "text/csv;charset=UTF-8";

    private final StatsService stats;

    public StatsController(StatsService stats) {
        this.stats = stats;
    }

    /** B35 总览指标。 */
    @GetMapping("/overview")
    public Result<Overview> overview(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                     @RequestParam(value = "startDate", required = false) String startDate,
                                     @RequestParam(value = "endDate", required = false) String endDate,
                                     @RequestParam(value = "campus", required = false) String campus,
                                     HttpServletResponse response) {
        requireAdmin(account);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(stats.overview(parseDate(startDate, "开始日期"), parseDate(endDate, "结束日期"), campus));
    }

    /** B36 趋势数据（缺失日期补 0）。 */
    @GetMapping("/trend")
    public Result<Trend> trend(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                               @RequestParam(value = "startDate", required = false) String startDate,
                               @RequestParam(value = "endDate", required = false) String endDate,
                               @RequestParam(value = "campus", required = false) String campus,
                               HttpServletResponse response) {
        requireAdmin(account);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(stats.trend(parseDate(startDate, "开始日期"), parseDate(endDate, "结束日期"), campus));
    }

    /** B37 转化漏斗（固定当期发布物品集）。 */
    @GetMapping("/funnel")
    public Result<Funnel> funnel(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                 @RequestParam(value = "startDate", required = false) String startDate,
                                 @RequestParam(value = "endDate", required = false) String endDate,
                                 @RequestParam(value = "campus", required = false) String campus,
                                 HttpServletResponse response) {
        requireAdmin(account);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(stats.funnel(parseDate(startDate, "开始日期"), parseDate(endDate, "结束日期"), campus));
    }

    /** 校区对比（只读 stat_daily）。 */
    @GetMapping("/campus")
    public Result<CampusStats> campus(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                      @RequestParam(value = "startDate", required = false) String startDate,
                                      @RequestParam(value = "endDate", required = false) String endDate,
                                      @RequestParam(value = "campus", required = false) String campus,
                                      HttpServletResponse response) {
        requireAdmin(account);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(stats.campusStats(parseDate(startDate, "开始日期"), parseDate(endDate, "结束日期"), campus));
    }

    /** 8 大一级分类分布。 */
    @GetMapping("/category")
    public Result<CategoryStats> category(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                          @RequestParam(value = "startDate", required = false) String startDate,
                                          @RequestParam(value = "endDate", required = false) String endDate,
                                          @RequestParam(value = "campus", required = false) String campus,
                                          HttpServletResponse response) {
        requireAdmin(account);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(stats.categoryStats(parseDate(startDate, "开始日期"), parseDate(endDate, "结束日期"), campus));
    }

    /** 捐赠统计（实收/发放/待审/驳回与社团拆解）。 */
    @GetMapping("/donation")
    public Result<DonationStats> donation(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                          @RequestParam(value = "startDate", required = false) String startDate,
                                          @RequestParam(value = "endDate", required = false) String endDate,
                                          @RequestParam(value = "campus", required = false) String campus,
                                          HttpServletResponse response) {
        requireAdmin(account);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(stats.donationStats(parseDate(startDate, "开始日期"), parseDate(endDate, "结束日期"), campus));
    }

    /** 流转方式构成（goods/cash/skill）。 */
    @GetMapping("/trade-mode")
    public Result<TradeModeStats> tradeMode(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                                            @RequestParam(value = "startDate", required = false) String startDate,
                                            @RequestParam(value = "endDate", required = false) String endDate,
                                            @RequestParam(value = "campus", required = false) String campus,
                                            HttpServletResponse response) {
        requireAdmin(account);
        response.setHeader("Cache-Control", "no-store");
        return Result.ok(stats.tradeModeStats(parseDate(startDate, "开始日期"), parseDate(endDate, "结束日期"), campus));
    }

    /**
     * X05 导出报表：成功直接返回 UTF-8(BOM) CSV；失败返回标准 Result JSON。
     * 先完整生成字节再写响应头，避免写一半失败时污染下载文件。
     */
    @GetMapping("/export")
    public void export(@RequestAttribute(LoginService.REQUEST_ACCOUNT) AuthenticatedAccount account,
                       @RequestParam(value = "startDate", required = false) String startDate,
                       @RequestParam(value = "endDate", required = false) String endDate,
                       @RequestParam(value = "campus", required = false) String campus,
                       @RequestParam(value = "format", required = false) String format,
                       HttpServletResponse response) throws IOException {
        requireAdmin(account);
        if (format != null && !format.isBlank() && !"csv".equalsIgnoreCase(format.strip())) {
            throw new BizException(ErrorCode.PARAM_ERROR, "仅支持导出 CSV 报表");
        }
        LocalDate start = parseDate(startDate, "开始日期");
        LocalDate end = parseDate(endDate, "结束日期");
        byte[] csv = stats.exportCsv(start, end, campus);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(CSV_CONTENT_TYPE);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"stats-" + start + "_" + end + ".csv\"");
        response.setContentLength(csv.length);
        response.getOutputStream().write(csv);
        response.flushBuffer();
    }

    private static void requireAdmin(AuthenticatedAccount account) {
        if (account == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        PermissionUtil.checkRole(account.principal(), Const.ROLE_ADMIN);
    }

    private static LocalDate parseDate(String text, String label) {
        if (text == null || text.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + "不能为空");
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException ex) {
            throw new BizException(ErrorCode.PARAM_ERROR, label + "格式应为 yyyy-MM-dd");
        }
    }
}
