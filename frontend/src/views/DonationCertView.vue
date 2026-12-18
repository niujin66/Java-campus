<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  AlertCircle, ArrowLeft, CheckCircle2, ChevronRight, Download, FileCheck2, Loader2, Search, ShieldCheck,
} from 'lucide-vue-next'
import { ApiError } from '../api/http'
import {
  certificatePdfUrl, verifyDonationCertificate, type DonationVerifyInfo,
} from '../api/donation'

const props = defineProps<{ donationId?: string | number }>()
const emit = defineEmits<{ back: [] }>()
const route = useRoute()

const tokenInput = ref('')
const loading = ref(false)
const verifyError = ref('')
const verifyInfo = ref<DonationVerifyInfo | null>(null)

const numericId = computed(() => {
  const raw = String(props.donationId ?? route.params.id ?? '')
  return /^\d+$/.test(raw) ? Number(raw) : null
})

async function runVerify() {
  const token = tokenInput.value.trim()
  if (!token) {
    verifyError.value = '请输入凭证验真令牌'
    return
  }
  loading.value = true
  verifyError.value = ''
  verifyInfo.value = null
  try {
    verifyInfo.value = await verifyDonationCertificate(token)
  } catch (err) {
    verifyError.value = err instanceof ApiError ? err.message : '验真查询失败'
  } finally {
    loading.value = false
  }
}

function downloadPdf() {
  if (!numericId.value) return
  window.open(certificatePdfUrl(numericId.value), '_blank')
}

function syncFromRoute() {
  const qToken = typeof route.query.token === 'string' ? route.query.token.trim() : ''
  if (qToken) {
    tokenInput.value = qToken
    void runVerify()
  }
}

onMounted(() => { syncFromRoute() })
watch(() => route.query.token, () => { syncFromRoute() })
</script>

<template>
  <div class="container-wide order-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回公益通道</button>
      <ChevronRight :size="14" />
      <span class="current">捐赠电子凭证与公开验真</span>
    </div>

    <div class="publish-page-header">
      <div>
        <span class="section-eyebrow">PUBLIC VERIFICATION · UI 20</span>
        <h1>捐赠电子凭证与公开验真</h1>
        <p>下载中文 PDF 凭证（B21）与公开扫码验真（X12）；验真页仅返回脱敏公开信息，不披露学号与联系方式。</p>
      </div>
      <button v-if="numericId" type="button" class="btn-blue" @click="downloadPdf">
        <Download :size="16" /> 下载 PDF 电子凭证（#{{ numericId }}）
      </button>
    </div>

    <section class="form-card" style="margin-bottom: 20px;">
      <div class="form-section-title">
        <span class="form-number"><ShieldCheck :size="16" /></span>
        <div><h2>公开扫码验真（X12）</h2><p>输入凭证上的 verifyToken 校验实收数量、接收社团与出证时间。</p></div>
      </div>
      <form style="display: flex; gap: 10px; flex-wrap: wrap;" @submit.prevent="runVerify">
        <input v-model="tokenInput" placeholder="输入或粘贴凭证 verifyToken" style="flex: 1; min-width: 240px; padding: 10px 12px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
        <button type="submit" class="btn-blue" :disabled="loading">
          <Loader2 v-if="loading" :size="16" class="order-spin" /><Search v-else :size="16" /> 立即验真
        </button>
      </form>
      <div v-if="verifyError" class="form-error" role="alert" style="margin-top: 12px;">
        <AlertCircle :size="16" /> {{ verifyError }}
      </div>
    </section>

    <section v-if="verifyInfo" class="order-panel">
      <div style="display: flex; align-items: center; gap: 8px; margin-bottom: 12px; color: var(--blue);">
        <CheckCircle2 :size="20" />
        <strong>{{ verifyInfo.valid ? '凭证验真有效' : '凭证状态异常' }}（已自动隐藏捐赠人学号与联系方式）</strong>
      </div>
      <dl class="order-facts">
        <div><dt>凭证编号 certificateNo</dt><dd>{{ verifyInfo.certificateNo }}</dd></div>
        <div><dt>接收社团 clubName</dt><dd>{{ verifyInfo.clubName }}</dd></div>
        <div><dt>捐赠物品 itemTitle</dt><dd>{{ verifyInfo.itemTitle }}</dd></div>
        <div><dt>核验实收数量 receivedQty</dt><dd>{{ verifyInfo.receivedQty }} 件/册</dd></div>
        <div><dt>核验时间 auditTime</dt><dd>{{ verifyInfo.auditTime || '—' }}</dd></div>
      </dl>
    </section>
    <div v-else-if="!loading && !verifyError" class="order-state">
      <FileCheck2 :size="36" />
      <p>输入凭证令牌或点击从捐赠列表跳转，即可展示公益实收核验信息。</p>
    </div>
  </div>
</template>
