<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { ApiError } from '../api/http'
import { appealAction } from '../lib/credit'
import { ChevronRight, RefreshCw, ShieldCheck } from 'lucide-vue-next'
import { formatDateTime } from '../api/item'
import { fetchCreditSummary, type UserCreditVO } from '../api/user'
import { appealCredit, creditReasons, fetchCreditLedger, type CreditEntry, type PageResult } from '../api/credit'

/**
 * 页面 14「诚信积分档案」。
 *
 * <p>信用总分与等级刻度来自 X06；完整流水与单笔申诉按概要设计对接 B22 / B25。
 * B22 不可用时只展示 X06 的近期摘要，避免对未知申诉状态的流水重复提交。
 */
const router = useRouter()
const auth = useAuthStore()

const summary = ref<UserCreditVO | null>(null)
const ledger = ref<PageResult<CreditEntry> | null>(null)
const page = ref(1)
const reasonType = ref('')
const loading = ref(false)
const error = ref('')
const notice = ref('')
const appealId = ref<number | null>(null)
const appealReason = ref('')
const appealBusy = ref(false)

const entries = computed(() => {
  const rows: CreditEntry[] = ledger.value?.list ?? summary.value?.recentEntries ?? []
  return rows.map(entry => ({
    ...entry, appeal: appealAction(entry, !!ledger.value && auth.isVerifiedStudent),
  }))
})

async function load(nextPage = 1) {
  if (loading.value) return
  loading.value = true
  error.value = ''
  notice.value = ''
  appealId.value = null
  try {
    const [summaryResult, ledgerResult] = await Promise.allSettled([
      fetchCreditSummary(),
      fetchCreditLedger(nextPage, reasonType.value || undefined),
    ])
    if (summaryResult.status === 'fulfilled') {
      summary.value = summaryResult.value
    } else {
      error.value = summary.value ? '积分刷新失败，当前分数为上次加载的结果。' : failureMessage(summaryResult.reason)
    }
    if (ledgerResult.status === 'fulfilled') {
      ledger.value = ledgerResult.value
      page.value = ledgerResult.value.page || nextPage
    } else {
      ledger.value = null
      page.value = 1
      notice.value = summary.value
        ? '完整流水加载失败，当前仅显示近期记录。请刷新后再试。'
        : '信用流水加载失败，请刷新后再试。'
    }
  } finally {
    loading.value = false
  }
}

function failureMessage(failure: unknown): string {
  return failure instanceof Error ? failure.message : '加载失败，请稍后重试'
}

async function submitAppeal() {
  if (appealBusy.value || appealId.value == null || !appealReason.value.trim()) return
  appealBusy.value = true
  error.value = ''
  notice.value = ''
  try {
    const result = await appealCredit(appealId.value, appealReason.value.trim())
    appealId.value = null
    appealReason.value = ''
    await load(page.value)
    notice.value = `申诉 #${result.reportId} 已提交，等待管理员复核。` + notice.value
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 2005) await load(page.value)
    error.value = failureMessage(failure)
  } finally {
    appealBusy.value = false
  }
}

function changePage(next: number) {
  if (!ledger.value || next < 1 || next > ledger.value.pages) return
  void load(next)
}

onMounted(() => {
  void load(1)
})
</script>

<template>
  <div class="container-wide profile-page">
    <div class="page-breadcrumb">
      <span>中南大学</span><ChevronRight :size="13" /><strong>诚信积分档案</strong>
    </div>

    <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
    <p v-if="notice" class="auth-hint" role="status">{{ notice }}</p>
    <button v-if="!summary && error" class="auth-secondary" type="button"
            :disabled="loading || appealBusy" @click="load(page)">重新加载</button>

    <section v-if="summary" class="auth-panel">
      <div class="auth-panel-heading">
        <h1>诚信积分档案</h1>
        <div class="auth-inline">
          <button class="auth-secondary" type="button" :disabled="loading || appealBusy" @click="load(page)">
            <RefreshCw :size="15" /> 刷新
          </button>
          <button class="auth-secondary" type="button" @click="router.push('/profile')">返回个人中心</button>
        </div>
      </div>
      <div class="credit-panel">
        <div class="credit-score">
          <small>当前诚信积分</small>
          <strong>{{ summary.creditScore ?? '—' }} <span>分</span></strong>
          <div class="credit-bar">
            <span :style="{ width: `${Math.max(0, Math.min(100, summary.creditScore ?? 0))}%` }" />
          </div>
          <p><ShieldCheck :size="16" /> 当前等级：{{ summary.creditLevel ?? '—' }}</p>
        </div>
        <div class="credit-scale">
          <span v-for="level in summary.levelScale" :key="level.code"
                :class="{ active: level.label === summary.creditLevel }">
            {{ level.label }}
            <small>{{ level.maxScore == null ? `${level.minScore}+` : `${level.minScore}-${level.maxScore}` }}</small>
          </span>
        </div>
      </div>
    </section>

    <section class="auth-panel credit-ledger-panel">
      <div class="auth-panel-heading">
        <h2>信用流水</h2>
        <label class="credit-filter">变动原因
          <select v-model="reasonType" :disabled="loading || appealBusy" @change="load(1)">
            <option value="">全部原因</option>
            <option v-for="(label, type) in creditReasons" :key="type" :value="type">{{ label }}</option>
          </select>
        </label>
      </div>

      <p v-if="loading" role="status">正在加载…</p>
      <p v-else-if="!entries.length && ledger" class="auth-hint">

        {{ reasonType && ledger ? '该类型暂无流水，可切换到全部原因查看。' : '暂无信用流水。' }}
      </p>
      <ul v-else-if="entries.length" class="credit-ledger">
        <li v-for="entry in entries" :key="entry.creditLogId">
          <div>
            <strong>{{ creditReasons[entry.reasonType ?? ''] ?? entry.reasonType ?? '积分变动' }}</strong>
            <small>
              {{ formatDateTime(entry.createTime) || '—' }} · 流水 #{{ entry.creditLogId }}
              <template v-if="entry.refId"> · 关联 #{{ entry.refId }}</template>
            </small>
            <p v-if="entry.remark">{{ entry.remark }}</p>
            <p v-if="entry.appeal.label">申诉状态：{{ entry.appeal.label }}</p>
          </div>
          <strong :class="entry.changeValue > 0 ? 'plus' : 'minus'">
            {{ entry.changeValue > 0 ? '+' : '' }}{{ entry.changeValue }} 分
          </strong>
          <button v-if="entry.appeal.canAppeal"
                  type="button" class="auth-secondary" :disabled="appealBusy"
                  @click="appealId = entry.creditLogId; appealReason = ''">申诉</button>
        </li>
      </ul>

      <form v-if="appealId != null" class="auth-form" @submit.prevent="submitAppeal">
        <label class="auth-field">申诉流水 #{{ appealId }} 的理由
          <textarea v-model="appealReason" rows="3" maxlength="500" required />
        </label>
        <div class="auth-inline">
          <button class="auth-primary" type="submit" :disabled="appealBusy || !appealReason.trim()">
            {{ appealBusy ? '提交中…' : '提交申诉' }}
          </button>
          <button class="auth-secondary" type="button" :disabled="appealBusy" @click="appealId = null">取消</button>
        </div>
      </form>

      <div v-if="ledger && ledger.pages > 1" class="record-pagination">
        <button type="button" :disabled="loading || appealBusy || ledger.page <= 1" @click="changePage(ledger.page - 1)">上一页</button>
        <span>{{ ledger.page }} / {{ ledger.pages }}</span>
        <button type="button" :disabled="loading || appealBusy || ledger.page >= ledger.pages" @click="changePage(ledger.page + 1)">下一页</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.credit-scale { display: flex; flex-wrap: wrap; gap: 8px; align-content: flex-start; }
.credit-scale span { border: 1px solid #e3ebf7; border-radius: 8px; padding: 8px 12px; font-size: 12px; color: #7b8ba1; height: fit-content; }
.credit-scale span.active { border-color: #9bbbff; background: #eef5ff; color: #235cba; font-weight: 700; }
.credit-scale small { color: #a6b2c2; }
.credit-ledger-panel { margin-top: 16px; }
.credit-ledger { list-style: none; margin: 0; padding: 0; display: grid; }
.credit-ledger li { display: flex; align-items: center; gap: 14px; padding: 14px 0; border-bottom: 1px solid #eef2f7; }
.credit-ledger li > div { flex: 1; min-width: 0; display: grid; gap: 4px; }
.credit-ledger li small { color: #97a6b8; font-size: 12px; }
.credit-ledger li p { margin: 0; color: #7f8ea3; font-size: 12px; }
.credit-ledger .plus { color: #259472; }
.credit-ledger .minus { color: #c24b3d; }
.credit-filter { display: flex; align-items: center; gap: 8px; font-size: 12px; color: #8196ad; }
.credit-filter select { border: 1px solid #dbe5f3; border-radius: 8px; padding: 6px 10px; color: #52637c; background: #fff; }
.record-pagination { display: flex; align-items: center; gap: 12px; justify-content: center; padding-top: 18px; color: #8a99ae; font-size: 12px; }
.record-pagination button { border: 1px solid #dbe5f3; background: #fff; border-radius: 8px; padding: 6px 12px; color: #3f6fb9; }
.record-pagination button:disabled { opacity: .5; cursor: default; }
</style>
