<script setup lang="ts">
import { computed, ref } from 'vue'
import { createReport, reportTypes } from '../api/creditModeration'

const props = defineProps<{ itemId: number }>()
const types = computed(() => Object.entries(reportTypes).filter(([type]) => type !== 'APPEAL'))
const open = ref(false)
const reportType = ref('MISLEADING')
const content = ref('')
const busy = ref(false)
const error = ref('')
const reportId = ref<number>()

async function submit() {
  if (!content.value.trim() || busy.value) return
  busy.value = true
  error.value = ''
  try {
    const result = await createReport(props.itemId, reportType.value, content.value.trim())
    reportId.value = result.reportId
    open.value = false
    content.value = ''
  } catch (failure) {
    error.value = (failure as Error).message
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <section class="auth-panel governance" aria-label="举报商品">
    <p v-if="reportId" role="status">举报 #{{ reportId }} 已提交，等待管理员处理。</p>
    <button v-else-if="!open" type="button" class="auth-secondary" @click="open = true">举报物品 #{{ itemId }}</button>
    <form v-if="open" class="governance-form" @submit.prevent="submit">
      <label for="item-report-type">举报原因</label>
      <select id="item-report-type" v-model="reportType">
        <option v-for="[type, label] in types" :key="type" :value="type">{{ label }}</option>
      </select>
      <label for="item-report-content">举报说明</label>
      <textarea id="item-report-content" v-model="content" maxlength="500" rows="3" required />
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <div class="auth-inline">
        <button type="submit" class="auth-primary" :disabled="busy || !content.trim()">提交举报</button>
        <button type="button" class="auth-secondary" :disabled="busy" @click="open = false; error = ''">取消</button>
      </div>
    </form>
  </section>
</template>
