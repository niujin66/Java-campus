<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import { auditItems, getPendingItems, type PendingItemsPage } from '../api/itemAudit'
import { ApiError } from '../api/http'

const queue = shallowRef<PendingItemsPage | null>(null)
const selected = ref<number[]>([])
const campusInput = ref('')
const campus = ref('')
const reason = ref('')
const rejecting = ref(false)
const busy = ref(false)
const error = ref('')
const feedback = ref('')
const allSelected = computed(() => selected.value.length > 0 && selected.value.length === queue.value?.list.length)
let page = 1

async function fetchPage() {
  try {
    queue.value = await getPendingItems(page, campus.value)
    page = queue.value.page
  } catch {
    queue.value = null
    error.value = '待审队列加载失败，请刷新后重试。'
  }
}

function clearSelection() {
  selected.value = []
  rejecting.value = false
  reason.value = ''
}

async function load(target = page) {
  if (busy.value) return
  busy.value = true
  page = target
  clearSelection()
  error.value = ''
  try {
    await fetchPage()
  } finally {
    busy.value = false
  }
}

function search() {
  if (busy.value) return
  campus.value = campusInput.value.trim()
  feedback.value = ''
  void load(1)
}

function togglePage() {
  selected.value = allSelected.value ? [] : queue.value?.list.map(item => item.itemId) ?? []
}

async function decide(pass: boolean) {
  if (!queue.value || selected.value.length === 0 || busy.value) return
  if (!pass && !reason.value.trim()) {
    error.value = '请填写驳回原因。'
    return
  }
  busy.value = true
  error.value = ''
  feedback.value = ''
  try {
    try {
      const outcome = await auditItems(selected.value, pass, pass ? '' : reason.value.trim())
      feedback.value = pass ? `已通过 ${outcome.updated} 件物品` : `已驳回 ${outcome.updated} 件物品`
    } catch (failure) {
      if (!(failure instanceof ApiError && failure.code === 2005)) {
        error.value = failure instanceof Error ? failure.message : '审核未完成，请重试。'
        return
      }
      feedback.value = '队列已变化，本批次未提交。请重新勾选。'
    }
    clearSelection()
    await fetchPage()
  } finally {
    busy.value = false
  }
}

onMounted(() => void load())
</script>

<template>
  <section class="container-wide identity-review">
    <div class="auth-panel">
      <div class="auth-panel-heading">
        <h1>物品审核</h1>
        <button type="button" class="auth-secondary" :disabled="busy" @click="load()">刷新队列</button>
      </div>
      <form class="auth-form" @submit.prevent="search">
        <div class="auth-inline">
          <label class="auth-field">校区
            <input v-model="campusInput" maxlength="30" :disabled="busy" placeholder="全部校区">
          </label>
          <button class="auth-secondary" type="submit" :disabled="busy">筛选</button>
        </div>
      </form>
      <p v-if="busy || queue" class="auth-hint" role="status">{{ busy ? '处理中…' : `待审核 ${queue?.total} 件` }}</p>
      <p v-if="feedback" class="auth-hint" role="status">{{ feedback }}</p>
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <p v-if="!busy && queue?.total === 0" class="auth-hint">当前筛选范围内暂无待审物品。</p>
      <div v-if="queue?.list.length" class="identity-table-wrap">
        <table class="identity-table item-audit-table">
          <thead>
            <tr>
              <th scope="col"><input type="checkbox" aria-label="选中本页全部物品" :checked="allSelected"
                                     :disabled="busy" @change="togglePage"></th>
              <th scope="col">物品</th><th scope="col">校区</th><th scope="col">方式</th><th scope="col">发布时间</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in queue.list" :key="item.itemId">
              <td><input v-model="selected" type="checkbox" :value="item.itemId" :disabled="busy" :aria-label="`选择 ${item.title}`"></td>
              <td>
                <div class="item-audit-summary">
                  <a v-if="item.coverUrl?.startsWith('/upload/')" :href="item.coverUrl" target="_blank" rel="noopener"
                     :aria-label="`查看 ${item.title} 的封面`"><img :src="item.coverUrl" alt="" loading="lazy"></a>
                  <div>
                    <strong>{{ item.title }}</strong>
                    <small>物品 #{{ item.itemId }} · 发布人 #{{ item.ownerId }}</small>
                    <details v-if="item.description"><summary>查看描述</summary><p>{{ item.description }}</p></details>
                  </div>
                </div>
              </td>
              <td>{{ item.campus || '—' }}</td>
              <td>{{ item.listingKind === 'wanted' ? '加急求购' : item.tradeMode === 'consign' ? `寄售 ¥${item.price?.toFixed(2) ?? '—'}` : '交换' }}</td>
              <td>{{ item.createTime?.replace('T', ' ') || '—' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <nav v-if="queue && queue.pages > 1" class="auth-inline" aria-label="物品审核分页">
        <button class="auth-secondary" type="button" :disabled="busy || queue.page <= 1" @click="load(queue.page - 1)">上一页</button>
        <span>第 {{ queue.page }} / {{ queue.pages }} 页</span>
        <button class="auth-secondary" type="button" :disabled="busy || queue.page >= queue.pages" @click="load(queue.page + 1)">下一页</button>
      </nav>
      <div v-if="selected.length && queue" class="review-decision">
        <div class="auth-inline">
          <span>已选 {{ selected.length }} 件</span>
          <button class="auth-primary" type="button" :disabled="busy" @click="decide(true)">批量通过</button>
          <button v-if="!rejecting" class="auth-secondary" type="button" :disabled="busy" @click="rejecting = true">批量驳回</button>
        </div>
        <form v-if="rejecting" class="auth-form item-audit-rejection" @submit.prevent="decide(false)">
          <label class="auth-field">驳回原因
            <textarea v-model="reason" maxlength="255" rows="3" required :disabled="busy" />
          </label>
          <div class="auth-inline">
            <button class="auth-primary" type="submit" :disabled="busy">确认驳回</button>
            <button class="auth-secondary" type="button" :disabled="busy" @click="rejecting = false; reason = ''">取消</button>
          </div>
        </form>
      </div>
    </div>
  </section>
</template>

<style scoped>
.item-audit-table input[type="checkbox"] { width: 1rem; height: 1rem; accent-color: var(--brand); }
.item-audit-summary { display: flex; align-items: flex-start; gap: 0.75rem; }
.item-audit-summary small { display: block; color: var(--ink-secondary); }
.item-audit-summary img { width: 3rem; height: 3rem; object-fit: cover; border-radius: var(--radius-md); }
.item-audit-summary details p { overflow-wrap: anywhere; white-space: pre-wrap; }
.item-audit-rejection { margin-top: 1rem; }
</style>
