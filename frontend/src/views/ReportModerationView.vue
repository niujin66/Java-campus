<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { creditReasons, getReports, handleReport, reportTypes, type CaseView, type Page } from '../api/creditModeration'
import { ApiError } from '../api/http'

const queue = ref<Page<CaseView>>()
const busy = ref(false)
const error = ref('')
const notice = ref('')
const status = ref<number | ''>(0)
const type = ref('')
const openId = ref<number>()
const decision = ref('')
const remark = ref('')
const statuses = ['待处理', '已处置', '已驳回']
const decisionLabels: Record<string, string> = {
  takedown: '下架物品', deduct: '扣除 15 分', restrict_publish: '限制发布',
  ban: '封禁账号', reject: '驳回', refund: '退回原扣分',
}

async function load(page = 1) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  openId.value = undefined
  try {
    const result = await getReports(page, status.value === '' ? undefined : status.value, type.value || undefined)
    queue.value = result
  } catch (failure) {
    queue.value = undefined
    error.value = (failure as Error).message
  } finally {
    busy.value = false
  }
}

function open(row: CaseView) {
  openId.value = row.reportId
  decision.value = ''
  remark.value = ''
  notice.value = ''
  error.value = ''
}

function decisions(row: CaseView) {
  return row.reportType === 'APPEAL' ? ['refund', 'reject'] : ['takedown', 'deduct', 'restrict_publish', 'ban', 'reject']
}

async function decide(row: CaseView) {
  if (busy.value || !decision.value) return
  busy.value = true
  error.value = ''
  try {
    await handleReport(row.reportId, decision.value, remark.value.trim())
    notice.value = `工单 #${row.reportId} 已处理。`
    busy.value = false
    await load(queue.value?.page)
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 2005) {
      busy.value = false
      await load(queue.value?.page)
    }
    error.value = (failure as Error).message
  } finally {
    busy.value = false
  }
}

onMounted(() => load())
</script>

<template>
  <div class="container-wide identity-review governance">
    <section class="auth-panel">
      <div class="auth-panel-heading"><h1>举报与积分申诉</h1><button type="button" class="auth-secondary" :disabled="busy" @click="load(queue?.page)">刷新队列</button></div>
      <form class="auth-inline" @submit.prevent="load()">
        <label for="moderation-status">工单状态</label>
        <select id="moderation-status" v-model="status" :disabled="busy"><option value="">全部状态</option><option v-for="(label, value) in statuses" :key="value" :value="value">{{ label }}</option></select>
        <label for="moderation-type">类型</label>
        <select id="moderation-type" v-model="type" :disabled="busy"><option value="">全部类型</option><option v-for="(label, value) in reportTypes" :key="value" :value="value">{{ label }}</option></select>
        <button class="auth-secondary" type="submit" :disabled="busy">筛选</button>
      </form>
      <p v-if="busy" role="status">正在处理…</p>
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <p v-if="notice" role="status">{{ notice }}</p>
      <p v-if="queue && !queue.list.length">该筛选条件下暂无工单。</p>
      <ul v-if="queue?.list.length" class="governance-list">
        <li v-for="row in queue.list" :key="row.reportId">
          <div class="auth-panel-heading">
            <div>
              <strong>#{{ row.reportId }} · {{ reportTypes[row.reportType] ?? row.reportType }} · {{ statuses[row.handleStatus] }}</strong>
              <p>提交人 #{{ row.reporterId }}<span v-if="row.itemId"> · 物品 #{{ row.itemId }} {{ row.itemTitle }}</span><span v-if="row.itemOwnerId"> · 物主 #{{ row.itemOwnerId }}</span><span v-if="row.createTime"> · {{ row.createTime.replace('T', ' ') }}</span></p>
              <p v-if="row.reportType === 'APPEAL'">
                原流水 #{{ row.refId }}
                <span v-if="row.originalDelta !== null"> · {{ row.originalDelta }} 分 · {{ creditReasons[row.originalReason ?? ''] ?? row.originalReason }}</span>
                <span v-if="row.originalBusinessRef"> · 关联业务 #{{ row.originalBusinessRef }}</span>
              </p>
            </div>
            <button v-if="row.handleStatus === 0" class="auth-secondary" type="button" :disabled="busy" @click="open(row)">处理工单 #{{ row.reportId }}</button>
          </div>
          <p>{{ row.reportContent }}</p>
          <p v-if="row.decision">{{ decisionLabels[row.decision] }} · {{ row.handleTime }}</p>
          <p v-if="row.handleRemark">{{ row.handleRemark }}</p>
          <form v-if="openId === row.reportId" class="governance-form" @submit.prevent="decide(row)">
            <label :for="'decision-' + row.reportId">选择处置</label>
            <select :id="'decision-' + row.reportId" v-model="decision" :disabled="busy" required><option value="">请选择</option><option v-for="action in decisions(row)" :key="action" :value="action">{{ decisionLabels[action] }}</option></select>
            <p v-if="decision === 'deduct'" role="status">确认后将扣除物主 #{{ row.itemOwnerId }} 的 15 分。请核对物品和举报内容。</p>
            <p v-else-if="decision === 'refund' && row.originalDelta != null" role="status">确认后将向申诉人 #{{ row.reporterId }} 退回 {{ -row.originalDelta }} 分。</p>
            <p v-else-if="decision === 'ban' || decision === 'restrict_publish'" role="status">
              处置对象为物主 #{{ row.itemOwnerId }}。{{ decision === 'ban' ? '封禁后该账号将无法登录。' : '限制后该账号将无法发布新物品。' }}
            </p>
            <label :for="'remark-' + row.reportId">处理说明</label>
            <textarea :id="'remark-' + row.reportId" v-model="remark" :disabled="busy" rows="3" maxlength="230" />
            <div class="auth-inline"><button class="auth-primary" :disabled="busy || !decision">确认处置</button><button type="button" class="auth-secondary" :disabled="busy" @click="openId = undefined">取消</button></div>
          </form>
        </li>
      </ul>
      <nav v-if="queue && queue.pages > 1" class="auth-inline" aria-label="工单分页">
        <button class="auth-secondary" :disabled="busy || queue.page <= 1" @click="load(queue.page - 1)">上一页</button>
        <span>{{ queue.page }} / {{ queue.pages }}</span>
        <button class="auth-secondary" :disabled="busy || queue.page >= queue.pages" @click="load(queue.page + 1)">下一页</button>
      </nav>
    </section>
  </div>
</template>
