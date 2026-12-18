<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getPendingCampusAuth, reviewCampusAuth, type AuthReviewEntry } from '../api/auth'
import { ApiError } from '../api/http'

const entries = ref<AuthReviewEntry[]>([])
const page = ref(1)
const pages = ref(0)
const total = ref(0)
const selected = ref<AuthReviewEntry | null>(null)
const remark = ref('')
const busy = ref(false)
const error = ref('')
const feedback = ref('')

async function fetchPage(target: number) {
  const result = await getPendingCampusAuth(target)
  entries.value = result.list
  page.value = result.page
  pages.value = result.pages
  total.value = result.total
}

async function load(target = page.value) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await fetchPage(target)
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '加载队列失败'
  } finally {
    busy.value = false
  }
}

function select(entry: AuthReviewEntry) {
  selected.value = entry
  feedback.value = ''
  error.value = ''
  remark.value = ''
}

async function review(pass: boolean) {
  if (!selected.value || busy.value) return
  if (!pass && !remark.value.trim()) {
    error.value = '请填写驳回原因'
    return
  }
  const entry = selected.value
  busy.value = true
  error.value = ''
  feedback.value = ''
  try {
    await reviewCampusAuth(entry, pass, remark.value.trim())
    selected.value = null
    feedback.value = pass ? '已通过身份核对' : '已驳回身份申请'
    await fetchPage(page.value)
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '身份复核失败'
    if (failure instanceof ApiError && failure.code === 2005) {
      selected.value = null
      try {
        await fetchPage(page.value)
      } catch {
        error.value = '此申请已处理，队列暂时无法刷新。'
      }
    }
  } finally {
    busy.value = false
  }
}

onMounted(() => void load())
</script>

<template>
  <div class="container-wide identity-review">
    <div class="auth-panel">
      <div class="auth-panel-heading">
        <h1>校园身份复核</h1>
        <button type="button" class="auth-secondary" :disabled="busy" @click="load()">刷新队列</button>
      </div>
      <p class="auth-hint" role="status">{{ busy ? '处理中…' : `待复核 ${total} 项` }}</p>
      <p v-if="feedback" class="auth-hint" role="status">{{ feedback }}</p>
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <p v-if="!busy && !entries.length && !error" class="auth-hint">暂无待复核申请。</p>
      <div v-if="entries.length" class="identity-table-wrap">
        <table class="identity-table">
          <thead><tr><th>申请人</th><th>学号</th><th>校园邮箱</th><th>校区</th><th>提交时间</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="entry in entries" :key="entry.userId">
              <td>{{ entry.realName || entry.userName }}</td>
              <td>{{ entry.studentNo }}</td><td>{{ entry.campusEmail }}</td><td>{{ entry.campus || '—' }}</td>
              <td>{{ entry.submittedAt?.replace('T', ' ') || '—' }}</td>
              <td><button type="button" class="auth-secondary" :disabled="busy" @click="select(entry)">核对</button></td>
            </tr>
          </tbody>
        </table>
      </div>
      <nav v-if="pages > 1" class="auth-inline" aria-label="复核队列分页">
        <button class="auth-secondary" type="button" :disabled="busy || page <= 1" @click="load(page - 1)">上一页</button>
        <span>第 {{ page }} / {{ pages }} 页</span>
        <button class="auth-secondary" type="button" :disabled="busy || page >= pages" @click="load(page + 1)">下一页</button>
      </nav>
      <form v-if="selected" class="auth-form review-decision" @submit.prevent="review(true)">
        <h2>核对 {{ selected.realName || selected.userName }}</h2>
        <p>{{ selected.studentNo }} · {{ selected.campusEmail }}</p>
        <label class="auth-field">审核意见
          <textarea v-model="remark" maxlength="255" rows="3" placeholder="驳回时请填写原因" />
        </label>
        <div class="auth-inline">
          <button class="auth-primary" type="submit" :disabled="busy">通过</button>
          <button class="auth-secondary" type="button" :disabled="busy" @click="review(false)">驳回</button>
          <button class="auth-secondary" type="button" :disabled="busy" @click="selected = null">取消</button>
        </div>
      </form>
    </div>
  </div>
</template>
