package com.csu.loop;

import com.csu.loop.entity.StatDaily;
import com.csu.loop.entity.User;
import com.csu.loop.mapper.StatsMapper;
import com.csu.loop.mapper.UserMapper;
import com.csu.loop.util.Const;
import com.csu.loop.vo.SessionUser;
import com.csu.loop.vo.StatsViews.CategoryStat;
import com.csu.loop.vo.StatsViews.ClubDonationStat;
import com.csu.loop.vo.StatsViews.DonationTotals;
import com.csu.loop.vo.StatsViews.FunnelCounts;
import com.csu.loop.vo.StatsViews.TradeModeStat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 页面 16 统计看板接口测试（B35、B36、B37、X05 与校区/分类/捐赠/流转方式下钻）。
 *
 * <p>覆盖：管理员权限边界、日期/校区参数校验、总览求和、趋势补 0、漏斗单调封顶、
 * CSV UTF-8 BOM 与页面同口径、数据源异常映射 3002。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class StatsApiTest {

    private static final LocalDate START = LocalDate.of(2026, 12, 20);
    private static final LocalDate END = LocalDate.of(2026, 12, 22);
    private static final LocalDateTime START_AT = START.atStartOfDay();
    private static final LocalDateTime END_AT = END.plusDays(1).atStartOfDay();

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserMapper users;

    @MockitoBean
    private StatsMapper stats;

    @Test
    void overviewSumsStatDailyAndReportsLatestPreaggregateUpdateTime() throws Exception {
        var admin = session(1L, "admin");
        when(stats.selectDaily(START, END, "新校区")).thenReturn(List.of(
                stat("2026-12-20", "新校区", 4, 2, 1, 0, "2026-12-26T01:00:00"),
                stat("2026-12-22", "新校区", 1, 1, 0, 1, "2026-12-26T01:05:00")));

        mvc.perform(get("/api/admin/stats/overview").session(admin)
                        .param("startDate", "2026-12-20")
                        .param("endDate", "2026-12-22")
                        .param("campus", " 新校区 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.itemCount").value(5))
                .andExpect(jsonPath("$.data.completedOrderCount").value(3))
                .andExpect(jsonPath("$.data.donationCount").value(1))
                .andExpect(jsonPath("$.data.breachCount").value(1))
                .andExpect(jsonPath("$.data.updatedAt").exists());

        verify(stats).selectDaily(START, END, "新校区");
        verify(stats, never()).countItemsByCampus(any(), any());
        verify(stats, never()).funnelCounts(any(), any(), any());
    }

    @Test
    void emptyOverviewReturnsZerosAndNoUpdatedTime() throws Exception {
        var admin = session(1L, "admin");
        when(stats.selectDaily(START, END, null)).thenReturn(List.of());

        mvc.perform(get("/api/admin/stats/overview").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemCount").value(0))
                .andExpect(jsonPath("$.data.completedOrderCount").value(0))
                .andExpect(jsonPath("$.data.donationCount").value(0))
                .andExpect(jsonPath("$.data.breachCount").value(0))
                .andExpect(jsonPath("$.data.updatedAt").value(nullValue()));
    }

    @Test
    void trendFillsMissingDaysWithZeroAndKeepsAscendingOrder() throws Exception {
        var admin = session(1L, "admin");
        when(stats.selectDaily(START, END, null)).thenReturn(List.of(
                stat("2026-12-20", "新校区", 1, 0, 0, 0, "2026-12-26T01:00:00"),
                stat("2026-12-20", "校本部", 2, 1, 0, 0, "2026-12-26T01:00:00"),
                stat("2026-12-22", "新校区", 0, 0, 1, 0, "2026-12-26T01:00:00")));

        mvc.perform(get("/api/admin/stats/trend").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.points.length()").value(3))
                .andExpect(jsonPath("$.data.points[0].date").value("2026-12-20"))
                .andExpect(jsonPath("$.data.points[0].itemCount").value(3))
                .andExpect(jsonPath("$.data.points[0].completedOrderCount").value(1))
                .andExpect(jsonPath("$.data.points[1].date").value("2026-12-21"))
                .andExpect(jsonPath("$.data.points[1].itemCount").value(0))
                .andExpect(jsonPath("$.data.points[1].donationCount").value(0))
                .andExpect(jsonPath("$.data.points[2].date").value("2026-12-22"))
                .andExpect(jsonPath("$.data.points[2].donationCount").value(1));
    }

    @Test
    void funnelNeverIncreasesBetweenStages() throws Exception {
        var admin = session(1L, "admin");
        // 故意返回逆序数据，验证服务层对展示口径的封顶保护；真实 SQL 也以嵌套条件保证包含关系。
        when(stats.funnelCounts(START_AT, END_AT, "新校区")).thenReturn(new FunnelCounts(10, 6, 8, 3));

        mvc.perform(get("/api/admin/stats/funnel").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22")
                        .param("campus", "新校区"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps.length()").value(4))
                .andExpect(jsonPath("$.data.steps[0].name").value("审核上架"))
                .andExpect(jsonPath("$.data.steps[0].count").value(10))
                .andExpect(jsonPath("$.data.steps[1].name").value("收到意向/下单"))
                .andExpect(jsonPath("$.data.steps[1].count").value(6))
                .andExpect(jsonPath("$.data.steps[2].name").value("预约面交"))
                .andExpect(jsonPath("$.data.steps[2].count").value(6))
                .andExpect(jsonPath("$.data.steps[3].name").value("核销完成"))
                .andExpect(jsonPath("$.data.steps[3].count").value(3));
    }

    @Test
    void campusCategoryDonationAndTradeModeAggregatesAreExposed() throws Exception {
        var admin = session(1L, "admin");
        when(stats.selectDaily(START, END, null)).thenReturn(List.of(
                stat("2026-12-20", "新校区", 4, 2, 1, 0, "2026-12-26T01:00:00"),
                stat("2026-12-21", "新校区", 4, 2, 1, 0, "2026-12-26T01:00:00"),
                stat("2026-12-20", "本部", 1, 0, 0, 1, "2026-12-26T01:00:00")));
        when(stats.categoryDistribution(START_AT, END_AT, null)).thenReturn(List.of(
                new CategoryStat(1L, "数码电子", 4), new CategoryStat(2L, "教材资料", 0)));
        when(stats.approvedDonationTotals(START_AT, END_AT, null)).thenReturn(new DonationTotals(3, 9, 5));
        when(stats.countPendingDonations(START_AT, END_AT, null)).thenReturn(2L);
        when(stats.countRejectedDonations(START_AT, END_AT, null)).thenReturn(1L);
        when(stats.donationByClub(START_AT, END_AT, null)).thenReturn(List.of(
                new ClubDonationStat(2L, "中南大学爱心社", 2, 6, 4)));
        when(stats.tradeModeDistribution(START_AT, END_AT, null)).thenReturn(List.of(
                new TradeModeStat("goods", 5), new TradeModeStat("cash", 2),
                new TradeModeStat("skill", 1)));

        mvc.perform(get("/api/admin/stats/campus").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.campuses.length()").value(2))
                .andExpect(jsonPath("$.data.campuses[0].campus").value("新校区"))
                .andExpect(jsonPath("$.data.campuses[0].itemCount").value(8))
                .andExpect(jsonPath("$.data.campuses[1].campus").value("本部"))
                .andExpect(jsonPath("$.data.campuses[1].breachCount").value(1));

        mvc.perform(get("/api/admin/stats/category").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.categories.length()").value(2))
                .andExpect(jsonPath("$.data.categories[0].categoryName").value("数码电子"))
                .andExpect(jsonPath("$.data.categories[0].itemCount").value(4));

        mvc.perform(get("/api/admin/stats/donation").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.approvedCount").value(3))
                .andExpect(jsonPath("$.data.receivedQty").value(9))
                .andExpect(jsonPath("$.data.distributedQty").value(5))
                .andExpect(jsonPath("$.data.pendingCount").value(2))
                .andExpect(jsonPath("$.data.rejectedCount").value(1))
                .andExpect(jsonPath("$.data.clubs[0].clubName").value("中南大学爱心社"));

        mvc.perform(get("/api/admin/stats/trade-mode").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modes.length()").value(3))
                .andExpect(jsonPath("$.data.modes[0].settlement").value("goods"))
                .andExpect(jsonPath("$.data.modes[0].orderCount").value(5))
                .andExpect(jsonPath("$.data.modes[1].settlement").value("cash"))
                .andExpect(jsonPath("$.data.modes[2].settlement").value("skill"));
    }

    @Test
    void exportCsvHasBomAndMatchesTrendAndOverview() throws Exception {
        var admin = session(1L, "admin");
        when(stats.selectDaily(START, END, "新校区")).thenReturn(List.of(
                stat("2026-12-20", "新校区", 4, 2, 1, 0, "2026-12-26T01:00:00"),
                stat("2026-12-22", "新校区", 1, 1, 0, 1, "2026-12-26T01:05:00")));

        MvcResult result = mvc.perform(get("/api/admin/stats/export").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22")
                        .param("campus", "新校区"))
                .andExpect(status().isOk())
                .andReturn();

        assertEquals("text/csv;charset=UTF-8", result.getResponse().getContentType());
        assertTrue(result.getResponse().getHeader("Content-Disposition")
                .contains("stats-2026-12-20_2026-12-22.csv"));
        byte[] body = result.getResponse().getContentAsByteArray();
        assertEquals((byte) 0xEF, body[0]);
        assertEquals((byte) 0xBB, body[1]);
        assertEquals((byte) 0xBF, body[2]);
        String csv = new String(body, 3, body.length - 3, StandardCharsets.UTF_8);
        assertTrue(csv.contains("\"日期\",\"校区\",\"新增物品数\",\"完成交接数\",\"实收捐赠数\",\"违约单数\""), csv);
        assertTrue(csv.contains("\"2026-12-20\",\"新校区\",\"4\",\"2\",\"1\",\"0\""), csv);
        assertTrue(csv.contains("\"2026-12-21\",\"新校区\",\"0\",\"0\",\"0\",\"0\""), csv);
        assertTrue(csv.contains("\"合计\",\"新校区\",\"5\",\"3\",\"1\",\"1\""), csv);
    }

    @Test
    void adminOnlyAndDateValidationProtectEveryStatsEndpoint() throws Exception {
        var admin = session(1L, "admin");
        var student = session(5L, "student");

        String[] endpoints = {"/overview", "/trend", "/funnel", "/campus", "/category", "/donation",
                "/trade-mode", "/export"};
        for (String endpoint : endpoints) {
            mvc.perform(get("/api/admin/stats" + endpoint)).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/admin/stats" + endpoint).session(student)
                            .param("startDate", "2026-12-20").param("endDate", "2026-12-22"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(1003));
        }

        mvc.perform(get("/api/admin/stats/overview").session(admin)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
        mvc.perform(get("/api/admin/stats/overview").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026/12/22"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        mvc.perform(get("/api/admin/stats/overview").session(admin)
                        .param("startDate", "2026-12-23").param("endDate", "2026-12-22"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        mvc.perform(get("/api/admin/stats/overview").session(admin)
                        .param("startDate", "1900-01-01").param("endDate", "2026-12-22"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        mvc.perform(get("/api/admin/stats/export").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22")
                        .param("format", "xlsx"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
        mvc.perform(get("/api/admin/stats/overview").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22")
                        .param("campus", "x".repeat(31)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void dataSourceFailureMapsToDependencyUnavailable3002() throws Exception {
        var admin = session(1L, "admin");
        when(stats.selectDaily(any(), any(), any()))
                .thenThrow(new DataAccessResourceFailureException("database down"));

        mvc.perform(get("/api/admin/stats/overview").session(admin)
                        .param("startDate", "2026-12-20").param("endDate", "2026-12-22"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(3002));
    }

    private static StatDaily stat(String date, String campus, int items, int completed,
                                  int donations, int breaches, String updatedAt) {
        StatDaily row = new StatDaily();
        row.setStatDate(LocalDate.parse(date));
        row.setCampus(campus);
        row.setItemCount(items);
        row.setCompletedOrderCount(completed);
        row.setDonationCount(donations);
        row.setBreachCount(breaches);
        row.setUpdateTime(LocalDateTime.parse(updatedAt));
        return row;
    }

    private MockHttpSession session(Long id, String role) {
        User account = new User();
        account.setId(id);
        account.setUsername(role);
        account.setRole(role);
        account.setStatus(1);
        account.setAuthStatus(1);
        when(users.selectAuthStateById(id)).thenReturn(account);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(Const.SESSION_USER, new SessionUser(id, role, null, role, null, 1, 1));
        session.setAttribute(Const.SESSION_CSRF, "test");
        return session;
    }
}
