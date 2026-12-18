<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowUpRight, BookOpen, Laptop, MapPin, Package, RefreshCw, ShieldCheck, Sparkles } from 'lucide-vue-next'
import { fetchRecommendations, type RecommendItemVO } from '../api/recommend'
import { useAuthStore } from '../stores/auth'

const emit = defineEmits<{
  open: [id: string]
  publish: []
}>()

const auth = useAuthStore()
const candidates = ref<RecommendItemVO[]>([])
const offset = ref(0)
const loading = ref(false)
const degraded = ref(false)
const failedRequest = ref(false)
const failedCovers = ref<Record<string, boolean>>({})
let requestSequence = 0

/**
 * 历史资料里存在「本部 / 铁道 / 湘雅」等简称，而 item.campus 的公开口径是
 * 「校本部 / 铁道校区 / 湘雅校区」。请求 B26 前统一到物品口径，避免同一校区被当成不同校区。
 */
const CAMPUS_ALIASES: Record<string, string> = {
  '本部': '校本部',
  '铁道': '铁道校区',
  '湘雅': '湘雅校区',
}

function canonicalCampus(raw: string | null | undefined): string {
  const value = (raw ?? '').trim()
  if (!value || value === '全部校区') return '新校区'
  return CAMPUS_ALIASES[value] ?? value
}

const campus = computed(() => canonicalCampus(auth.user?.campus))
const viewerKey = computed(() => String(auth.user?.userId ?? 'guest'))
const requestKey = computed(() => `${viewerKey.value}|${campus.value}`)
const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 12) return '上午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})
const displayName = computed(() => auth.user?.realName?.trim() || auth.user?.username || '同学')
const creditScore = computed(() => auth.user?.creditScore ?? null)
const creditTier = computed(() => {
  const score = creditScore.value
  if (score === null) return ''
  if (score >= 90) return '优秀'
  if (score >= 80) return '良好'
  if (score >= 60) return '合格'
  return '待提升'
})
const canRotate = computed(() => candidates.value.length > 4)
const visibleItems = computed<RecommendItemVO[]>(() => {
  const list = candidates.value
  if (list.length === 0) return []
  const start = canRotate.value ? offset.value % list.length : 0
  return Array.from({ length: Math.min(4, list.length) }, (_, index) => list[(start + index) % list.length])
})
const emptyState = computed(() => !loading.value && !failedRequest.value && candidates.value.length === 0)

watch(requestKey, () => {
  candidates.value = []
  offset.value = 0
  void load()
}, { immediate: true })

onBeforeUnmount(() => {
  // 让仍在返回的请求失效，避免离开页面后写入状态。
  requestSequence++
})

async function load() {
  const sequence = ++requestSequence
  loading.value = true
  failedRequest.value = false
  degraded.value = false
  try {
    const result = await fetchRecommendations(campus.value)
    if (sequence !== requestSequence) return
    candidates.value = Array.isArray(result.items) ? result.items : []
    degraded.value = Boolean(result.degraded)
    offset.value = 0
  } catch {
    if (sequence !== requestSequence) return
    candidates.value = []
    degraded.value = false
    failedRequest.value = true
  } finally {
    if (sequence === requestSequence) loading.value = false
  }
}

function rotate() {
  if (!canRotate.value || loading.value) return
  offset.value = (offset.value + 4) % candidates.value.length
}

function retry() {
  void load()
}

function markCoverFailed(id: number) {
  failedCovers.value = { ...failedCovers.value, [String(id)]: true }
}

function hasCover(item: RecommendItemVO): boolean {
  return Boolean(item.coverUrl) && !failedCovers.value[String(item.id)]
}

function isBookCategory(categoryId: number | null): boolean {
  return categoryId === 2 || categoryId === 201 || categoryId === 202
}

function isDigitalCategory(categoryId: number | null): boolean {
  return categoryId === 1 || categoryId === 101 || categoryId === 102
}

function priceLabel(item: RecommendItemVO): string {
  if (item.price === null || item.price === undefined) return '面议'
  const amount = Number(item.price)
  if (!Number.isFinite(amount)) return '面议'
  if (amount === 0) return '可换'
  return `¥${amount.toLocaleString('zh-CN')}`
}
</script>

<template>
  <section class="home-rec" aria-label="本校区问候与智能推荐">
    <header class="welcome-banner">
      <span class="banner-watermark" aria-hidden="true">LOOP.</span>
      <div class="banner-copy">
        <span class="banner-kicker"><span class="kicker-dot" /> CAMPUS LOOP · {{ campus }}</span>
        <h1>
          <template v-if="auth.isLoggedIn">{{ greeting }}，{{ displayName }}</template>
          <template v-else>欢迎来到 Campus Loop</template>
        </h1>
        <p>基于你的浏览兴趣标签与{{ campus }}热度实时推荐；闲置流转在校园里发生，交易当面确认更安心。</p>
        <div class="banner-facts">
          <span><MapPin :size="14" /> 中南大学 · {{ campus }}</span>
          <span v-if="auth.isLoggedIn && creditScore !== null"><ShieldCheck :size="14" /> 信用分 {{ creditScore }} · {{ creditTier }}</span>
          <span v-else><ShieldCheck :size="14" /> 校园身份核验</span>
        </div>
      </div>
      <div class="banner-actions">
        <button class="banner-publish" type="button" @click="emit('publish')">
          发布闲置 <ArrowUpRight :size="17" />
        </button>
        <span class="banner-note">校内当面交接 · 平台不收款</span>
      </div>
    </header>

    <div class="rec-heading">
      <div>
        <span class="rec-eyebrow"><Sparkles :size="14" /> PICKED FOR YOU</span>
        <h2>为你推荐 <span>本校区好物，按兴趣与热度实时挑选</span></h2>
      </div>
      <div class="rec-tools">
        <span class="rec-status" :class="{ degraded, loading }" aria-live="polite">
          <span class="status-dot" />
          <template v-if="loading">正在读取本校区好物</template>
          <template v-else-if="degraded">热门兜底 · 同校区实时更新</template>
          <template v-else>同校区好物实时更新</template>
        </span>
        <button class="rotate-button" type="button" :disabled="loading || !canRotate" @click="rotate">
          <RefreshCw :size="14" :class="{ spinning: loading }" /> 换一批
        </button>
      </div>
    </div>

    <div v-if="loading" class="rec-grid" aria-busy="true" aria-label="推荐加载中">
      <div v-for="index in 4" :key="`skeleton-${index}`" class="rec-card rec-skeleton">
        <span class="skeleton-cover" />
        <div class="skeleton-body"><span /><span /><span /></div>
      </div>
    </div>

    <div v-else-if="failedRequest" class="rec-state">
      <span class="state-icon"><RefreshCw :size="27" /></span>
      <div>
        <h3>推荐暂时没有加载出来</h3>
        <p>同校区其他内容仍可正常浏览，稍后可以再试一次。</p>
      </div>
      <button class="state-action" type="button" @click="retry">重新加载</button>
    </div>

    <div v-else-if="emptyState" class="rec-state">
      <span class="state-icon"><Package :size="28" /></span>
      <div>
        <h3>{{ campus }}暂时还没有在售闲置</h3>
        <p>把第一件闲置交给同校同学，让它在校园里继续被使用。</p>
      </div>
      <button class="state-action" type="button" @click="emit('publish')">
        发布第一件闲置 <ArrowUpRight :size="15" />
      </button>
    </div>

    <div v-else class="rec-grid">
      <article
        v-for="item in visibleItems"
        :key="item.id"
        class="rec-card"
        role="button"
        tabindex="0"
        :aria-label="`查看 ${item.title} 详情`"
        @click="emit('open', String(item.id))"
        @keydown.enter="emit('open', String(item.id))"
      >
        <div class="rec-cover">
          <img
            v-if="hasCover(item)"
            :src="item.coverUrl ?? ''"
            :alt="item.title"
            loading="lazy"
            @error="markCoverFailed(item.id)"
          />
          <span v-else class="cover-fallback">
            <BookOpen v-if="isBookCategory(item.categoryId)" :size="38" />
            <Laptop v-else-if="isDigitalCategory(item.categoryId)" :size="38" />
            <Package v-else :size="38" />
          </span>
          <span class="cover-campus"><MapPin :size="12" />{{ item.campus || campus }}</span>
        </div>
        <div class="rec-body">
          <h3>{{ item.title }}</h3>
          <div class="rec-meta">
            <span v-if="item.conditionLevel">{{ item.conditionLevel }}</span>
            <span v-if="item.ownerName">{{ item.ownerName }}</span>
            <span>{{ item.listingKind === 'wanted' ? '加急求购' : '在售' }}</span>
          </div>
          <div class="rec-price-line">
            <strong>{{ priceLabel(item) }}</strong>
            <span class="rec-reason"><Sparkles :size="12" />{{ item.reason }}</span>
          </div>
        </div>
      </article>
    </div>
  </section>
</template>

<style scoped>
.home-rec { display: flex; flex-direction: column; gap: 22px; }
.welcome-banner {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 28px;
  align-items: end;
  min-height: 218px;
  overflow: hidden;
  padding: 34px 38px;
  border-radius: 20px;
  color: #f6f1e8;
  background:
    radial-gradient(circle at 88% -12%, rgba(226, 161, 93, .22) 0, rgba(226, 161, 93, 0) 38%),
    radial-gradient(circle at 18% 130%, rgba(95, 128, 118, .18) 0, rgba(95, 128, 118, 0) 42%),
    linear-gradient(118deg, #171715 0%, #22201c 55%, #1a1816 100%);
  box-shadow: 0 18px 42px rgba(26, 22, 17, .15);
}
.welcome-banner::after {
  content: '';
  position: absolute;
  inset: 0;
  pointer-events: none;
  background: linear-gradient(90deg, rgba(255, 255, 255, .05) 1px, transparent 1px);
  background-size: 74px 100%;
  opacity: .14;
}
.banner-watermark {
  position: absolute;
  right: 23%;
  bottom: -52px;
  color: rgba(255, 245, 230, .045);
  font-size: clamp(100px, 15vw, 230px);
  font-weight: 900;
  line-height: 1;
  letter-spacing: -8px;
  user-select: none;
}
.banner-copy, .banner-actions { position: relative; z-index: 1; }
.banner-copy { max-width: 760px; }
.banner-kicker { display: inline-flex; align-items: center; gap: 8px; color: #d9c6ab; font-size: 11px; font-weight: 800; letter-spacing: .16em; text-transform: uppercase; }
.kicker-dot { width: 6px; height: 6px; border-radius: 50%; background: #e0a35f; box-shadow: 0 0 0 4px rgba(224, 163, 95, .12); }
.banner-copy h1 { margin: 13px 0 11px; color: #fffaf0; font-size: clamp(28px, 3.3vw, 43px); line-height: 1.16; letter-spacing: -.04em; }
.banner-copy p { max-width: 680px; margin: 0; color: rgba(250, 243, 232, .69); font-size: 14px; line-height: 1.75; }
.banner-facts { display: flex; flex-wrap: wrap; gap: 10px 20px; margin-top: 21px; color: rgba(250, 243, 232, .72); font-size: 12px; }
.banner-facts span { display: inline-flex; align-items: center; gap: 6px; }
.banner-facts svg { color: #d7b486; }
.banner-actions { display: flex; flex-direction: column; align-items: flex-end; gap: 14px; }
.banner-publish { display: inline-flex; align-items: center; gap: 9px; min-height: 44px; padding: 0 19px; border: 0; border-radius: 999px; color: #211b14; background: #f0c58f; font-size: 14px; font-weight: 800; cursor: pointer; transition: transform .18s, background .18s; }
.banner-publish:hover { background: #ffd6a1; transform: translateY(-1px); }
.banner-note { color: rgba(250, 243, 232, .45); font-size: 11px; }
.rec-heading { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; }
.rec-eyebrow { display: inline-flex; align-items: center; gap: 6px; color: #bb6e3f; font-size: 11px; font-weight: 800; letter-spacing: .1em; }
.rec-heading h2 { margin: 6px 0 0; color: var(--ink, #172138); font-size: 23px; letter-spacing: -.02em; }
.rec-heading h2 span { margin-left: 8px; color: var(--muted, #7a8598); font-size: 12px; font-weight: 500; letter-spacing: 0; }
.rec-tools { display: flex; align-items: center; flex-wrap: wrap; justify-content: flex-end; gap: 9px; }
.rec-status { display: inline-flex; align-items: center; gap: 7px; min-height: 30px; padding: 0 11px; border: 1px solid #dfe8e1; border-radius: 999px; color: #3e6d58; background: #f4faf6; font-size: 11px; font-weight: 700; }
.rec-status.degraded { border-color: #efd6b7; color: #99622d; background: #fff8ef; }
.rec-status.loading { border-color: #e7e4de; color: #847a6e; background: #fbf9f6; }
.status-dot { width: 6px; height: 6px; border-radius: 50%; background: #5b9577; }
.rec-status.degraded .status-dot { background: #ce8a42; }
.rec-status.loading .status-dot { background: #b9afa1; animation: rec-pulse 1.1s ease-in-out infinite; }
.rotate-button { display: inline-flex; align-items: center; gap: 6px; min-height: 30px; padding: 0 11px; border: 1px solid #d7e4db; border-radius: 999px; color: #355747; background: #f7faf8; font-size: 12px; font-weight: 800; cursor: pointer; }
.rotate-button:hover:not(:disabled) { border-color: #bfd4c6; background: #eef6f1; }
.rotate-button:disabled { border-color: #ece8e1; color: #b4b9b5; background: #fbfaf8; cursor: not-allowed; }
.spinning { animation: rec-spin 1s linear infinite; }
.rec-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 15px; }
.rec-card { display: flex; flex-direction: column; min-width: 0; overflow: hidden; border: 1px solid var(--border, #e8edf5); border-radius: 14px; background: #fff; box-shadow: 0 8px 24px rgba(30, 36, 28, .045); cursor: pointer; transition: transform .18s ease, border-color .18s ease, box-shadow .18s ease; }
.rec-card:hover, .rec-card:focus-visible { outline: none; border-color: #d7b595; box-shadow: 0 13px 30px rgba(70, 47, 24, .10); transform: translateY(-2px); }
.rec-cover { position: relative; display: grid; place-items: center; width: 100%; aspect-ratio: 16 / 9; overflow: hidden; background: #f2ece3; }
.rec-cover img { width: 100%; height: 100%; object-fit: cover; transition: transform .35s ease; }
.rec-card:hover .rec-cover img { transform: scale(1.035); }
.cover-fallback { display: grid; place-items: center; color: #c1a184; }
.cover-campus { position: absolute; left: 9px; bottom: 9px; display: inline-flex; align-items: center; gap: 4px; max-width: calc(100% - 18px); padding: 4px 7px; border-radius: 999px; color: #fff; background: rgba(24, 21, 17, .56); font-size: 10px; line-height: 1; backdrop-filter: blur(6px); }
.rec-body { display: flex; flex: 1; flex-direction: column; gap: 8px; padding: 13px 14px 14px; }
.rec-body h3 { display: -webkit-box; min-height: 38px; margin: 0; overflow: hidden; color: var(--ink, #172138); font-size: 14px; line-height: 1.4; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.rec-meta { display: flex; flex-wrap: wrap; gap: 5px 9px; color: #8a8d91; font-size: 11px; }
.rec-meta span { position: relative; }
.rec-meta span + span::before { content: '·'; position: absolute; left: -6px; color: #c2c4c4; }
.rec-price-line { display: flex; align-items: center; flex-wrap: wrap; justify-content: space-between; gap: 8px; margin-top: auto; }
.rec-price-line strong { color: #bb6237; font-size: 18px; letter-spacing: -.02em; }
.rec-reason { display: inline-flex; align-items: center; gap: 4px; max-width: 100%; padding: 4px 7px; border-radius: 5px; color: #97653c; background: #fdf4e8; font-size: 10px; line-height: 1.3; }
.rec-reason svg { flex: none; }
.rec-skeleton { cursor: default; pointer-events: none; }
.rec-skeleton:hover { transform: none; box-shadow: 0 8px 24px rgba(30, 36, 28, .045); }
.skeleton-cover { display: block; width: 100%; aspect-ratio: 16 / 9; background: linear-gradient(110deg, #eee9e1 8%, #f7f4ef 18%, #eee9e1 33%); background-size: 200% 100%; animation: rec-shimmer 1.3s linear infinite; }
.skeleton-body { display: flex; flex-direction: column; gap: 9px; padding: 14px; }
.skeleton-body span { display: block; height: 10px; border-radius: 4px; background: #eeeae4; }
.skeleton-body span:nth-child(2) { width: 70%; }
.skeleton-body span:nth-child(3) { width: 48%; }
.rec-state { display: flex; align-items: center; gap: 15px; min-height: 138px; padding: 20px 24px; border: 1px dashed #dbd4c9; border-radius: 14px; background: #fcfaf7; }
.state-icon { display: grid; flex: none; place-items: center; width: 52px; height: 52px; border-radius: 50%; color: #b07b4b; background: #f5ebdd; }
.rec-state > div { flex: 1; min-width: 0; }
.rec-state h3 { margin: 0 0 6px; color: #3d3831; font-size: 15px; }
.rec-state p { margin: 0; color: #8a8175; font-size: 12px; line-height: 1.6; }
.state-action { display: inline-flex; flex: none; align-items: center; gap: 6px; min-height: 36px; padding: 0 14px; border: 1px solid #d9c1a6; border-radius: 999px; color: #7b4d25; background: #fff; font-size: 12px; font-weight: 700; cursor: pointer; }
.state-action:hover { background: #fff8ef; }
@keyframes rec-shimmer { to { background-position: -200% 0; } }
@keyframes rec-spin { to { transform: rotate(360deg); } }
@keyframes rec-pulse { 50% { opacity: .35; } }
@media (max-width: 1060px) {
  .welcome-banner { grid-template-columns: 1fr; align-items: start; }
  .banner-actions { align-items: flex-start; flex-direction: row; align-items: center; flex-wrap: wrap; }
  .rec-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 700px) {
  .welcome-banner { padding: 25px 22px; border-radius: 16px; }
  .banner-copy h1 { font-size: 29px; }
  .rec-heading { align-items: flex-start; flex-direction: column; }
  .rec-tools { justify-content: flex-start; }
  .rec-grid { grid-template-columns: 1fr; }
  .rec-state { align-items: flex-start; flex-wrap: wrap; padding: 18px; }
  .state-action { margin-left: 67px; }
}
@media (prefers-reduced-motion: reduce) {
  .rec-card, .rec-cover img { transition: none; }
  .rec-card:hover { transform: none; }
  .rec-card:hover .rec-cover img { transform: none; }
  .spinning, .skeleton-cover, .status-dot { animation: none; }
}
</style>
