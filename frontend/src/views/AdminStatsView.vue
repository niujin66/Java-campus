<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import * as echarts from 'echarts/core'
import { BarChart, FunnelChart, LineChart, PieChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsOption } from 'echarts'
import type { EChartsType } from 'echarts/core'
import {
  AlertCircle, AlertTriangle, CalendarDays, CheckCircle2, Download, HandHeart, Loader2, Package, RefreshCw,
} from 'lucide-vue-next'
import {
  exportStatsCsv, fetchStatsCampus, fetchStatsCategory, fetchStatsDonation, fetchStatsFunnel, fetchStatsOverview,
  fetchStatsTradeMode, fetchStatsTrend,
  type CategoryStat, type DonationStats, type FunnelStep, type StatsCampus, type StatsCategory, type StatsFunnel,
  type StatsOverview, type StatsQuery, type StatsTradeMode, type StatsTrend, type TradeModeStat, type TrendPoint,
} from '../api/stats'
import {
  ALL_CAMPUS, DEFAULT_CAMPUS_OPTIONS, formatStatNumber, formatUpdatedAt, mergeCampusNames, presetStatsRange,
  settlementLabel, statsExportFilename, validateStatsRange,
  type DateRange, type StatsPreset,
} from '../lib/stats'

echarts.use([LineChart, BarChart, PieChart, FunnelChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer])

const emit = defineEmits<{ toast: [message: string] }>()

const PALETTE = ['#2D6A56', '#3B668E', '#6E5590', '#C96442']
const INK_MUTED = '#868278'
const INK_SECONDARY = '#4D4B46'
const GRID = '#ECE8DF'
const FONT_FAMILY = '"Noto Sans SC", "Microsoft YaHei", sans-serif'
const SECTION_LABELS = ['总览', '趋势', '漏斗', '校区对比', '分类分布', '捐赠统计', '流转方式'] as const

const initialRange = presetStatsRange(7)
const overview = ref<StatsOverview | null>(null)
const trend = ref<StatsTrend | null>(null)
const funnel = ref<StatsFunnel | null>(null)
const campusStats = ref<StatsCampus | null>(null)
const category = ref<StatsCategory | null>(null)
const donation = ref<DonationStats | null>(null)
const tradeMode = ref<StatsTradeMode | null>(null)

const loading = ref(false)
const exporting = ref(false)
const failedSections = ref<string[]>([])

const campusOptions = ref<string[]>([...DEFAULT_CAMPUS_OPTIONS])
const campus = ref(ALL_CAMPUS)
const preset = ref<StatsPreset>('7')
const range = reactive<DateRange>({ ...initialRange })
const draft = reactive<DateRange>({ ...initialRange })
const dateError = ref('')

let requestSeq = 0

const campusChoices = computed(() => [ALL_CAMPUS, ...campusOptions.value])
const query = computed<StatsQuery>(() => ({
  startDate: range.startDate,
  endDate: range.endDate,
  ...(campus.value === ALL_CAMPUS ? {} : { campus: campus.value }),
}))
const preaggregateText = computed(() => {
  if (loading.value && !overview.value) return '正在读取预聚合时间…'
  return formatUpdatedAt(overview.value?.updatedAt)
})
const hasAnyData = computed(() => {
  const item = overview.value
  return !!item && (item.itemCount + item.completedOrderCount + item.donationCount + item.breachCount) > 0
})
const kpis = computed(() => [
  { key: 'item', label: '新增物品', value: overview.value?.itemCount, hint: '区间内按发布日', icon: Package, tone: 'green' },
  { key: 'completed', label: '完成交接', value: overview.value?.completedOrderCount, hint: '核销完成单数', icon: CheckCircle2, tone: 'blue' },
  { key: 'donation', label: '实收捐赠', value: overview.value?.donationCount, hint: '审核通过申请单', icon: HandHeart, tone: 'purple' },
  { key: 'breach', label: '违约单数', value: overview.value?.breachCount, hint: '超时未面交认定', icon: AlertCircle, tone: 'red' },
])
const trendEmpty = computed(() => !trend.value?.points.some(point => point.itemCount + point.completedOrderCount
  + point.donationCount + point.breachCount > 0))
const categoryEmpty = computed(() => !category.value?.categories.some(row => row.itemCount > 0))
const funnelEmpty = computed(() => !funnel.value?.steps.some(row => row.count > 0))
const tradeEmpty = computed(() => !tradeMode.value?.modes.some(row => row.orderCount > 0))
const campusRows = computed(() => campusStats.value?.campuses ?? [])
const donationClubs = computed(() => donation.value?.clubs ?? [])

type ChartKey = 'trend' | 'category' | 'funnel' | 'trade'
const trendEl = ref<HTMLDivElement | null>(null)
const categoryEl = ref<HTMLDivElement | null>(null)
const funnelEl = ref<HTMLDivElement | null>(null)
const tradeEl = ref<HTMLDivElement | null>(null)
const charts: Partial<Record<ChartKey, EChartsType>> = {}

async function load() {
  const seq = ++requestSeq
  loading.value = true
  failedSections.value = []
  overview.value = null
  trend.value = null
  funnel.value = null
  campusStats.value = null
  category.value = null
  donation.value = null
  tradeMode.value = null

  const current = query.value
  const results = await Promise.allSettled([
    fetchStatsOverview(current),
    fetchStatsTrend(current),
    fetchStatsFunnel(current),
    fetchStatsCampus(current),
    fetchStatsCategory(current),
    fetchStatsDonation(current),
    fetchStatsTradeMode(current),
  ] as const)
  if (seq !== requestSeq) return

  const [overviewResult, trendResult, funnelResult, campusResult, categoryResult, donationResult, tradeResult] = results
  const failures: string[] = []
  if (overviewResult.status === 'fulfilled') overview.value = overviewResult.value
  else failures.push(SECTION_LABELS[0])
  if (trendResult.status === 'fulfilled') trend.value = trendResult.value
  else failures.push(SECTION_LABELS[1])
  if (funnelResult.status === 'fulfilled') funnel.value = funnelResult.value
  else failures.push(SECTION_LABELS[2])
  if (campusResult.status === 'fulfilled') {
    campusStats.value = campusResult.value
    campusOptions.value = mergeCampusNames(campusOptions.value, campusResult.value.campuses.map(row => row.campus))
  } else {
    failures.push(SECTION_LABELS[3])
  }
  if (categoryResult.status === 'fulfilled') category.value = categoryResult.value
  else failures.push(SECTION_LABELS[4])
  if (donationResult.status === 'fulfilled') donation.value = donationResult.value
  else failures.push(SECTION_LABELS[5])
  if (tradeResult.status === 'fulfilled') tradeMode.value = tradeResult.value
  else failures.push(SECTION_LABELS[6])

  failedSections.value = failures
  loading.value = false
  await nextTick()
  renderCharts()
}

function applyPreset(days: 7 | 30) {
  preset.value = days === 7 ? '7' : '30'
  const next = presetStatsRange(days)
  Object.assign(range, next)
  Object.assign(draft, next)
  dateError.value = ''
  void load()
}

function onDateChange() {
  preset.value = 'custom'
  const message = validateStatsRange(draft.startDate, draft.endDate)
  dateError.value = message ?? ''
  if (message) return
  if (draft.startDate === range.startDate && draft.endDate === range.endDate) return
  Object.assign(range, { startDate: draft.startDate, endDate: draft.endDate })
  void load()
}

function onCampusChange() {
  if (dateError.value) return
  void load()
}

async function exportCsv() {
  if (loading.value || exporting.value || dateError.value) return
  exporting.value = true
  try {
    const blob = await exportStatsCsv(query.value)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = statsExportFilename(range)
    document.body.appendChild(link)
    link.click()
    link.remove()
    setTimeout(() => URL.revokeObjectURL(url), 1000)
    emit('toast', 'CSV 报表已开始下载')
  } catch {
    emit('toast', '导出失败，请调整筛选条件后重试')
  } finally {
    exporting.value = false
  }
}

function ensureChart(key: ChartKey, el: HTMLDivElement | null): EChartsType | null {
  if (!el) return null
  const existing = charts[key]
  if (existing) return existing
  const chart = echarts.init(el)
  charts[key] = chart
  return chart
}

function renderCharts() {
  const trendChart = ensureChart('trend', trendEl.value)
  trendChart?.setOption(buildTrendOption(trend.value?.points ?? []), true)
  const categoryChart = ensureChart('category', categoryEl.value)
  categoryChart?.setOption(buildCategoryOption(category.value?.categories ?? []), true)
  const funnelChart = ensureChart('funnel', funnelEl.value)
  funnelChart?.setOption(buildFunnelOption(funnel.value?.steps ?? []), true)
  const tradeChart = ensureChart('trade', tradeEl.value)
  tradeChart?.setOption(buildTradeOption(tradeMode.value?.modes ?? []), true)
  resizeCharts()
}

function resizeCharts() {
  Object.values(charts).forEach(chart => chart?.resize())
}

function buildTrendOption(points: TrendPoint[]): EChartsOption {
  return {
    color: PALETTE,
    textStyle: { fontFamily: FONT_FAMILY },
    tooltip: { trigger: 'axis', confine: true },
    legend: {
      top: 0, left: 0, itemWidth: 14, itemHeight: 8,
      textStyle: { color: INK_SECONDARY, fontSize: 12 },
    },
    grid: { left: 4, right: 18, top: 42, bottom: 4, containLabel: true },
    xAxis: {
      type: 'category', boundaryGap: false, data: points.map(point => point.date),
      axisLine: { lineStyle: { color: GRID } }, axisTick: { show: false },
      axisLabel: { color: INK_MUTED, hideOverlap: true, formatter: (value: string) => value.slice(5) },
    },
    yAxis: {
      type: 'value', minInterval: 1,
      axisLabel: { color: INK_MUTED },
      splitLine: { lineStyle: { color: GRID } },
    },
    series: [
      { name: '新增物品', type: 'line', smooth: true, showSymbol: points.length <= 31, symbolSize: 6,
        lineStyle: { width: 2 }, data: points.map(point => point.itemCount) },
      { name: '完成交接', type: 'line', smooth: true, showSymbol: points.length <= 31, symbolSize: 6,
        lineStyle: { width: 2 }, data: points.map(point => point.completedOrderCount) },
      { name: '实收捐赠', type: 'line', smooth: true, showSymbol: points.length <= 31, symbolSize: 6,
        lineStyle: { width: 2 }, data: points.map(point => point.donationCount) },
      { name: '违约单数', type: 'line', smooth: true, showSymbol: points.length <= 31, symbolSize: 6,
        lineStyle: { width: 2 }, data: points.map(point => point.breachCount) },
    ],
  }
}

function buildCategoryOption(categories: CategoryStat[]): EChartsOption {
  return {
    color: PALETTE,
    textStyle: { fontFamily: FONT_FAMILY },
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' }, confine: true },
    grid: { left: 4, right: 14, top: 20, bottom: 2, containLabel: true },
    xAxis: {
      type: 'category', data: categories.map(row => row.categoryName),
      axisLine: { lineStyle: { color: GRID } }, axisTick: { show: false },
      axisLabel: { color: INK_MUTED, interval: 0, rotate: 26, fontSize: 11 },
    },
    yAxis: {
      type: 'value', minInterval: 1,
      axisLabel: { color: INK_MUTED },
      splitLine: { lineStyle: { color: GRID } },
    },
    series: [{
      type: 'bar', barMaxWidth: 28,
      label: { show: true, position: 'top', color: INK_MUTED, fontSize: 11 },
      data: categories.map((row, index) => ({
        value: row.itemCount,
        itemStyle: { color: PALETTE[index % PALETTE.length], borderRadius: [4, 4, 0, 0] },
      })),
    }],
  }
}

function buildFunnelOption(steps: FunnelStep[]): EChartsOption {
  return {
    color: PALETTE,
    textStyle: { fontFamily: FONT_FAMILY },
    tooltip: { trigger: 'item', formatter: '{b}：{c} 件', confine: true },
    series: [{
      type: 'funnel', left: '6%', right: '6%', top: 16, bottom: 8,
      minSize: '30%', maxSize: '94%', sort: 'descending', gap: 4,
      label: { show: true, position: 'inside', color: '#FFFFFF', fontSize: 12, formatter: '{b}  {c}' },
      itemStyle: { borderColor: '#FFFFFF', borderWidth: 2 },
      data: steps.map(step => ({ name: step.name, value: step.count })),
    }],
  }
}

function buildTradeOption(modes: TradeModeStat[]): EChartsOption {
  return {
    color: PALETTE,
    textStyle: { fontFamily: FONT_FAMILY },
    tooltip: { trigger: 'item', formatter: '{b}：{c} 单 ({d}%)', confine: true },
    legend: {
      bottom: 0, left: 'center', itemWidth: 12, itemHeight: 8,
      textStyle: { color: INK_SECONDARY, fontSize: 12 },
    },
    series: [{
      type: 'pie', radius: ['50%', '70%'], center: ['50%', '44%'], avoidLabelOverlap: true,
      itemStyle: { borderColor: '#FFFFFF', borderWidth: 2 },
      label: { show: true, formatter: '{b}\n{d}%', color: INK_SECONDARY, fontSize: 11 },
      labelLine: { length: 8, length2: 8 },
      data: modes.map(mode => ({ name: settlementLabel(mode.settlement), value: mode.orderCount })),
    }],
  }
}

function percent(part: number, total: number): number {
  if (!total || total <= 0) return 0
  return Math.min(100, Math.max(0, Math.round((part / total) * 100)))
}

onMounted(() => {
  window.addEventListener('resize', resizeCharts)
  void load()
})

onBeforeUnmount(() => {
  requestSeq++
  window.removeEventListener('resize', resizeCharts)
  Object.values(charts).forEach(chart => chart?.dispose())
  Object.keys(charts).forEach(key => delete charts[key as ChartKey])
})
</script>

<template>
  <div class="stats-page">
    <div class="container-wide">
      <header class="stats-head">
        <div>
          <span class="stats-eyebrow">OPERATIONS / CAMPUS LOOP</span>
          <h1>运营统计分析看板</h1>
          <p>按校区和业务日期查看发布、完成交接、公益实收与违约处置。总览与趋势只读每日预聚合表，不扫明细表。</p>
        </div>
        <div class="stats-head-actions">
          <span class="updated-chip"><CalendarDays :size="14" /> {{ preaggregateText }}</span>
          <button class="stat-btn" type="button" :disabled="loading" @click="load">
            <Loader2 v-if="loading" :size="15" class="spin" /><RefreshCw v-else :size="15" /> 刷新
          </button>
        </div>
      </header>

      <div v-if="failedSections.length" class="stats-alert" role="alert">
        <AlertTriangle :size="17" />
        <span>{{ failedSections.join('、') }}加载失败，请检查数据源后重试。</span>
        <button type="button" class="alert-retry" :disabled="loading" @click="load">重试</button>
      </div>

      <section class="stats-toolbar" aria-label="统计筛选">
        <label class="field">
          <span>校区</span>
          <select v-model="campus" :disabled="loading" @change="onCampusChange">
            <option v-for="name in campusChoices" :key="name" :value="name">{{ name }}</option>
          </select>
        </label>
        <div class="segmented" role="group" aria-label="区间快捷选择">
          <button type="button" :class="{ active: preset === '7' }" :disabled="loading" @click="applyPreset(7)">近 7 天</button>
          <button type="button" :class="{ active: preset === '30' }" :disabled="loading" @click="applyPreset(30)">近 30 天</button>
          <button type="button" :class="{ active: preset === 'custom' }" :disabled="loading" @click="preset = 'custom'">自定义</button>
        </div>
        <label class="field date-field">
          <span>开始日期</span>
          <input v-model="draft.startDate" type="date" :max="draft.endDate || undefined" :disabled="loading" @change="onDateChange" />
        </label>
        <label class="field date-field">
          <span>结束日期</span>
          <input v-model="draft.endDate" type="date" :min="draft.startDate || undefined" :disabled="loading" @change="onDateChange" />
        </label>
        <div class="toolbar-spacer"></div>
        <button class="stat-btn primary" type="button" :disabled="loading || exporting || !!dateError" @click="exportCsv">
          <Loader2 v-if="exporting" :size="15" class="spin" /><Download v-else :size="15" /> 导出 CSV
        </button>
      </section>
      <p v-if="dateError" class="date-error" role="alert">{{ dateError }}</p>
      <p class="stats-hint">预设区间以最近一个已预聚合业务日（昨日）为截止日；导出口径与当前筛选一致，包含逐日明细和合计行。</p>

      <section class="kpi-grid" aria-label="区间核心指标">
        <article v-for="kpi in kpis" :key="kpi.key" class="kpi-card" :class="`tone-${kpi.tone}`">
          <div class="kpi-icon"><component :is="kpi.icon" :size="20" /></div>
          <div class="kpi-body">
            <span>{{ kpi.label }}</span>
            <strong>{{ kpi.value == null ? '—' : formatStatNumber(kpi.value) }}</strong>
            <small>{{ kpi.hint }}</small>
          </div>
        </article>
      </section>

      <div v-if="!loading && overview && !hasAnyData" class="empty-banner">
        当前区间暂无统计记录，可切换校区或放宽日期后重试。
      </div>

      <section class="stats-grid">
        <article class="surface chart-card span-12">
          <header class="card-head">
            <div><span class="card-eyebrow">TREND</span><h2>发布与成交趋势</h2></div>
            <span class="card-note">按日预聚合 · 缺失日期补 0</span>
          </header>
          <div class="chart-wrap">
            <div ref="trendEl" class="chart plot-trend" role="img" aria-label="发布、完成交接、实收捐赠与违约单趋势折线图"></div>
            <div v-if="loading || trendEmpty" class="chart-empty">{{ loading ? '正在加载趋势…' : '当前区间暂无趋势数据' }}</div>
          </div>
        </article>

        <article class="surface chart-card span-7">
          <header class="card-head">
            <div><span class="card-eyebrow">CATEGORY</span><h2>8 大分类分布</h2></div>
            <span class="card-note">按物品发布时间 · 子类归并到一级分类</span>
          </header>
          <div class="chart-wrap">
            <div ref="categoryEl" class="chart" role="img" aria-label="八大一级分类物品数量柱状图"></div>
            <div v-if="loading || categoryEmpty" class="chart-empty">{{ loading ? '正在加载分类分布…' : '当前区间暂无分类数据' }}</div>
          </div>
        </article>

        <article class="surface chart-card span-5">
          <header class="card-head">
            <div><span class="card-eyebrow">FUNNEL</span><h2>同批发布转化漏斗</h2></div>
            <span class="card-note">只追踪当期审核通过物品</span>
          </header>
          <div class="chart-wrap">
            <div ref="funnelEl" class="chart" role="img" aria-label="审核上架、收到意向下单、预约面交、核销完成四阶转化漏斗图"></div>
            <div v-if="loading || funnelEmpty" class="chart-empty">{{ loading ? '正在加载转化漏斗…' : '当前区间暂无漏斗数据' }}</div>
          </div>
        </article>

        <article class="surface chart-card span-5">
          <header class="card-head">
            <div><span class="card-eyebrow">SETTLEMENT</span><h2>流转方式构成</h2></div>
            <span class="card-note">区间内核销完成单</span>
          </header>
          <div class="chart-wrap">
            <div ref="tradeEl" class="chart" role="img" aria-label="以物易物、低价寄售、技能换物成交构成环形图"></div>
            <div v-if="loading || tradeEmpty" class="chart-empty">{{ loading ? '正在加载成交构成…' : '当前区间暂无成交数据' }}</div>
          </div>
        </article>

        <article class="surface donation-card span-7">
          <header class="card-head">
            <div><span class="card-eyebrow">DONATION</span><h2>捐赠实收与发放</h2></div>
            <span class="card-note">实收单按申请去重，物资件数另计</span>
          </header>
          <div class="donation-grid">
            <div><strong>{{ formatStatNumber(donation?.approvedCount) }}</strong><span>实收通过单</span></div>
            <div><strong>{{ formatStatNumber(donation?.receivedQty) }}</strong><span>实收件数</span></div>
            <div><strong>{{ formatStatNumber(donation?.distributedQty) }}</strong><span>已发放件数</span></div>
            <div><strong>{{ formatStatNumber(donation?.pendingCount) }}</strong><span>待审核申请</span></div>
            <div><strong>{{ formatStatNumber(donation?.rejectedCount) }}</strong><span>已驳回申请</span></div>
          </div>
          <div v-if="donationClubs.length" class="club-list">
            <div v-for="club in donationClubs" :key="club.clubId" class="club-row">
              <div class="club-row-head">
                <span>{{ club.clubName || '未命名社团' }}</span>
                <small>{{ club.approvedCount }} 单 · 实收 {{ club.receivedQty }} 件 · 已发放 {{ club.distributedQty }} 件</small>
              </div>
              <div class="club-track" :title="`发放进度 ${percent(club.distributedQty, club.receivedQty)}%`">
                <span :style="{ width: `${percent(club.distributedQty, club.receivedQty)}%` }"></span>
              </div>
            </div>
          </div>
          <p v-else class="empty-inline">{{ loading ? '正在加载捐赠统计…' : '当前区间暂无审核通过的捐赠记录。' }}</p>
        </article>
      </section>

      <section class="surface campus-card">
        <header class="card-head">
          <div><span class="card-eyebrow">CAMPUS</span><h2>校区对比</h2></div>
          <span class="card-note">同一统计口径按校区拆分</span>
        </header>
        <div v-if="campusRows.length" class="table-wrap">
          <table>
            <thead>
              <tr><th>校区</th><th>新增物品</th><th>完成交接</th><th>实收捐赠</th><th>违约单</th></tr>
            </thead>
            <tbody>
              <tr v-for="row in campusRows" :key="row.campus">
                <td>{{ row.campus }}</td>
                <td>{{ formatStatNumber(row.itemCount) }}</td>
                <td>{{ formatStatNumber(row.completedOrderCount) }}</td>
                <td>{{ formatStatNumber(row.donationCount) }}</td>
                <td>{{ formatStatNumber(row.breachCount) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="empty-inline">{{ loading ? '正在加载校区数据…' : '当前区间暂无校区数据' }}</p>
      </section>
    </div>
  </div>
</template>

<style scoped>
.stats-page {
  padding: 26px 0 72px;
  color: var(--ink-primary);
  font-family: var(--font-sans);
  background:
    radial-gradient(1100px 420px at 88% -120px, rgba(201, 100, 66, 0.09), transparent 65%),
    var(--bg-canvas);
}
.stats-head { display: flex; justify-content: space-between; align-items: flex-end; gap: 24px; padding: 6px 0 20px; }
.stats-eyebrow { display: block; color: var(--brand); font-size: 11px; letter-spacing: 2.4px; font-weight: 800; }
.stats-head h1 { margin: 10px 0 8px; font-family: var(--font-serif); font-size: clamp(30px, 3.2vw, 44px); line-height: 1.12; letter-spacing: -1.4px; }
.stats-head p { margin: 0; max-width: 680px; color: var(--ink-muted); font-size: 13px; line-height: 1.7; }
.stats-head-actions { display: flex; align-items: center; justify-content: flex-end; flex-wrap: wrap; gap: 12px; }
.updated-chip { display: inline-flex; align-items: center; gap: 6px; padding: 8px 12px; border: 1px solid var(--border); border-radius: 999px; background: rgba(255, 255, 255, 0.72); color: var(--ink-secondary); font-size: 12px; white-space: nowrap; }
.stats-alert { display: flex; align-items: center; gap: 10px; margin-bottom: 14px; padding: 12px 16px; border: 1px solid var(--red-border); border-radius: var(--radius-md); background: var(--red-soft); color: #8f2f27; font-size: 13px; }
.stats-alert span { flex: 1; }
.alert-retry { border: 1px solid var(--red-border); border-radius: 6px; background: #fff; color: #8f2f27; padding: 6px 12px; font-size: 12px; font-weight: 700; }
.stats-toolbar { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 14px 18px; padding: 16px 18px; border: 1px solid var(--border); border-radius: var(--radius-lg); background: var(--bg-card); box-shadow: var(--shadow-sm); }
.field { display: flex; flex-direction: column; gap: 6px; min-width: 150px; }
.field > span { color: var(--ink-muted); font-size: 11px; font-weight: 700; letter-spacing: 0.4px; }
.field select, .field input { height: 38px; border: 1px solid var(--border-strong); border-radius: 7px; background: #fff; color: var(--ink-primary); padding: 0 10px; font-size: 13px; }
.field select:focus, .field input:focus { outline: none; border-color: var(--brand); box-shadow: 0 0 0 3px rgba(201, 100, 66, 0.14); }
.segmented { display: inline-flex; align-self: flex-end; height: 38px; padding: 3px; gap: 2px; border: 1px solid var(--border); border-radius: 8px; background: var(--bg-subtle); }
.segmented button { border: 0; border-radius: 6px; background: transparent; color: var(--ink-muted); padding: 0 13px; font-size: 12px; font-weight: 700; }
.segmented button.active { background: #fff; color: var(--brand); box-shadow: var(--shadow-xs); }
.segmented button:disabled { opacity: 0.55; cursor: not-allowed; }
.toolbar-spacer { flex: 1; min-width: 8px; }
.stat-btn { display: inline-flex; align-items: center; justify-content: center; gap: 7px; height: 38px; padding: 0 15px; border: 1px solid var(--border-strong); border-radius: 7px; background: #fff; color: var(--ink-secondary); font-size: 13px; font-weight: 700; white-space: nowrap; }
.stat-btn:hover:not(:disabled) { border-color: var(--brand); background: var(--brand-soft); color: var(--brand); }
.stat-btn.primary { border-color: var(--green); background: var(--green); color: #fff; }
.stat-btn.primary:hover:not(:disabled) { border-color: #245847; background: #245847; color: #fff; }
.stat-btn:disabled { opacity: 0.55; cursor: not-allowed; }
.date-error { margin: 10px 2px -4px; color: var(--red); font-size: 12px; font-weight: 600; }
.stats-hint { margin: 10px 2px 0; color: var(--ink-faint); font-size: 12px; line-height: 1.6; }
.kpi-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; margin: 20px 0 2px; }
.kpi-card { display: flex; align-items: flex-start; gap: 14px; padding: 17px 18px; border: 1px solid var(--border); border-radius: var(--radius-lg); background: var(--bg-card); box-shadow: var(--shadow-sm); }
.kpi-icon { display: grid; place-items: center; flex: none; width: 40px; height: 40px; border-radius: 10px; background: var(--bg-subtle); color: var(--ink-secondary); }
.tone-green .kpi-icon { background: var(--green-soft); color: var(--green); }
.tone-blue .kpi-icon { background: var(--blue-soft); color: var(--blue); }
.tone-purple .kpi-icon { background: var(--purple-soft); color: var(--purple); }
.tone-red .kpi-icon { background: var(--red-soft); color: var(--red); }
.kpi-body { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.kpi-body span { color: var(--ink-muted); font-size: 12px; font-weight: 600; }
.kpi-body strong { color: var(--ink-primary); font-size: 30px; line-height: 1.15; letter-spacing: -0.8px; font-variant-numeric: tabular-nums; }
.kpi-body small { color: var(--ink-faint); font-size: 11px; }
.empty-banner { margin-top: 16px; padding: 11px 14px; border: 1px dashed var(--border-strong); border-radius: 8px; background: var(--bg-subtle); color: var(--ink-muted); font-size: 13px; }
.stats-grid { display: grid; grid-template-columns: repeat(12, minmax(0, 1fr)); gap: 16px; margin-top: 16px; }
.surface { min-width: 0; padding: 18px 20px; border: 1px solid var(--border); border-radius: var(--radius-lg); background: var(--bg-card); box-shadow: var(--shadow-sm); }
.span-12 { grid-column: span 12; }
.span-7 { grid-column: span 7; }
.span-5 { grid-column: span 5; }
.chart-card { display: flex; flex-direction: column; }
.card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 14px; margin-bottom: 6px; }
.card-eyebrow { display: block; color: var(--ink-faint); font-size: 10px; font-weight: 800; letter-spacing: 1.8px; }
.card-head h2 { margin: 5px 0 0; color: var(--ink-primary); font-size: 17px; letter-spacing: -0.3px; font-weight: 800; }
.card-note { padding-top: 5px; color: var(--ink-faint); font-size: 11px; text-align: right; }
.chart-wrap { position: relative; min-height: 280px; }
.chart { display: block; width: 100%; height: 280px; }
.plot-trend { height: 300px; }
.chart-empty { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; border-radius: 8px; background: rgba(255, 255, 255, 0.62); color: var(--ink-faint); font-size: 13px; pointer-events: none; }
.donation-card { display: flex; flex-direction: column; }
.donation-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(100px, 1fr)); gap: 10px; margin: 8px 0 16px; }
.donation-grid > div { display: flex; flex-direction: column; gap: 3px; padding: 12px 13px; border: 1px solid var(--border); border-radius: 8px; background: var(--bg-subtle); }
.donation-grid strong { font-size: 22px; font-variant-numeric: tabular-nums; }
.donation-grid span { color: var(--ink-muted); font-size: 11px; }
.club-list { display: flex; flex-direction: column; gap: 12px; margin-top: auto; }
.club-row-head { display: flex; justify-content: space-between; gap: 10px; margin-bottom: 5px; color: var(--ink-secondary); font-size: 12px; }
.club-row-head small { color: var(--ink-faint); font-size: 11px; white-space: nowrap; }
.club-track { height: 6px; overflow: hidden; border-radius: 99px; background: var(--bg-muted); }
.club-track span { display: block; height: 100%; border-radius: 99px; background: var(--green); }
.empty-inline { margin: 12px 0 0; color: var(--ink-faint); font-size: 13px; }
.campus-card { margin-top: 16px; }
.table-wrap { overflow-x: auto; margin-top: 8px; }
.campus-card table { width: 100%; min-width: 560px; border-collapse: collapse; font-size: 13px; }
.campus-card th, .campus-card td { padding: 11px 12px; border-bottom: 1px solid var(--border); text-align: right; font-variant-numeric: tabular-nums; }
.campus-card th:first-child, .campus-card td:first-child { text-align: left; }
.campus-card thead th { background: var(--bg-subtle); color: var(--ink-muted); font-size: 11px; font-weight: 700; letter-spacing: 0.5px; }
.campus-card thead th:first-child { border-top-left-radius: 8px; }
.campus-card thead th:last-child { border-top-right-radius: 8px; }
.campus-card tbody tr:hover { background: rgba(244, 242, 236, 0.6); }
.campus-card tbody tr:last-child td { border-bottom: 0; }
.spin { animation: stats-spin 0.9s linear infinite; }
@keyframes stats-spin { to { transform: rotate(360deg); } }

@media (max-width: 1080px) {
  .kpi-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .stats-grid { grid-template-columns: repeat(6, minmax(0, 1fr)); }
  .span-12 { grid-column: 1 / -1; }
  .span-7, .span-5 { grid-column: span 3; }
}
@media (max-width: 760px) {
  .stats-page { padding-top: 16px; }
  .stats-head { flex-direction: column; align-items: flex-start; }
  .stats-head-actions { justify-content: flex-start; }
  .stats-grid { grid-template-columns: minmax(0, 1fr); }
  .span-12, .span-7, .span-5 { grid-column: 1 / -1; }
  .stats-toolbar { padding: 14px; }
  .field { flex: 1 1 140px; }
  .card-head { flex-direction: column; }
  .card-note { text-align: left; }
  .chart, .chart-wrap { min-height: 250px; }
  .chart { height: 250px; }
  .plot-trend { height: 270px; }
}
</style>
