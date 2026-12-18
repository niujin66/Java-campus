<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  AlertCircle, ArrowLeft, Check, ChevronRight, HandHeart, Loader2, Plus, Power, Search, Sparkles, UserRound,
} from 'lucide-vue-next'
import { ApiError } from '../api/http'
import {
  closeSkill, fetchSkillList, fetchSkillQuota, publishSkill, skillTypeLabel,
  type SkillQuota, type SkillSummary,
} from '../api/skill'
import { useAuthStore } from '../stores/auth'

const emit = defineEmits<{ back: []; toast: [text: string] }>()
const router = useRouter()
const auth = useAuthStore()

const skillTypeFilter = ref<number | null>(null)
const levelFilter = ref('')
const onlyComplementary = ref(false)
const keyword = ref('')
const page = ref(1)
const pages = ref(1)
const total = ref(0)
const list = ref<SkillSummary[]>([])
const loading = ref(false)
const loadError = ref('')

const quota = ref<SkillQuota>({ offerUsed: 0, offerLimit: 3, wantedUsed: 0, wantedLimit: 3 })
const showPublish = ref(false)
const formName = ref('')
const formType = ref<1 | 2>(1)
const formLevel = ref('熟练')
const formExpect = ref('')
const formDesc = ref('')
const publishing = ref(false)
const publishError = ref('')
const closingId = ref<number | null>(null)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    const res = await fetchSkillList({
      page: page.value,
      pageSize: 12,
      keyword: keyword.value.trim() || undefined,
      skillType: skillTypeFilter.value ?? undefined,
      level: levelFilter.value || undefined,
      onlyComplementary: onlyComplementary.value && auth.isLoggedIn ? true : undefined,
    })
    list.value = res.list
    total.value = res.total
    pages.value = Math.max(1, res.pages || 1)
  } catch (err) {
    loadError.value = err instanceof ApiError ? err.message : '技能列表加载失败'
  } finally {
    loading.value = false
  }
}

async function loadMyQuota() {
  if (!auth.isVerifiedStudent) return
  try {
    quota.value = await fetchSkillQuota()
  } catch {
    quota.value = { offerUsed: 0, offerLimit: 3, wantedUsed: 0, wantedLimit: 3 }
  }
}

function applyFilter(nextType: number | null) {
  skillTypeFilter.value = nextType
  page.value = 1
  void load()
}

function toggleComplementary() {
  if (!auth.isLoggedIn) {
    emit('toast', '登录后即可按本人技能自动筛选互补对象')
    return
  }
  onlyComplementary.value = !onlyComplementary.value
  page.value = 1
  void load()
}

function openSkill(skillId: number) {
  if (!auth.isLoggedIn) {
    emit('toast', '查看技能互补详情与发起邀约请先登录')
    void router.push({ name: 'login', query: { redirect: `/skills/${skillId}` } })
    return
  }
  void router.push({ name: 'skill-detail', params: { id: String(skillId) } })
}

async function handleClose(skillId: number) {
  if (closingId.value) return
  closingId.value = skillId
  try {
    await closeSkill(skillId)
    emit('toast', `技能 #${skillId} 已关闭，已释放对应配额`)
    await Promise.all([load(), loadMyQuota()])
  } catch (err) {
    emit('toast', err instanceof ApiError ? err.message : '关闭技能失败')
  } finally {
    closingId.value = null
  }
}

async function submitPublish() {
  if (!formName.value.trim()) {
    publishError.value = '请填写技能名称'
    return
  }
  publishing.value = true
  publishError.value = ''
  try {
    await publishSkill({
      skillName: formName.value.trim(),
      skillType: formType.value,
      level: formLevel.value,
      expectSkill: formExpect.value.trim() || undefined,
      description: formDesc.value.trim() || undefined,
    })
    formName.value = ''
    formExpect.value = ''
    formDesc.value = ''
    showPublish.value = false
    emit('toast', '技能发布成功')
    await Promise.all([load(), loadMyQuota()])
  } catch (err) {
    publishError.value = err instanceof ApiError ? err.message : '发布技能失败'
  } finally {
    publishing.value = false
  }
}

onMounted(() => {
  void load()
  void loadMyQuota()
})
</script>

<template>
  <div class="container-wide order-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回广场</button>
      <ChevronRight :size="14" />
      <span class="current">技能交换大厅</span>
    </div>

    <div class="publish-page-header">
      <div>
        <span class="section-eyebrow">SKILL EXCHANGE · UI 10</span>
        <h1>校园技能互补交换大厅</h1>
        <p>发布你擅长的或需要的技能，同方向有效技能上限 3 条；系统自动匹配供需互补对象。</p>
      </div>
      <div class="skill-head-actions">
        <span v-if="auth.isVerifiedStudent" class="publish-status">
          我能提供 {{ quota.offerUsed }}/{{ quota.offerLimit }} · 我需要 {{ quota.wantedUsed }}/{{ quota.wantedLimit }}
        </span>
        <button v-if="auth.isVerifiedStudent" type="button" class="btn-blue" @click="showPublish = !showPublish">
          <Plus :size="16" /> {{ showPublish ? '收起表单' : '发布技能' }}
        </button>
      </div>
    </div>

    <form v-if="showPublish" class="form-card" style="margin-bottom: 20px;" @submit.prevent="submitPublish">
      <div class="form-section-title">
        <span class="form-number">+</span>
        <div><h2>发布技能</h2><p>每个方向（提供 / 需要）有效技能最多 3 条（超限返回 2006）。</p></div>
      </div>
      <div class="field-row">
        <div class="field">
          <label for="skillName">技能名称 <span>*</span></label>
          <input id="skillName" v-model="formName" maxlength="50" placeholder="例如：高数重点梳理 / PPT排版 / 吉他入门" />
        </div>
        <div class="field">
          <label for="skillType">供需方向 <span>*</span></label>
          <select id="skillType" v-model="formType">
            <option :value="1">我能提供（供给）</option>
            <option :value="2">我需要（求助）</option>
          </select>
        </div>
        <div class="field">
          <label for="skillLevel">熟练度</label>
          <select id="skillLevel" v-model="formLevel">
            <option value="入门">入门</option>
            <option value="熟练">熟练</option>
            <option value="精通">精通</option>
          </select>
        </div>
      </div>
      <div class="field-row">
        <div class="field">
          <label for="expectSkill">期望交换的技能</label>
          <input id="expectSkill" v-model="formExpect" maxlength="100" placeholder="例如：英语口语陪练 / 摄影修图" />
        </div>
        <div class="field">
          <label for="skillDesc">技能说明</label>
          <input id="skillDesc" v-model="formDesc" maxlength="500" placeholder="说明可约时间、地点和擅长内容" />
        </div>
      </div>
      <div v-if="publishError" class="form-error" role="alert"><AlertCircle :size="16" /> {{ publishError }}</div>
      <div class="form-submit-actions">
        <button type="button" class="btn-outline-blue" @click="showPublish = false">取消</button>
        <button type="submit" class="btn-blue" :disabled="publishing">
          <Loader2 v-if="publishing" :size="16" class="order-spin" /><Check v-else :size="16" /> 提交发布
        </button>
      </div>
    </form>

    <div class="order-filter-bar" style="justify-content: space-between; flex-wrap: wrap;">
      <div style="display: flex; gap: 8px; flex-wrap: wrap;">
        <button type="button" :class="{ active: skillTypeFilter === null }" @click="applyFilter(null)">全部方向</button>
        <button type="button" :class="{ active: skillTypeFilter === 1 }" @click="applyFilter(1)">我能提供</button>
        <button type="button" :class="{ active: skillTypeFilter === 2 }" @click="applyFilter(2)">我需要</button>
        <button type="button" :class="{ active: onlyComplementary }" @click="toggleComplementary">
          <Sparkles :size="14" /> 只看互补
        </button>
      </div>
      <form style="display: flex; gap: 8px; flex-wrap: wrap;" @submit.prevent="page = 1; load()">
        <select v-model="levelFilter" style="padding: 8px 10px; border: 1px solid var(--border); border-radius: var(--radius-sm);" @change="page = 1; load()">
          <option value="">全部熟练度</option>
          <option value="入门">入门</option>
          <option value="熟练">熟练</option>
          <option value="精通">精通</option>
        </select>
        <input v-model="keyword" placeholder="搜索技能名称或期望" style="padding: 8px 12px; border: 1px solid var(--border); border-radius: var(--radius-sm);" />
        <button type="submit" class="btn-outline-blue"><Search :size="15" /> 搜索</button>
      </form>
    </div>

    <div v-if="loading" class="order-state"><Loader2 :size="26" class="order-spin" /><p>正在加载技能…</p></div>
    <div v-else-if="loadError" class="form-error" role="alert"><AlertCircle :size="16" /> {{ loadError }}</div>
    <div v-else-if="!list.length" class="order-state"><HandHeart :size="34" /><p>暂无符合条件的技能，快来发布第一条吧。</p></div>
    <div v-else class="order-detail-grid">
      <article v-for="item in list" :key="item.skillId" class="order-panel" style="cursor: pointer;" @click="openSkill(item.skillId)">
        <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px;">
          <span class="order-settlement" :class="{ skill: item.skillType === 1 }">{{ skillTypeLabel(item.skillType) }}</span>
          <small style="color: var(--ink-muted);">{{ item.level || '校园技能' }}</small>
        </div>
        <h2 style="margin-bottom: 6px;">{{ item.skillName }}</h2>
        <div style="display: flex; justify-content: space-between; font-size: 12px; color: var(--ink-muted);">
          <span><UserRound :size="13" /> 发布同学 #{{ item.userId }}</span>
          <span>编号 #{{ item.skillId }}</span>
        </div>
        <div style="margin-top: 12px; display: flex; justify-content: space-between; align-items: center;">
          <span style="font-size: 13px; color: var(--blue); font-weight: 600;">
            <Sparkles :size="14" /> 查看互补匹配与详情 →
          </span>
          <button
            v-if="auth.user?.userId === item.userId && item.status === 1"
            type="button"
            class="btn-outline-blue"
            style="padding: 4px 10px; font-size: 12px;"
            :disabled="closingId === item.skillId"
            @click.stop="handleClose(item.skillId)"
          >
            <Power :size="13" /> 关闭
          </button>
        </div>
      </article>
    </div>

    <div v-if="total > 0" class="order-pager">
      <span>共 {{ total }} 条技能</span>
      <div class="order-pager-buttons">
        <button class="btn-outline-blue" type="button" :disabled="page <= 1" @click="page--; load()">上一页</button>
        <strong>{{ page }} / {{ pages }}</strong>
        <button class="btn-outline-blue" type="button" :disabled="page >= pages" @click="page++; load()">下一页</button>
      </div>
    </div>
  </div>
</template>
