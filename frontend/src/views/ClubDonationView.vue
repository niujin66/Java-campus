<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  AlertCircle, Check, Download, FileCheck2, Loader2, PackageCheck, RefreshCw, XCircle,
} from 'lucide-vue-next'
import { ApiError } from '../api/http'
import {
  auditDonation, distributeDonation, donationStatusLabel, fetchDonationList, ledgerExportUrl,
  type DonationSummary,
} from '../api/donation'

const emit = defineEmits<{ toast: [text: string] }>()
const router = useRouter()

function formatDate(d: Date): string {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

const today = new Date()
const thirtyDaysAgo = new Date(today.getTime() - 29 * 86400 * 1000)
const startDate = ref(formatDate(thirtyDaysAgo))
const endDate = ref(formatDate(today))

const filterStatus = ref<number | null>(null)
const list = ref<DonationSummary[]>([])
const loading = ref(false)
const actionError = ref('')

const auditForm = reactive<Record<number, { receivedQty: number; remark: string }>>({})
const distForm = reactive<Record<number, { distributedTotal: number; destination: string }>>({})
const busyId = ref<number | null>(null)

function newKey(prefix: string): string {
  return globalThis.crypto?.randomUUID?.() ?? `${prefix}-${Date.now().toString(36)}`
}

async function load() {
  loading.value = true
  actionError.value = ''
  try {
    const page = await fetchDonationList({
      page: 1,
      pageSize: 30,
      auditStatus: filterStatus.value ?? undefined,
    })
    list.value = page.list
    for (const row of page.list) {
      if (!auditForm[row.donationId]) {
        auditForm[row.donationId] = { receivedQty: row.declaredQty, remark: '' }
      }
      if (!distForm[row.donationId]) {
        distForm[row.donationId] = {
          distributedTotal: 1,
          destination: '',
        }
      }
    }
  } catch (err) {
    actionError.value = err instanceof ApiError ? err.message : '加载捐赠台账失败'
  } finally {
    loading.value = false
  }
}

async function handleAudit(row: DonationSummary, pass: boolean) {
  const form = auditForm[row.donationId]
  if (!pass && !form.remark.trim()) {
    actionError.value = '驳回捐赠申请必须填写审核意见'
    return
  }
  busyId.value = row.donationId
  actionError.value = ''
  try {
    const res = await auditDonation({
      donationId: row.donationId,
      pass,
      receivedQty: pass ? Number(form.receivedQty) : undefined,
      remark: form.remark.trim() || undefined,
    })
    emit('toast', pass
      ? `核验通过：已颁发凭证 ${res.certificateNo}`
      : '已驳回申请，原物品占用已同步释放')
    await load()
  } catch (err) {
    actionError.value = err instanceof ApiError ? err.message : '审核失败'
  } finally {
    busyId.value = null
  }
}

async function handleDistribute(row: DonationSummary) {
  const form = distForm[row.donationId]
  if (!form.destination.trim()) {
    actionError.value = '请填写发放去向（例如：图书阅读角 / 新校区宿舍楼）'
    return
  }
  busyId.value = row.donationId
  actionError.value = ''
  try {
    const res = await distributeDonation({
      donationId: row.donationId,
      expectedTotal: row.distributedQty ?? 0,
      distributedTotal: Number(form.distributedTotal),
      destination: form.destination.trim(),
      requestKey: newKey(`dist-${row.donationId}`),
    })
    const remaining = Math.max(0, res.receivedQty - res.distributedQty)
    emit('toast', `发放登记成功：累计已发 ${res.distributedQty}，剩余 ${remaining}`)
    await load()
  } catch (err) {
    actionError.value = err instanceof ApiError ? err.message : '发放登记失败'
  } finally {
    busyId.value = null
  }
}

function downloadLedger() {
  if (!startDate.value || !endDate.value) {
    actionError.value = '请先选择台账导出的开始日期和结束日期'
    return
  }
  window.open(ledgerExportUrl(startDate.value, endDate.value), '_blank')
}

function openCert(row: DonationSummary) {
  void router.push({
    name: 'donation-cert',
    params: { id: String(row.donationId) },
  })
}

onMounted(() => { void load() })
</script>

<template>
  <div class="container-wide order-page">
    <div class="publish-page-header">
      <div>
        <span class="section-eyebrow">CLUB DONATION BENCH · UI 13</span>
        <h1>社团捐赠审核与发放台账工作台</h1>
        <p>仅展示当前社团名下的捐赠队列；支持差异实收核验（B20）、乐观锁分批发放登记（X11）及 XLSX 台账导出（X17）。</p>
      </div>
      <div style="display: flex; gap: 8px; flex-wrap: wrap; align-items: center;">
        <input v-model="startDate" type="date" aria-label="台账开始日期" style="padding: 7px 10px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
        <span>至</span>
        <input v-model="endDate" type="date" aria-label="台账结束日期" style="padding: 7px 10px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
        <button type="button" class="btn-outline-blue" @click="load"><RefreshCw :size="15" /> 刷新队列</button>
        <button type="button" class="btn-blue" @click="downloadLedger"><Download :size="16" /> 导出 XLSX 台账</button>
      </div>
    </div>

    <div class="order-filter-bar">
      <button type="button" :class="{ active: filterStatus === null }" @click="filterStatus = null; load()">全部</button>
      <button type="button" :class="{ active: filterStatus === 0 }" @click="filterStatus = 0; load()">待核验</button>
      <button type="button" :class="{ active: filterStatus === 1 }" @click="filterStatus = 1; load()">已接收</button>
      <button type="button" :class="{ active: filterStatus === 2 }" @click="filterStatus = 2; load()">已驳回</button>
    </div>

    <div v-if="actionError" class="form-error" role="alert" style="margin-bottom: 16px;">
      <AlertCircle :size="16" /> {{ actionError }}
    </div>

    <div v-if="loading && !list.length" class="order-state"><Loader2 :size="24" class="order-spin" /><p>加载捐赠队列…</p></div>
    <div v-else-if="!list.length" class="order-state"><PackageCheck :size="36" /><p>当前状态下暂无捐赠记录。</p></div>
    <div v-else class="order-detail-grid">
      <section v-for="row in list" :key="row.donationId" class="order-panel">
        <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px;">
          <strong>#{{ row.donationId }} · 物品 #{{ row.itemId }}（捐赠人 #{{ row.donorId }}）</strong>
          <span class="order-status" :class="{ done: row.auditStatus === 1, cancelled: row.auditStatus === 2 }">
            {{ donationStatusLabel(row.auditStatus) }}
          </span>
        </div>
        <dl class="order-facts">
          <div><dt>申报数量</dt><dd>{{ row.declaredQty }}</dd></div>
          <div><dt>核验实收</dt><dd>{{ row.receivedQty ?? '待核验' }}</dd></div>
          <div><dt>累计发放 / 余量</dt><dd>{{ row.distributedQty }} / {{ row.receivedQty == null ? '—' : Math.max(0, row.receivedQty - row.distributedQty) }}</dd></div>
          <div v-if="row.certificateNo"><dt>凭证编号</dt><dd>{{ row.certificateNo }}</dd></div>
        </dl>

        <div v-if="row.auditStatus === 0 && auditForm[row.donationId]" style="margin-top: 12px; display: grid; gap: 8px;">
          <div style="display: flex; gap: 8px; align-items: center;">
            <label style="font-size: 13px;">实收数量：</label>
            <input v-model.number="auditForm[row.donationId].receivedQty" type="number" min="1" :max="row.declaredQty" style="width: 90px; padding: 6px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
          </div>
          <input v-model="auditForm[row.donationId].remark" placeholder="备注或驳回原因（驳回必填）" style="padding: 8px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
          <div style="display: flex; gap: 8px;">
            <button type="button" class="btn-blue" :disabled="busyId === row.donationId" @click="handleAudit(row, true)">
              <Check :size="15" /> 核验通过并出证
            </button>
            <button type="button" class="btn-outline-blue" :disabled="busyId === row.donationId" @click="handleAudit(row, false)">
              <XCircle :size="15" /> 驳回并释放
            </button>
          </div>
        </div>

        <div v-else-if="row.auditStatus === 1" style="margin-top: 12px; display: grid; gap: 8px;">
          <button type="button" class="btn-outline-blue" @click="openCert(row)">
            <FileCheck2 :size="15" /> 下载 PDF 电子凭证
          </button>
          <div v-if="(row.receivedQty ?? 0) > (row.distributedQty ?? 0) && distForm[row.donationId]" style="border-top: 1px solid var(--border); padding-top: 10px; display: grid; gap: 8px;">
            <div style="display: flex; gap: 8px; align-items: center;">
              <label style="font-size: 13px;">本次发放数量：</label>
              <input v-model.number="distForm[row.donationId].distributedTotal" type="number" min="1" :max="Math.max(1, (row.receivedQty ?? 0) - (row.distributedQty ?? 0))" style="width: 90px; padding: 6px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
              <small>（当前累计 {{ row.distributedQty }} / 实收 {{ row.receivedQty }}）</small>
            </div>
            <input v-model="distForm[row.donationId].destination" placeholder="发放去向（如：图书馆一楼阅读角）" style="padding: 8px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
            <button type="button" class="btn-blue" :disabled="busyId === row.donationId" @click="handleDistribute(row)">
              登记本次发放（X11 乐观锁）
            </button>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>
