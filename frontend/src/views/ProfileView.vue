<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import type { Component } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowLeftRight, ArrowUpRight, BadgeCheck, CalendarDays, ChevronRight, Gift, KeyRound,
  MapPin, Package, Pencil, RefreshCw, Save, ShieldCheck, Sparkles, X,
} from 'lucide-vue-next'
import CampusAuthForm from '../components/CampusAuthForm.vue'
import { useAuthStore } from '../stores/auth'
import { fetchMyItems, formatDateTime, itemStatusLabel, type MyItemVO } from '../api/item'
import {
  changePassword, fetchCreditSummary, fetchMyActivities, fetchMyDonations, fetchMyOrders,
  fetchMySkills, fetchProfile, updateProfile,
  type ActivityRecord, type DonationRecord, type OrderRecord, type PageResultVO,
  type SkillRecord, type UserCreditVO, type UserProfileVO,
} from '../api/user'

/**
 * 页面 19「个人中心与安全设置」。
 *
 * <p>数据来源：B43（档案 + 三项统计）、B45（白名单四字段更新）、B44（安全改密）、
 * X06（信用总分 / 等级刻度 / 近几笔流水，跳转 14 页）。
 * 下方五个页签分别对接 B06（我的发布）、B12（我的流转）与捐赠 / 技能 / 活动的「我的」接口；
 * 缺失模块的接口不可用时以错误态展示，不伪造数据。
 */
const auth = useAuthStore()
const router = useRouter()

const profile = ref<UserProfileVO | null>(null)
const credit = ref<UserCreditVO | null>(null)
const loading = ref(false)
const error = ref('')
const feedback = ref('')

const canEdit = computed(() => !!auth.user && (auth.user.role !== 'student' || auth.isVerifiedStudent))
const displayName = computed(
  () => profile.value?.realName || profile.value?.nickname || auth.user?.username || '校园用户',
)
const avatarText = computed(() => displayName.value.slice(0, 1))
const roleLabel = computed(() => {
  const role = profile.value?.role ?? auth.user?.role
  if (role === 'admin') return '管理员'
  if (role === 'club') return '公益社团'
  return '学生'
})
const authStatusLabel = computed(() => {
  const status = profile.value?.authStatus
  if (status === 1) return '已通过'
  if (status === 2) return '未通过'
  if (auth.user?.authPending) return '待人工复核'
  return '未认证'
})

/* ------------------------------ 资料编辑 B45 ------------------------------ */

const editing = ref(false)
const saveBusy = ref(false)
const editForm = reactive({ realName: '', college: '', campus: '', contact: '' })

function startEdit() {
  if (!profile.value) return
  editForm.realName = profile.value.realName ?? ''
  editForm.college = profile.value.college ?? ''
  editForm.campus = profile.value.campus ?? ''
  editForm.contact = profile.value.contact ?? ''
  editing.value = true
  feedback.value = ''
  error.value = ''
}

async function saveProfile() {
  if (saveBusy.value) return
  saveBusy.value = true
  error.value = ''
  feedback.value = ''
  try {
    profile.value = await updateProfile({ ...editForm })
    editing.value = false
    feedback.value = '资料已保存'
    // 同步刷新登录态中的 realName / campus，顶栏与首页不会停留在旧值。
    await auth.restoreSession(true)
  } catch (failure) {
    error.value = failureMessage(failure)
  } finally {
    saveBusy.value = false
  }
}

/* ------------------------------ 安全改密 B44 ------------------------------ */

const passwordOpen = ref(false)
const passwordBusy = ref(false)
const passwordError = ref('')
const passwordForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })

function openPassword() {
  passwordForm.oldPassword = ''
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
  passwordError.value = ''
  passwordOpen.value = true
}

function closePassword() {
  if (passwordBusy.value) return
  passwordOpen.value = false
}

async function submitPassword() {
  if (passwordBusy.value) return
  passwordError.value = ''
  if (passwordForm.newPassword !== passwordForm.confirmPassword) {
    passwordError.value = '两次输入的新密码不一致'
    return
  }
  if (passwordForm.newPassword.length < 6 || passwordForm.newPassword.length > 20) {
    passwordError.value = '新密码长度应为 6～20 位'
    return
  }
  passwordBusy.value = true
  try {
    await changePassword({ ...passwordForm })
    passwordOpen.value = false
    passwordForm.oldPassword = ''
    passwordForm.newPassword = ''
    passwordForm.confirmPassword = ''
    feedback.value = '密码已修改，当前登录保持有效'
  } catch (failure) {
    passwordError.value = failureMessage(failure)
  } finally {
    passwordBusy.value = false
  }
}

/* ------------------------------ 信用摘要 X06 ------------------------------ */

async function loadCredit() {
  try {
    credit.value = await fetchCreditSummary()
  } catch {
    credit.value = null
  }
}

/* ------------------------------ 五类记录页签 ------------------------------ */

type TabKey = 'items' | 'orders' | 'donations' | 'skills' | 'activities'
type RecordRow = MyItemVO | OrderRecord | DonationRecord | SkillRecord | ActivityRecord

const tabs: Array<{ key: TabKey; label: string; hint: string; icon: Component }> = [
  { key: 'items', label: '我的发布', hint: '管理你发布的闲置物品', icon: Package },
  { key: 'orders', label: '我的流转', hint: '待确认、待面交与已完成流转', icon: ArrowLeftRight },
  { key: 'donations', label: '我的捐赠', hint: '捐赠申请、审核进度与电子凭证', icon: Gift },
  { key: 'skills', label: '我的技能', hint: '我发布或需要的技能', icon: Sparkles },
  { key: 'activities', label: '我的活动', hint: '我报名的换物集市与主题活动', icon: CalendarDays },
]

const activeTab = ref<TabKey>('items')
const activeTabMeta = computed(() => tabs.find(tab => tab.key === activeTab.value) ?? tabs[0])
const tabPage = ref(1)
const tabPages = ref(0)
const tabTotal = ref(0)
const tabLoading = ref(false)
const tabError = ref('')

const itemRows = ref<MyItemVO[]>([])
const orderRows = ref<OrderRecord[]>([])
const donationRows = ref<DonationRecord[]>([])
const skillRows = ref<SkillRecord[]>([])
const activityRows = ref<ActivityRecord[]>([])

async function loadRecords(tab: TabKey, page: number, pageSize: number): Promise<PageResultVO<RecordRow>> {
  switch (tab) {
    case 'items':
      return fetchMyItems({ page, pageSize })
    case 'orders':
      return fetchMyOrders(page, pageSize)
    case 'donations':
      return fetchMyDonations(page, pageSize)
    case 'skills':
      return fetchMySkills(page, pageSize)
    default:
      return fetchMyActivities(page, pageSize)
  }
}

async function loadTab(tab: TabKey, page: number) {
  if (tabLoading.value) return
  tabLoading.value = true
  tabError.value = ''
  try {
    const result = await loadRecords(tab, page, 8)
    tabPage.value = result.page || page
    tabPages.value = result.pages || 0
    tabTotal.value = result.total || 0
    if (tab === 'items') itemRows.value = result.list as MyItemVO[]
    else if (tab === 'orders') orderRows.value = result.list as OrderRecord[]
    else if (tab === 'donations') donationRows.value = result.list as DonationRecord[]
    else if (tab === 'skills') skillRows.value = result.list as SkillRecord[]
    else activityRows.value = result.list as ActivityRecord[]
  } catch (failure) {
    tabError.value = failureMessage(failure)
    tabPages.value = 0
    if (tab === 'items') itemRows.value = []
    else if (tab === 'orders') orderRows.value = []
    else if (tab === 'donations') donationRows.value = []
    else if (tab === 'skills') skillRows.value = []
    else activityRows.value = []
  } finally {
    tabLoading.value = false
  }
}

function selectTab(tab: TabKey) {
  if (activeTab.value === tab || tabLoading.value) return
  activeTab.value = tab
  tabPage.value = 1
  tabPages.value = 0
  tabTotal.value = 0
  tabError.value = ''
  void loadTab(tab, 1)
}

function changePage(next: number) {
  if (next < 1 || next > tabPages.value) return
  void loadTab(activeTab.value, next)
}

/* ------------------------------ 状态 / 待办跳转 ------------------------------ */

function go(path: string) {
  void router.push(path)
}

const signingOut = ref(false)
async function signOut() {
  if (signingOut.value) return
  signingOut.value = true
  error.value = ''
  try {
    await auth.signOut()
    void router.push('/login')
  } catch (failure) {
    error.value = failureMessage(failure)
  } finally {
    signingOut.value = false
  }
}

function failureMessage(failure: unknown): string {
  return failure instanceof Error ? failure.message : '操作失败，请稍后重试'
}

function orderStatusLabel(status: number): string {
  switch (status) {
    case 0: return '待确认'
    case 1: return '已确认'
    case 2: return '待面交'
    case 3: return '已完成'
    case 4: return '已取消'
    case 5: return '已违约'
    default: return '未知状态'
  }
}

/** 我的流转 → 下一步待办：去预约 09 / 去评价 08 / 查看进度。 */
function orderAction(order: OrderRecord): { label: string; to: string } {
  if (order.orderStatus === 1 || order.orderStatus === 2) {
    return { label: '去预约', to: `/orders/${order.orderId}/appoint` }
  }
  if (order.orderStatus === 3) {
    return { label: '去评价', to: `/orders/${order.orderId}` }
  }
  return { label: '查看进度', to: `/orders/${order.orderId}` }
}

function donationStatusLabel(status: number | null): string {
  if (status === 1) return '已通过'
  if (status === 2) return '已驳回'
  return '待审核'
}

/** 我的捐赠 → 下一步待办：已实收后直达 20 查看凭证。 */
function donationAction(donation: DonationRecord): { label: string; to: string } {
  if (donation.auditStatus === 1) {
    return { label: '查看凭证', to: `/donations/cert/${donation.donationId}` }
  }
  return { label: '查看进度', to: '/donate' }
}

function itemAction(item: MyItemVO): { label: string; to: string } {
  if (item.status === 2 && item.lockKind === 'order' && item.lockRefId != null) {
    return { label: '查看流转', to: `/orders/${item.lockRefId}` }
  }
  if (item.status === 2 && item.lockKind === 'donation') {
    return { label: '查看捐赠', to: '/donate' }
  }
  return { label: '管理我的闲置', to: '/my-items' }
}

/* ------------------------------ 生命周期 ------------------------------ */

onMounted(async () => {
  await loadProfile()
  if (canEdit.value) {
    void loadCredit()
    void loadTab(activeTab.value, 1)
  }
})

async function loadProfile() {
  loading.value = true
  error.value = ''
  try {
    profile.value = await fetchProfile()
  } catch (failure) {
    error.value = failureMessage(failure)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="container-wide profile-page">
    <div class="page-breadcrumb">
      <span>中南大学</span><ChevronRight :size="13" /><strong>个人中心</strong>
    </div>

    <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
    <p v-if="feedback" class="auth-hint" role="status">{{ feedback }}</p>

    <section class="profile-hero" aria-label="认证身份卡">
      <div class="profile-identity">
        <span class="profile-avatar-large">{{ avatarText }}</span>
        <div>
          <span class="profile-role">
            <BadgeCheck :size="15" /> {{ roleLabel }}
            <span class="auth-status" :data-status="authStatusLabel">{{ authStatusLabel }}</span>
          </span>
          <h1>{{ displayName }}</h1>
          <p><MapPin :size="15" /> 中南大学{{ profile?.campus ? ` · ${profile.campus}` : '' }}</p>
          <p class="profile-readonly">
            学号：{{ profile?.studentNo || '—' }}（只读）
            <template v-if="profile?.creditLevel"> · 信用等级：{{ profile.creditLevel }}</template>
          </p>
        </div>
      </div>
      <div class="profile-hero-stats">
        <div><strong>{{ profile?.creditScore ?? '—' }}</strong><span>信用分</span></div>
        <div><strong>{{ profile?.onSaleCount ?? '—' }}</strong><span>在售发布</span></div>
        <div><strong>{{ profile?.ongoingOrderCount ?? '—' }}</strong><span>进行中流转</span></div>
      </div>
    </section>

    <div class="profile-hero-actions">
      <button class="btn-outline-blue" type="button" :disabled="loading" @click="loadProfile">
        <RefreshCw :size="16" /> 刷新
      </button>
      <button v-if="canEdit && profile" class="btn-blue" type="button" @click="startEdit">
        <Pencil :size="16" /> 编辑资料
      </button>
      <button v-if="canEdit" class="btn-outline-blue" type="button" @click="openPassword">
        <KeyRound :size="16" /> 修改密码
      </button>
      <button class="btn-outline-blue" type="button" @click="go('/credit')">
        <ShieldCheck :size="16" /> 诚信档案
      </button>
      <button class="btn-outline-blue" type="button" :disabled="signingOut" @click="signOut">
        退出登录
      </button>
    </div>

    <div v-if="auth.user?.role === 'student' && !auth.isVerifiedStudent" class="profile-auth">
      <CampusAuthForm />
    </div>

    <section v-if="editing" class="auth-panel" aria-labelledby="profile-edit-title">
      <div class="auth-panel-heading">
        <h2 id="profile-edit-title">编辑资料</h2>
        <span class="auth-status">学号 / 角色 / 认证状态 / 信用分只读</span>
      </div>
      <form class="auth-form" @submit.prevent="saveProfile">
        <div class="auth-inline">
          <label class="auth-field">真实姓名
            <input v-model.trim="editForm.realName" maxlength="50" required />
          </label>
          <label class="auth-field">学院
            <input v-model.trim="editForm.college" maxlength="50" required />
          </label>
        </div>
        <div class="auth-inline">
          <label class="auth-field">校区
            <input v-model.trim="editForm.campus" maxlength="30" required />
          </label>
          <label class="auth-field">联系方式
            <input v-model.trim="editForm.contact" maxlength="100" required />
          </label>
        </div>
        <p class="auth-hint">仅提交真实姓名、学院、校区、联系方式；角色、信用分、认证状态、学号不会被提交。</p>
        <div class="auth-inline">
          <button class="auth-primary" type="submit" :disabled="saveBusy"><Save :size="15" /> 保存</button>
          <button class="auth-secondary" type="button" :disabled="saveBusy" @click="editing = false">取消</button>
        </div>
      </form>
    </section>

    <section v-if="credit" class="auth-panel credit-preview" aria-labelledby="credit-preview-title">
      <div class="auth-panel-heading">
        <h2 id="credit-preview-title">信用档案</h2>
        <button class="auth-secondary" type="button" @click="go('/credit')">
          查看完整档案 <ChevronRight :size="15" />
        </button>
      </div>
      <p><strong>{{ credit.creditScore ?? '—' }} 分 · {{ credit.creditLevel ?? '—' }}</strong></p>
      <div class="credit-scale">
        <span v-for="level in credit.levelScale" :key="level.code"
              :class="{ active: level.label === credit.creditLevel }">
          {{ level.label }}
          <small>{{ level.maxScore == null ? `${level.minScore}+` : `${level.minScore}-${level.maxScore}` }}</small>
        </span>
      </div>
      <ul v-if="credit.recentEntries.length" class="credit-recent">
        <li v-for="entry in credit.recentEntries" :key="entry.creditLogId">
          <span>{{ entry.reasonType ?? '积分变动' }} · {{ formatDateTime(entry.createTime) || '—' }}</span>
          <span :class="entry.changeValue > 0 ? 'plus' : 'minus'">
            {{ entry.changeValue > 0 ? '+' : '' }}{{ entry.changeValue }} 分
          </span>
        </li>
      </ul>
      <p v-else class="auth-hint">暂无信用流水。</p>
    </section>

    <div v-if="canEdit" class="profile-workspace">
      <aside class="profile-sidebar">
        <h3>个人记录</h3>
        <button v-for="tab in tabs" :key="tab.key" :class="{ active: activeTab === tab.key }" @click="selectTab(tab.key)">
          <component :is="tab.icon" :size="19" /><span>{{ tab.label }}</span><ChevronRight :size="15" />
        </button>
      </aside>

      <div class="profile-content">
        <div class="profile-content-title">
          <div>
            <h2>{{ activeTabMeta.label }}</h2>
            <p>{{ activeTabMeta.hint }}<template v-if="tabTotal"> · 共 {{ tabTotal }} 条</template></p>
          </div>
        </div>

        <p v-if="tabError" class="auth-error" role="alert">{{ tabError }}</p>
        <p v-if="tabLoading" role="status">正在加载…</p>

        <!-- 我的发布 -->
        <template v-if="activeTab === 'items'">
          <template v-if="itemRows.length">
            <div v-for="item in itemRows" :key="`item-${item.id}`" class="profile-record">
              <span class="record-icon"><Package :size="22" /></span>
              <span>
                <strong>{{ item.title }}</strong>
                <small>{{ itemStatusLabel(item.status) }} · {{ formatDateTime(item.createTime) || '—' }}</small>
              </span>
              <span class="record-badge">{{ itemStatusLabel(item.status) }}</span>
              <button type="button" @click="go(itemAction(item).to)">
                {{ itemAction(item).label }} <ChevronRight :size="15" />
              </button>
            </div>
          </template>
          <div v-else-if="!tabLoading" class="profile-empty">
            <span><Package :size="38" /></span>
            <h3>还没有发布记录</h3>
            <p>去发布第一件闲置吧。</p>
            <button class="btn-blue" type="button" @click="go('/publish')">发布闲置 <ArrowUpRight :size="16" /></button>
          </div>
        </template>

        <!-- 我的流转 -->
        <template v-else-if="activeTab === 'orders'">
          <template v-if="orderRows.length">
            <div v-for="order in orderRows" :key="`order-${order.orderId}`" class="profile-record">
              <span class="record-icon"><ArrowLeftRight :size="22" /></span>
              <span>
                <strong>流转单 {{ order.orderNo }}</strong>
                <small>{{ orderStatusLabel(order.orderStatus) }} · {{ formatDateTime(order.createTime) || '—' }}</small>
              </span>
              <span class="record-badge">{{ orderStatusLabel(order.orderStatus) }}</span>
              <button type="button" @click="go(orderAction(order).to)">
                {{ orderAction(order).label }} <ChevronRight :size="15" />
              </button>
            </div>
          </template>
          <div v-else-if="!tabLoading" class="profile-empty">
            <span><ArrowLeftRight :size="38" /></span>
            <h3>暂无流转记录</h3>
            <p>发起或参与一次以物易物，记录会出现在这里。</p>
            <button class="btn-blue" type="button" @click="go('/')">去闲置广场 <ArrowUpRight :size="16" /></button>
          </div>
        </template>

        <!-- 我的捐赠 -->
        <template v-else-if="activeTab === 'donations'">
          <template v-if="donationRows.length">
            <div v-for="donation in donationRows" :key="`donation-${donation.donationId}`" class="profile-record">
              <span class="record-icon pale"><Gift :size="22" /></span>
              <span>
                <strong>捐赠申请 #{{ donation.donationId }}</strong>
                <small>{{ donationStatusLabel(donation.auditStatus) }} · 申报 {{ donation.declaredQty ?? '—' }} 件
                  · {{ formatDateTime(donation.auditTime) || '—' }}</small>
              </span>
              <span class="record-badge">{{ donationStatusLabel(donation.auditStatus) }}</span>
              <button type="button" @click="go(donationAction(donation).to)">
                {{ donationAction(donation).label }} <ChevronRight :size="15" />
              </button>
            </div>
          </template>
          <div v-else-if="!tabLoading" class="profile-empty">
            <span><Gift :size="38" /></span>
            <h3>暂无捐赠记录</h3>
            <p>把闲置物品捐给校园公益社团，审核通过后可查看电子凭证。</p>
            <button class="btn-blue" type="button" @click="go('/donate')">去闲置快捐 <ArrowUpRight :size="16" /></button>
          </div>
        </template>

        <!-- 我的技能 -->
        <template v-else-if="activeTab === 'skills'">
          <template v-if="skillRows.length">
            <div v-for="skill in skillRows" :key="`skill-${skill.skillId}`" class="profile-record">
              <span class="record-icon"><Sparkles :size="22" /></span>
              <span>
                <strong>{{ skill.skillName }}</strong>
                <small>{{ skill.skillType === 1 ? '我能提供' : '我需要' }} · {{ skill.level || '未填写等级' }}</small>
              </span>
              <span class="record-badge">{{ skill.status === 1 ? '有效' : '已关闭' }}</span>
              <button type="button" @click="go(`/skills/${skill.skillId}`)">查看技能 <ChevronRight :size="15" /></button>
            </div>
          </template>
          <div v-else-if="!tabLoading" class="profile-empty">
            <span><Sparkles :size="38" /></span>
            <h3>还没有发布技能</h3>
            <p>发布你能提供或需要的技能，等待同学互相邀约。</p>
            <button class="btn-blue" type="button" @click="go('/skills')">去技能大厅 <ArrowUpRight :size="16" /></button>
          </div>
        </template>

        <!-- 我的活动 -->
        <template v-else>
          <template v-if="activityRows.length">
            <div v-for="activity in activityRows" :key="`activity-${activity.activityId}`" class="profile-record">
              <span class="record-icon pale"><CalendarDays :size="22" /></span>
              <span>
                <strong>{{ activity.title }}</strong>
                <small>{{ activity.campus || '—' }} · {{ formatDateTime(activity.startTime) || '—' }}
                  至 {{ formatDateTime(activity.endTime) || '—' }}</small>
              </span>
              <span class="record-badge">{{ activity.status === 1 ? '已结束' : '报名中' }}</span>
              <button type="button" @click="go('/activities')">查看活动 <ChevronRight :size="15" /></button>
            </div>
          </template>
          <div v-else-if="!tabLoading" class="profile-empty">
            <span><CalendarDays :size="38" /></span>
            <h3>还没有报名活动</h3>
            <p>换物集市与主题活动会在这里留下报名记录。</p>
            <button class="btn-blue" type="button" @click="go('/activities')">去看看活动 <ArrowUpRight :size="16" /></button>
          </div>
        </template>

        <div v-if="tabPages > 1" class="record-pagination">
          <button type="button" :disabled="tabLoading || tabPage <= 1" @click="changePage(tabPage - 1)">上一页</button>
          <span>{{ tabPage }} / {{ tabPages }}</span>
          <button type="button" :disabled="tabLoading || tabPage >= tabPages" @click="changePage(tabPage + 1)">下一页</button>
        </div>
      </div>
    </div>

    <p v-else class="auth-hint">完成校园身份核对后即可查看个人记录与信用档案。</p>

    <!-- 安全改密弹窗 -->
    <div v-if="passwordOpen" class="modal-backdrop" role="presentation" @click.self="closePassword">
      <section class="modal-card auth-panel" role="dialog" aria-modal="true" aria-labelledby="password-title">
        <div class="auth-panel-heading">
          <h2 id="password-title">安全设置 · 修改密码</h2>
          <button class="auth-secondary" type="button" :disabled="passwordBusy" aria-label="关闭改密弹窗" @click="closePassword">
            <X :size="16" />
          </button>
        </div>
        <form class="auth-form" @submit.prevent="submitPassword">
          <label class="auth-field">原密码
            <input v-model="passwordForm.oldPassword" type="password" autocomplete="current-password" required />
          </label>
          <label class="auth-field">新密码（6～20 位）
            <input v-model="passwordForm.newPassword" type="password" autocomplete="new-password"
                   minlength="6" maxlength="20" required />
          </label>
          <label class="auth-field">确认新密码
            <input v-model="passwordForm.confirmPassword" type="password" autocomplete="new-password"
                   minlength="6" maxlength="20" required />
          </label>
          <p v-if="passwordError" class="auth-error" role="alert">{{ passwordError }}</p>
          <p class="auth-hint">改密成功后当前登录保持有效；其他设备重新登录时需使用新密码。</p>
          <div class="auth-inline">
            <button class="auth-primary" type="submit" :disabled="passwordBusy">
              {{ passwordBusy ? '提交中…' : '确认修改' }}
            </button>
            <button class="auth-secondary" type="button" :disabled="passwordBusy" @click="closePassword">取消</button>
          </div>
        </form>
      </section>
    </div>
  </div>
</template>

<style scoped>
.profile-hero-actions { display: flex; flex-wrap: wrap; gap: 10px; margin: 16px 0; }
.profile-readonly { margin-top: 4px !important; color: #7896b8; font-size: 12px; }
.credit-preview { margin-top: 16px; }
.credit-scale { display: flex; flex-wrap: wrap; gap: 8px; }
.credit-scale span { border: 1px solid #e3ebf7; border-radius: 8px; padding: 6px 10px; font-size: 12px; color: #7b8ba1; }
.credit-scale span.active { border-color: #9bbbff; background: #eef5ff; color: #235cba; font-weight: 700; }
.credit-scale small { color: #a6b2c2; }
.credit-recent { list-style: none; margin: 0; padding: 0; display: grid; gap: 8px; }
.credit-recent li { display: flex; justify-content: space-between; gap: 12px; font-size: 13px; border-bottom: 1px solid #eef2f7; padding-bottom: 8px; }
.credit-recent .plus { color: #259472; font-weight: 700; }
.credit-recent .minus { color: #c24b3d; font-weight: 700; }
.record-pagination { display: flex; align-items: center; gap: 12px; justify-content: center; padding-top: 18px; color: #8a99ae; font-size: 12px; }
.record-pagination button { border: 1px solid #dbe5f3; background: #fff; border-radius: 8px; padding: 6px 12px; color: #3f6fb9; }
.record-pagination button:disabled { opacity: .5; cursor: default; }
.modal-backdrop { position: fixed; inset: 0; background: rgba(15, 38, 73, .42); display: grid; place-items: center; z-index: 100; padding: 16px; }
.modal-card { width: min(520px, 100%); max-height: 90vh; overflow: auto; background: #fff; box-shadow: 0 20px 60px rgba(9, 34, 74, .28); }
</style>
