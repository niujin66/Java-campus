<script setup lang="ts">
import { onMounted } from 'vue'
import { useIdentityReviewQueue } from './useIdentityReviewQueue'

const { queue, selected, remark, busy, error, feedback, load, select, review } = useIdentityReviewQueue()

onMounted(() => void load())
</script>

<template>
  <div class="container-wide identity-review">
    <div class="auth-panel">
      <div class="auth-panel-heading">
        <h1>校园身份复核</h1>
        <button type="button" class="auth-secondary" :disabled="busy" @click="load()">刷新队列</button>
      </div>
      <p v-if="busy || queue" class="auth-hint" role="status">{{ busy ? '处理中…' : `待复核 ${queue?.total} 项` }}</p>
      <p v-if="feedback" class="auth-hint" role="status">{{ feedback }}</p>
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <p v-if="!busy && queue?.total === 0" class="auth-hint">暂无待复核申请。</p>
      <div v-if="queue?.list.length" class="identity-table-wrap">
        <table class="identity-table">
          <thead><tr><th>申请人</th><th>学号</th><th>校园邮箱</th><th>校区</th><th>提交时间</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="entry in queue.list" :key="entry.userId">
              <td>{{ entry.realName || entry.userName }}</td>
              <td>{{ entry.studentNo }}</td><td>{{ entry.campusEmail }}</td><td>{{ entry.campus || '—' }}</td>
              <td>{{ entry.submittedAt?.replace('T', ' ') || '—' }}</td>
              <td><button type="button" class="auth-secondary" :disabled="busy" @click="select(entry)">核对</button></td>
            </tr>
          </tbody>
        </table>
      </div>
      <nav v-if="queue && queue.pages > 1" class="auth-inline" aria-label="复核队列分页">
        <button class="auth-secondary" type="button" :disabled="busy || queue.page <= 1" @click="load(queue.page - 1)">上一页</button>
        <span>第 {{ queue.page }} / {{ queue.pages }} 页</span>
        <button class="auth-secondary" type="button" :disabled="busy || queue.page >= queue.pages" @click="load(queue.page + 1)">下一页</button>
      </nav>
      <form v-if="queue && selected" class="auth-form review-decision" @submit.prevent="review(true)">
        <h2>核对 {{ selected.realName || selected.userName }}</h2>
        <p>{{ selected.studentNo }} · {{ selected.campusEmail }}</p>
        <label class="auth-field">审核意见
          <textarea v-model="remark" :disabled="busy" maxlength="255" rows="3" placeholder="驳回时请填写原因" />
        </label>
        <div class="auth-inline">
          <button class="auth-primary" type="submit" :disabled="busy">通过</button>
          <button class="auth-secondary" type="button" :disabled="busy" @click="review(false)">驳回</button>
          <button class="auth-secondary" type="button" :disabled="busy" @click="select(null)">取消</button>
        </div>
      </form>
    </div>
  </div>
</template>
