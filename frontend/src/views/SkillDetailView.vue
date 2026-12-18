<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  AlertCircle, ArrowLeft, BadgeCheck, Check, ChevronRight, HandHeart, Loader2, MapPin, Send, Sparkles, UserRound,
} from 'lucide-vue-next'
import { ApiError } from '../api/http'
import { fetchSkillDetail, inviteSkill, skillTypeLabel, type SkillDetail } from '../api/skill'

const props = defineProps<{ skillId?: string | number }>()
const emit = defineEmits<{ back: []; toast: [text: string] }>()
const route = useRoute()
const router = useRouter()

const skill = ref<SkillDetail | null>(null)
const loading = ref(false)
const loadError = ref('')

const message = ref('')
const requestKey = ref(createKey())
const inviting = ref(false)
const inviteError = ref('')
const invitedResult = ref<{ notifyId: number; decision: string } | null>(null)

const activeSkillId = computed(() => Number(props.skillId ?? route.params.id ?? 0))

function createKey(): string {
  return globalThis.crypto?.randomUUID?.() ?? `skill-inv-${Date.now().toString(36)}`
}

async function load() {
  if (!Number.isSafeInteger(activeSkillId.value) || activeSkillId.value <= 0) {
    loadError.value = '无效的技能编号'
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    skill.value = await fetchSkillDetail(activeSkillId.value)
  } catch (err) {
    skill.value = null
    loadError.value = err instanceof ApiError ? err.message : '技能详情加载失败'
  } finally {
    loading.value = false
  }
}

async function sendInvite() {
  if (!skill.value || inviting.value) return
  inviting.value = true
  inviteError.value = ''
  try {
    const res = await inviteSkill({
      skillId: skill.value.skillId,
      message: message.value.trim() || undefined,
      requestKey: requestKey.value,
    })
    invitedResult.value = res
    requestKey.value = createKey()
    emit('toast', '技能互换邀约已发送至对方消息中心')
  } catch (err) {
    inviteError.value = err instanceof ApiError ? err.message : '发送邀约失败'
  } finally {
    inviting.value = false
  }
}

function goMessages() {
  void router.push({ name: 'messages' })
}

onMounted(() => { void load() })
watch(activeSkillId, () => {
  invitedResult.value = null
  void load()
})
</script>

<template>
  <div class="container-wide order-page">
    <div class="detail-breadcrumb">
      <button type="button" @click="emit('back')"><ArrowLeft :size="17" /> 返回技能大厅</button>
      <ChevronRight :size="14" />
      <span class="current">{{ skill?.skillName || `技能 #${activeSkillId}` }}</span>
    </div>

    <div v-if="loading" class="order-state"><Loader2 :size="26" class="order-spin" /><p>正在加载技能详情…</p></div>
    <div v-else-if="loadError" class="order-state" role="alert">
      <AlertCircle :size="28" />
      <h2>无法查看该技能</h2>
      <p>{{ loadError }}</p>
      <button class="btn-outline-blue" type="button" @click="emit('back')">返回大厅</button>
    </div>

    <template v-else-if="skill">
      <div class="order-detail-head">
        <div>
          <span class="section-eyebrow">SKILL DETAIL · UI 11</span>
          <h1>{{ skill.skillName }}</h1>
          <p>{{ skillTypeLabel(skill.skillType) }} · 熟练度：{{ skill.level || '未标注' }}</p>
        </div>
        <div class="order-head-badges">
          <span v-if="skill.complementary" class="order-status done"><Sparkles :size="14" /> 高度互补</span>
          <span class="role-chip"><UserRound :size="14" /> {{ skill.publisherName || '校园同学' }}</span>
        </div>
      </div>

      <div class="order-detail-grid">
        <section class="order-panel">
          <h2><HandHeart :size="18" /> 技能与期望说明</h2>
          <dl class="order-facts">
            <div><dt>发布人</dt><dd>{{ skill.publisherName || '—' }}（诚信分 {{ skill.creditScore ?? '—' }}）</dd></div>
            <div><dt>所在校区</dt><dd><MapPin :size="14" /> {{ skill.campus || '中南大学' }}</dd></div>
            <div><dt>期望交换技能</dt><dd>{{ skill.expectSkill || '具体可协商' }}</dd></div>
            <div><dt>详细说明</dt><dd>{{ skill.description || '对方暂未补充更多文字说明。' }}</dd></div>
          </dl>
        </section>

        <section class="order-panel">
          <h2><BadgeCheck :size="18" /> 供需互补匹配分析</h2>
          <ul v-if="skill.complementaryReasons.length" class="appoint-note-list">
            <li v-for="(reason, idx) in skill.complementaryReasons" :key="idx">{{ reason }}</li>
          </ul>
          <p v-else class="order-panel-empty">
            暂未命中直接供需互补项（仅双方供需方向相反且技能关键词匹配时判定为互补）。
          </p>
        </section>
      </div>

      <section class="form-card" style="margin-top: 20px;">
        <div class="form-section-title">
          <span class="form-number">⇄</span>
          <div><h2>发起纯技能互换邀约（B17）</h2><p>纯技能邀约将进入对方消息中心，不占用物品库存；同一 requestKey 幂等防重。</p></div>
        </div>
        <div class="field">
          <label for="inviteMsg">邀约留言</label>
          <textarea id="inviteMsg" v-model="message" rows="3" maxlength="300" placeholder="说明你想交换的时间、地点与自己能提供的帮助" />
        </div>
        <div v-if="inviteError" class="form-error" role="alert"><AlertCircle :size="16" /> {{ inviteError }}</div>
        <div v-if="invitedResult" class="order-success" role="status">
          <Check :size="16" /> 已发出邀约（通知编号 #{{ invitedResult.notifyId }}，状态 {{ invitedResult.decision }}）。
          <button type="button" class="btn-outline-blue" style="margin-left: 12px;" @click="goMessages">前往消息中心</button>
        </div>
        <div class="form-submit-actions">
          <button type="button" class="btn-outline-blue" @click="emit('back')">返回大厅</button>
          <button type="button" class="btn-blue" :disabled="inviting" @click="sendInvite">
            <Loader2 v-if="inviting" :size="16" class="order-spin" /><Send v-else :size="16" /> 发送技能邀约
          </button>
        </div>
      </section>
    </template>
  </div>
</template>
