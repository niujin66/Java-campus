<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  AlertCircle, ArrowLeft, Check, ChevronRight, FileCheck2, Gift, Loader2, ShieldCheck,
} from 'lucide-vue-next'
import { ApiError } from '../api/http'
import {
  applyDonation, DEFAULT_CLUB_OPTIONS, donationStatusLabel,
  type DonationApplyResult,
} from '../api/donation'
import { fetchMyItems, type MyItemVO } from '../api/item'
import { useAuthStore } from '../stores/auth'

interface SubmittedRecord extends DonationApplyResult {
  itemId: number
  clubId: number
  declaredQty: number
}

const props = defineProps<{ itemId?: string | number }>()
const emit = defineEmits<{ back: []; toast: [text: string] }>()
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const clubs = DEFAULT_CLUB_OPTIONS
const myOnSaleItems = ref<MyItemVO[]>([])
const selectedItemId = ref('')
const selectedClubId = ref(String(clubs[0].clubId))
const declaredQty = ref(1)
const submitting = ref(false)
const applyError = ref('')

const recentSubmitted = ref<SubmittedRecord[]>([])
const listLoading = ref(false)
const lookupDonationId = ref('')

const routeItemId = computed(() => String(props.itemId ?? route.params.itemId ?? ''))

async function init() {
  if (!auth.isVerifiedStudent) return
  listLoading.value = true
  try {
    const itemsPage = await fetchMyItems({ page: 1, pageSize: 50, status: 1 }).catch(() => ({ list: [] }))
    myOnSaleItems.value = itemsPage.list.filter(item => item.status === 1 && !item.lockKind)
    if (/^\d+$/.test(routeItemId.value)) {
      selectedItemId.value = routeItemId.value
    } else if (myOnSaleItems.value.length && !selectedItemId.value) {
      selectedItemId.value = String(myOnSaleItems.value[0].id)
    }
  } finally {
    listLoading.value = false
  }
}

async function submit() {
  const itemNum = Number(selectedItemId.value)
  const clubNum = Number(selectedClubId.value)
  if (!Number.isSafeInteger(itemNum) || itemNum <= 0) {
    applyError.value = '请选择要捐赠的本人闲置物品'
    return
  }
  if (!Number.isSafeInteger(clubNum) || clubNum <= 0) {
    applyError.value = '请选择接收公益社团'
    return
  }
  if (!Number.isSafeInteger(declaredQty.value) || declaredQty.value < 1) {
    applyError.value = '申报数量须为正整数'
    return
  }
  submitting.value = true
  applyError.value = ''
  try {
    const created = await applyDonation({
      itemId: itemNum,
      clubId: clubNum,
      declaredQty: declaredQty.value,
    })
    recentSubmitted.value.unshift({
      ...created,
      itemId: itemNum,
      clubId: clubNum,
      declaredQty: declaredQty.value,
    })
    emit('toast', `捐赠申请 #${created.donationId} 已提交，请按指引交至社团核验`)
    await init()
  } catch (err) {
    applyError.value = err instanceof ApiError ? err.message : '提交捐赠申请失败'
  } finally {
    submitting.value = false
  }
}

function clubLabel(clubId: number): string {
  return clubs.find(c => c.clubId === clubId)?.clubName ?? `社团 #${clubId}`
}

function openCert(donationId: number) {
  void router.push({
    name: 'donation-cert',
    params: { id: String(donationId) },
  })
}

function openCertByInput() {
  const id = Number(lookupDonationId.value.trim())
  if (!Number.isSafeInteger(id) || id <= 0) {
    emit('toast', '请输入有效的正整数捐赠申请编号')
    return
  }
  openCert(id)
}

function goVerifyPage() {
  void router.push({ name: 'donation-cert', params: { id: 'verify' } })
}

onMounted(() => { void init() })
</script>

<template>
  <div class="container-wide order-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回广场</button>
      <ChevronRight :size="14" />
      <span class="current">闲置快捐通道</span>
    </div>

    <div class="publish-page-header">
      <div>
        <span class="section-eyebrow">FAST DONATION · UI 12</span>
        <h1>校园公益闲置快捐通道</h1>
        <p>向校内公益社团捐赠闲置教材或日用品，现场核验实收数量后颁发可公开验真的电子凭证。</p>
      </div>
      <button type="button" class="btn-outline-blue" @click="goVerifyPage">
        <ShieldCheck :size="16" /> 凭证公开验真（X12）
      </button>
    </div>

    <div v-if="!auth.isVerifiedStudent" class="order-state">
      <Gift :size="36" />
      <h2>请以已认证学生身份提交闲置捐赠</h2>
      <p>提交闲置捐赠后将锁定对应在售物品并流转至校内社团工作台；你仍可点击上方按钮进行公益凭证公开验真。</p>
      <button v-if="auth.isClub || auth.isAdmin" type="button" class="btn-blue" @click="router.push({ name: 'club-donation' })">
        前往社团捐赠工作台 →
      </button>
    </div>

    <div v-else class="order-form-grid">
      <form class="form-card order-form-card" @submit.prevent="submit">
        <div class="form-section-title">
          <span class="form-number">1</span>
          <div><h2>填写捐赠申请（B18）</h2><p>提交后物品将被置为捐赠占用态，社团审核若驳回会自动释放。</p></div>
        </div>

        <div class="field">
          <label for="donItem">待捐闲置物品（本人空闲在售物品） <span>*</span></label>
          <select v-if="myOnSaleItems.length" id="donItem" v-model="selectedItemId">
            <option value="" disabled>选择一件可捐物品</option>
            <option v-for="item in myOnSaleItems" :key="item.id" :value="String(item.id)">
              {{ item.title }}（#{{ item.id }}）
            </option>
          </select>
          <input v-else id="donItem" v-model="selectedItemId" placeholder="填写本人名下在售物品的编号 itemId" />
        </div>

        <div class="field-row">
          <div class="field">
            <label for="donClub">接收公益社团 <span>*</span></label>
            <select id="donClub" v-model="selectedClubId">
              <option v-for="club in clubs" :key="club.clubId" :value="String(club.clubId)">
                {{ club.clubName }}{{ club.campus ? ` · ${club.campus}` : '' }}
              </option>
            </select>
          </div>
          <div class="field">
            <label for="donQty">申报数量 <span>*</span></label>
            <input id="donQty" v-model.number="declaredQty" type="number" min="1" max="999" />
          </div>
        </div>

        <div v-if="applyError" class="form-error" role="alert"><AlertCircle :size="16" /> {{ applyError }}</div>

        <div class="form-submit-actions">
          <button type="button" class="btn-outline-blue" @click="emit('back')">返回</button>
          <button type="submit" class="btn-blue" :disabled="submitting">
            <Loader2 v-if="submitting" :size="16" class="order-spin" /><Check v-else :size="16" /> 提交捐赠申请
          </button>
        </div>
      </form>

      <aside class="order-panel">
        <h2><Gift :size="18" /> 本次提交与凭证直达（B21 / X12）</h2>
        <form style="display: flex; gap: 8px; margin-bottom: 12px;" @submit.prevent="openCertByInput">
          <input v-model="lookupDonationId" placeholder="输入捐赠编号查看/下载电子凭证" style="flex: 1; padding: 8px 10px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
          <button type="submit" class="btn-outline-blue">查看凭证</button>
        </form>
        <div v-if="listLoading" class="order-list-state"><Loader2 :size="20" class="order-spin" /> 同步在售物品…</div>
        <div v-else-if="!recentSubmitted.length" class="order-panel-empty">
          提交捐赠申请后会在此显示申请单号；社团审核通过后可凭单号下载 PDF 电子凭证或使用 verifyToken 公开验真。
        </div>
        <div v-else class="order-list">
          <div v-for="d in recentSubmitted" :key="d.donationId" class="order-list-row" style="cursor: default;">
            <span class="order-list-main">
              <strong>申请 #{{ d.donationId }}（物品 #{{ d.itemId }} → {{ clubLabel(d.clubId) }}）</strong>
              <small>申报 {{ d.declaredQty }} 件 · {{ donationStatusLabel(d.auditStatus) }}</small>
            </span>
            <button type="button" class="btn-outline-blue" @click="openCert(d.donationId)">
              <FileCheck2 :size="15" /> 凭证入口
            </button>
          </div>
        </div>
      </aside>
    </div>
  </div>
</template>
