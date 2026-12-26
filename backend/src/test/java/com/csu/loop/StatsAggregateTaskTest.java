package com.csu.loop;

import com.csu.loop.entity.StatDaily;
import com.csu.loop.mapper.StatsMapper;
import com.csu.loop.task.StatsAggregateTask;
import com.csu.loop.vo.StatsViews.CampusCount;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * stat_daily 每日 01:00 预聚合任务单元测试：四源合并、时间边界与幂等覆写语义。
 */
class StatsAggregateTaskTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 25);

    @Test
    void mergesFourSourcesPerCampusAndWritesOneOverwriteRowPerCampus() {
        StatsMapper mapper = mock(StatsMapper.class);
        when(mapper.countItemsByCampus(any(), any())).thenReturn(List.of(
                new CampusCount("新校区", 4), new CampusCount("校本部", 1)));
        when(mapper.countCompletedOrdersByCampus(any(), any())).thenReturn(List.of(
                new CampusCount("新校区", 2)));
        when(mapper.countApprovedDonationsByCampus(any(), any())).thenReturn(List.of(
                new CampusCount("校本部", 1)));
        when(mapper.countBreachesByCampus(any(), any())).thenReturn(List.of(
                new CampusCount("新校区", 1)));
        when(mapper.upsertDaily(any())).thenReturn(1);

        StatsAggregateTask task = new StatsAggregateTask(mapper);
        int rows = task.aggregate(DAY);

        assertEquals(2, rows, "两个校区各写一行");
        ArgumentCaptor<StatDaily> captor = ArgumentCaptor.forClass(StatDaily.class);
        verify(mapper, times(2)).upsertDaily(captor.capture());

        Map<String, StatDaily> byCampus = new HashMap<>();
        captor.getAllValues().forEach(row -> byCampus.put(row.getCampus(), row));
        StatDaily xin = byCampus.get("新校区");
        StatDaily main = byCampus.get("校本部");
        assertEquals(DAY, xin.getStatDate());
        assertEquals(4, xin.getItemCount());
        assertEquals(2, xin.getCompletedOrderCount());
        assertEquals(0, xin.getDonationCount());
        assertEquals(1, xin.getBreachCount());
        assertEquals(1, main.getItemCount());
        assertEquals(0, main.getCompletedOrderCount());
        assertEquals(1, main.getDonationCount());
        assertEquals(0, main.getBreachCount());

        LocalDateTime start = DAY.atStartOfDay();
        LocalDateTime end = DAY.plusDays(1).atStartOfDay();
        verify(mapper).countItemsByCampus(start, end);
        verify(mapper).countCompletedOrdersByCampus(start, end);
        verify(mapper).countApprovedDonationsByCampus(start, end);
        verify(mapper).countBreachesByCampus(start, end);
    }

    @Test
    void rerunUsesIdenticalCountsInsteadOfAddingToPreviousDay() {
        StatsMapper mapper = mock(StatsMapper.class);
        when(mapper.countItemsByCampus(any(), any())).thenReturn(List.of(new CampusCount("新校区", 3)));
        when(mapper.countCompletedOrdersByCampus(any(), any())).thenReturn(List.of(new CampusCount("新校区", 1)));
        when(mapper.countApprovedDonationsByCampus(any(), any())).thenReturn(List.of(new CampusCount("新校区", 2)));
        when(mapper.countBreachesByCampus(any(), any())).thenReturn(List.of(new CampusCount("新校区", 0)));
        when(mapper.upsertDaily(any())).thenReturn(1);

        StatsAggregateTask task = new StatsAggregateTask(mapper);
        task.aggregate(DAY);
        task.aggregate(DAY);

        ArgumentCaptor<StatDaily> captor = ArgumentCaptor.forClass(StatDaily.class);
        verify(mapper, times(2)).upsertDaily(captor.capture());
        StatDaily first = captor.getAllValues().get(0);
        StatDaily second = captor.getAllValues().get(1);
        // 任务只计算“本次汇总值”并交给 upsert，不会把已有 stat_daily 读出来做累加。
        assertEquals(first.getItemCount(), second.getItemCount());
        assertEquals(first.getCompletedOrderCount(), second.getCompletedOrderCount());
        assertEquals(first.getDonationCount(), second.getDonationCount());
        assertEquals(first.getBreachCount(), second.getBreachCount());
        assertEquals(3, second.getItemCount());
        assertEquals(1, second.getCompletedOrderCount());
        assertEquals(2, second.getDonationCount());
        assertEquals(0, second.getBreachCount());
    }

    @Test
    void sourceFailureAbortsBeforeAnyStatDailyWrite() {
        StatsMapper mapper = mock(StatsMapper.class);
        when(mapper.countItemsByCampus(any(), any())).thenThrow(new IllegalStateException("db down"));
        StatsAggregateTask task = new StatsAggregateTask(mapper);

        assertThrows(IllegalStateException.class, () -> task.aggregate(DAY));
        verify(mapper, never()).upsertDaily(any());
    }

    @Test
    void noActivityWritesNoRowsAndNullCampusFallsBackToOther() {
        StatsMapper mapper = mock(StatsMapper.class);
        when(mapper.countItemsByCampus(any(), any())).thenReturn(List.of());
        when(mapper.countCompletedOrdersByCampus(any(), any())).thenReturn(List.of());
        when(mapper.countApprovedDonationsByCampus(any(), any())).thenReturn(List.of());
        when(mapper.countBreachesByCampus(any(), any())).thenReturn(List.of());
        when(mapper.upsertDaily(any())).thenReturn(1);

        StatsAggregateTask task = new StatsAggregateTask(mapper);
        assertEquals(0, task.aggregate(DAY));
        verify(mapper, never()).upsertDaily(any());

        when(mapper.countItemsByCampus(any(), any())).thenReturn(List.of(new CampusCount(null, 2)));
        assertEquals(1, task.aggregate(DAY));
        ArgumentCaptor<StatDaily> captor = ArgumentCaptor.forClass(StatDaily.class);
        verify(mapper).upsertDaily(captor.capture());
        assertEquals("其他", captor.getValue().getCampus());
        assertEquals(2, captor.getValue().getItemCount());
    }

    @Test
    void scheduledEntrySwallowsSourceFailureSoSchedulerKeepsRunning() {
        StatsMapper mapper = mock(StatsMapper.class);
        when(mapper.countItemsByCampus(any(), any())).thenThrow(new IllegalStateException("db down"));
        StatsAggregateTask task = new StatsAggregateTask(mapper);

        assertDoesNotThrow(task::aggregateYesterday);
    }
}
