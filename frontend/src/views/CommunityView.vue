<script setup lang="ts">
import { computed, ref } from 'vue'
import { ArrowLeftRight, ArrowUpRight, CalendarDays, Camera, CheckCircle2, ChevronRight, Clock3, Code2, Gift, HeartHandshake, MapPin, MessageCircle, Package, Plus, QrCode, ShieldCheck, Sparkles, Star, Users, Zap, BookOpen, FileCheck2, Check, AlertCircle, Eye, Laptop } from 'lucide-vue-next'
import type { Listing } from '../data/items'
import ProductCard from '../components/ProductCard.vue'

const props = defineProps<{ kind: string; items: Listing[]; favorites: string[] }>()
const emit = defineEmits<{ switch: [page: string]; detail: [id: string]; chat: [id: string]; favorite: [id: string]; toast: [text: string] }>()
const urgentTab = ref('加急出')
const skillsCategory = ref('全部技能')
const exchangeComplete = ref(false)
const showQr = ref(false)
const adminTab = ref('物品审核')

const modules: Record<string, { title: string; subtitle: string; kicker: string }> = {
  skills: { title: '交换技能，也交换可能。', subtitle: '设计、摄影、编程、语言……你擅长的，刚好是别人的需要。', kicker: 'SKILLS EXCHANGE' },
  donate: { title: '一份闲置，一份温暖。', subtitle: '让不再需要的物品，成为另一个人的小确幸。', kicker: 'GIVE IT FORWARD' },
  urgent: { title: '临时需要？来这里找。', subtitle: '加急求物和限时转让，帮你更快找到同校的那个人。', kicker: 'URGENT EXCHANGE' },
  events: { title: '不止在线上，交换在校园发生。', subtitle: '主题换物活动、社团集市，让好物面对面遇见新主人。', kicker: 'CAMPUS EVENTS' },
  exchange: { title: '每一次流转，都有迹可循。', subtitle: '从私信议价到预约面交，状态清楚，交换更放心。', kicker: 'MY EXCHANGES' },
  admin: { title: '运营工作台', subtitle: '统一查看审核、公益申请、信用申诉与平台概况。', kicker: 'ADMIN CONSOLE' },
}
const current = computed(() => modules[props.kind] ?? modules.skills)
const skillCards = [
  { icon: Camera, category: '摄影与设计', title: '校园写真 / 活动跟拍', person: '芒果同学', campus: '新校区', price: '可换数码配件', hue: '#edf3ff', desc: '人像摄影 2 年经验，可帮忙毕业照、社团活动跟拍。' },
  { icon: Code2, category: '学习辅导', title: 'Java / Python 基础答疑', person: '阿 K', campus: '校本部', price: '想换书籍资料', hue: '#e8f6f2', desc: '计算机专业在读，可以帮忙梳理课程作业、调试思路。' },
  { icon: BookOpen, category: '学习辅导', title: '英语四六级口语陪练', person: 'Nora', campus: '新校区', price: '互相帮助', hue: '#fff3e9', desc: '有英语口语练习经验，欢迎一起互助提高。' },
  { icon: Laptop, category: '数码技能', title: '电脑装机 / 软件环境配置', person: '老白', campus: '铁道校区', price: '可换宿舍用品', hue: '#eef1fd', desc: '可以帮忙解决电脑重装、驱动和开发环境配置。' },
  { icon: Sparkles, category: '摄影与设计', title: 'PPT 美化与海报排版', person: 'Mia', campus: '校本部', price: '想换摄影道具', hue: '#f8effb', desc: '熟悉 Figma / PPT，适合展示、答辩、社团招新。' },
  { icon: HeartHandshake, category: '生活互助', title: '岳麓山周末跑步搭子', person: '小陆', campus: '新校区', price: '互相帮助', hue: '#e9f5ee', desc: '一起运动打卡，也可以分享跑步计划和装备经验。' },
]
const filteredSkills = computed(() => skillsCategory.value === '全部技能' ? skillCards : skillCards.filter(s => s.category === skillsCategory.value))
const donateCards = [
  { emoji: '📚', tag: '物资征集中', name: '旧书新知计划', organizer: '中南大学公益社团 · 演示', desc: '收集教材、课外读物和笔记，送给有需要的同学。', type: '书籍 / 文具', hue: '#e9f2ff' },
  { emoji: '🧥', tag: '长期接收', name: '暖冬衣物循环', organizer: '校园志愿服务队 · 演示', desc: '干净整洁的衣物和被褥，让温暖在校园内继续流动。', type: '服饰 / 床品', hue: '#fff0e8' },
  { emoji: '📦', tag: '毕业季特别', name: '宿舍好物接力', organizer: '宿舍生活互助组 · 演示', desc: '台灯、收纳、小家电，送给刚搬进宿舍的同学。', type: '宿舍用品', hue: '#e9f6ee' },
]
const urgentRequests = [
  { title: '今晚急需三脚架，拍摄作业使用', category: '摄影设备', campus: '新校区', deadline: '今晚 21:00 前', price: '可商量', type: '加急收', person: '摄影课小唐' },
  { title: '转出 1.5L 电热水壶，今天可取', category: '宿舍电器', campus: '校本部', deadline: '今天 20:30 前', price: '¥25', type: '加急出', person: '莫同学' },
  { title: '明天早八前求借计算器', category: '学习用品', campus: '铁道校区', deadline: '明早 07:45 前', price: '以物换物', type: '加急收', person: '雯雯' },
  { title: '毕业清宿舍，九成新台灯限时转让', category: '台灯照明', campus: '新校区', deadline: '今天 22:00 前', price: '¥35', type: '加急出', person: '星星' },
]
</script>

<template>
  <div class="container-wide community-page">
    <div class="page-breadcrumb"><span>中南大学</span><ChevronRight :size="13" /><strong>{{ kind === 'skills' ? '技能互助' : kind === 'donate' ? '闲置快捐' : kind === 'urgent' ? '加急专区' : kind === 'events' ? '换物集市' : kind === 'exchange' ? '我的流转' : '运营后台' }}</strong></div>
    <div class="community-hero">
      <div>
        <span class="section-eyebrow">{{ current.kicker }}</span>
        <h1>{{ current.title }}</h1>
        <p>{{ current.subtitle }}</p>
        <button v-if="kind !== 'admin' && kind !== 'exchange'" class="btn-blue" type="button" @click="emit('toast', '这是 UI 原型，相关申请将在后续对接后端')"><Plus :size="17" /> {{ kind === 'skills' ? '发布我的技能' : kind === 'donate' ? '发起捐赠' : kind === 'urgent' ? '发布加急信息' : '报名集市' }}</button>
      </div>
      <div class="community-hero-art" aria-hidden="true">
        <span class="community-graphic-index">CAMPUS LOOP / CSU</span>
        <strong class="community-graphic-word">CL.</strong>
        <span class="community-graphic-rule">分享 · 交换 · 连接</span>
      </div>
    </div>

    <template v-if="kind === 'skills'"><section class="community-main-section"><div class="community-section-heading"><div><h2>发现同学们的技能</h2><p>不涉及资金支付，服务内容与交付方式由双方确认</p></div><span class="result-count">{{ filteredSkills.length }} 项技能服务</span></div><div class="skills-filters"><button v-for="tab in ['全部技能', '学习辅导', '摄影与设计', '数码技能', '生活互助']" :key="tab" :class="{ active: skillsCategory === tab }" type="button" @click="skillsCategory = tab">{{ tab }}</button></div><div class="skills-grid"><article v-for="skill in filteredSkills" :key="skill.title" class="skill-card"><span class="skill-icon" :style="{ background: skill.hue }"><component :is="skill.icon" :size="28" /></span><span class="skill-tag">{{ skill.category }}</span><h3>{{ skill.title }}</h3><p>{{ skill.desc }}</p><div class="skill-location"><MapPin :size="14" /> {{ skill.campus }} <span>·</span> {{ skill.person }}</div><div class="skill-footer"><strong><ArrowLeftRight :size="16" />{{ skill.price }}</strong><button type="button" @click="emit('toast', `已选择「${skill.title}」，正式版可发起技能邀约`) ">发起邀约 <ChevronRight :size="15" /></button></div></article></div></section></template>

    <template v-if="kind === 'donate'"><section class="community-main-section"><div class="community-section-heading"><div><h2>正在进行的公益接收</h2><p>社团现场核验实收数量，捐赠结果有凭证可查</p></div><span class="result-count">3 个接收计划</span></div><div class="donation-grid"><article v-for="project in donateCards" :key="project.name" class="donate-card"><div class="donate-art" :style="{ background: project.hue }"><span>{{ project.emoji }}</span><small>{{ project.tag }}</small></div><div class="donate-content"><span class="donate-kind">{{ project.type }}</span><h3>{{ project.name }}</h3><small>{{ project.organizer }}</small><p>{{ project.desc }}</p><button class="btn-outline-blue" @click="emit('toast', `已选择「${project.name}」，正式版将进入捐赠申请表`) ">申请捐赠 <ArrowUpRight :size="16" /></button></div></article></div><div class="donation-process"><div><Gift :size="25" /><strong>填写捐赠申请</strong><span>选择社团、物品与预估数量</span></div><ChevronRight :size="20" /><div><Package :size="25" /><strong>社团现场接收</strong><span>按实际收取数量登记</span></div><ChevronRight :size="20" /><div><FileCheck2 :size="25" /><strong>查看电子凭证</strong><span>同一编号关联申请与台账</span></div></div></section></template>

    <template v-if="kind === 'urgent'"><section class="community-main-section"><div class="community-section-heading"><div><h2>有时限的需求，先来这里</h2><p>加急收 / 加急出按截止时间展示，逾期信息不在专区中显示</p></div><span class="result-count"><Zap :size="15" /> 尽快联系，及时沟通</span></div><div class="urgent-tabs"><button :class="{ active: urgentTab === '加急出' }" @click="urgentTab = '加急出'">加急出 · 限时可取</button><button :class="{ active: urgentTab === '加急收' }" @click="urgentTab = '加急收'">加急收 · 临时求物</button></div><div class="urgent-list"><article v-for="urgent in urgentRequests.filter(x => x.type === urgentTab)" :key="urgent.title" class="urgent-row"><span class="urgent-icon"><Zap :size="21" /></span><div><span class="urgent-category">{{ urgent.category }}</span><h3>{{ urgent.title }}</h3><p><MapPin :size="14" />{{ urgent.campus }} <span>·</span><Clock3 :size="14" /> {{ urgent.deadline }} <span>·</span> {{ urgent.person }}</p></div><strong>{{ urgent.price }}</strong><button class="btn-outline-blue" @click="emit('toast', '演示版仅展示加急信息，正式版可通过站内会话联系')">联系对方 <MessageCircle :size="16" /></button></article></div><div class="urgent-notice"><AlertCircle :size="18" /> 加急帖有明确截止时间，系统会按规则使过期信息退出专区；正式成交仍须双方确认流转单。</div></section></template>

    <template v-if="kind === 'events'"><section class="community-main-section"><div class="community-section-heading"><div><h2>最近的校园换物活动</h2><p>把喜欢的物品带来，和同学面对面交换</p></div></div><div class="events-grid"><article class="event-featured"><span class="event-category"><Sparkles :size="16" /> 本月主题</span><h3>秋冬好物交换日</h3><p>书籍、宿舍好物、数码配件、文创周边……现场见物换物，让闲置继续被喜欢。</p><div class="event-attrs"><span><CalendarDays :size="17" /> 11 月 28 日（演示）</span><span><MapPin :size="17" /> 中南大学新校区</span><span><Users :size="17" /> 48 / 60 人</span></div><button type="button" class="btn-blue" @click="emit('toast', '报名入口为原型演示，尚未连接活动系统')">报名参与 <ArrowUpRight :size="16" /></button></article><article class="event-secondary"><span class="event-calendar"><CalendarDays :size="26" /></span><span class="event-category">即将开始</span><h3>教材循环市集</h3><p>分享使用过的教材与笔记，寻找学习路上的下一本书。</p><div class="event-attrs"><span><CalendarDays :size="16" /> 12 月 5 日（演示）</span><span><MapPin :size="16" /> 校本部</span></div><button class="btn-outline-blue" @click="emit('toast', '演示版活动详情暂未对接')">查看详情 <ChevronRight :size="16" /></button></article></div><div class="community-section-heading section-spacer"><div><h2>集市正在流转的物品</h2><p>现场活动中的物品仍可按单件查看</p></div></div><div class="products-grid products-community"><ProductCard v-for="item in items.slice(0, 3)" :key="item.id" :item="item" :favorite="favorites.includes(item.id)" @open="emit('detail', $event)" @chat="emit('chat', $event)" @favorite="emit('favorite', $event)" /></div></section></template>

    <template v-if="kind === 'exchange'"><section class="community-main-section exchange-workspace"><div class="community-section-heading"><div><h2>我的流转进度</h2><p>从意向沟通到面交核销，重要节点都在这里</p></div><button class="btn-outline-blue" @click="emit('switch', 'market')">逛逛闲置广场 <ArrowUpRight :size="16" /></button></div><div class="exchange-overview"><div><strong>02</strong><span>进行中的流转</span></div><div><strong>08</strong><span>已完成交换</span></div><div><strong>820</strong><span>当前诚信积分</span></div></div><article class="exchange-order"><div class="order-top"><div><span class="order-identity">流转单 · EX20261121001</span><h3>米家护眼台灯 Pro · 亮度可调</h3></div><span class="order-status" :class="{ done: exchangeComplete }">{{ exchangeComplete ? '已完成' : '待面交核销' }}</span></div><div class="order-steps"><div class="complete"><Check :size="16" /><span>报价已确认</span></div><div class="complete"><Check :size="16" /><span>预约已成功</span></div><div :class="{ complete: exchangeComplete }"><Check v-if="exchangeComplete" :size="16" /><QrCode v-else :size="16" /><span>现场扫码核销</span></div><div :class="{ complete: exchangeComplete }"><Star :size="16" /><span>完成与评价</span></div></div><div class="appointment-details"><div><CalendarDays :size="18" /><span><small>预约面交时间</small><strong>11 月 22 日 18:00 - 18:30</strong></span></div><div><MapPin :size="18" /><span><small>面交地点</small><strong>新校区 · 图书馆一楼入口</strong></span></div></div><div class="order-actions"><button class="btn-outline-blue" @click="showQr = !showQr"><QrCode :size="16" /> {{ showQr ? '收起示例核销码' : '查看示例核销码' }}</button><button v-if="!exchangeComplete" class="btn-blue" @click="exchangeComplete = true; emit('toast', '演示流转已标记完成，真实核销需服务端验证')"><CheckCircle2 :size="16" /> 模拟完成面交</button></div><div v-if="showQr" class="demo-qr"><QrCode :size="96" :stroke-width="1" /><span>UI 示例 · 不可实际核销</span></div></article><div class="flow-info-grid"><div><MessageCircle :size="21" /><strong>会话议价</strong><p>价格、换物意向与还价记录在会话内</p></div><div><FileCheck2 :size="21" /><strong>正式流转单</strong><p>双方接受报价后才生成正式订单</p></div><div><ShieldCheck :size="21" /><strong>履约记录</strong><p>核销成功后计入诚信积分与评价</p></div></div></section></template>

    <template v-if="kind === 'admin'"><section class="community-main-section"><div class="community-section-heading"><div><h2>平台运行概览</h2><p>课程项目管理员演示界面，不连接真实管理数据</p></div><span class="role-chip"><ShieldCheck :size="15" /> 管理员演示</span></div><div class="admin-stats"><div><span><Package :size="20" /></span><strong>1,286</strong><small>累计发布物品</small></div><div><span><CheckCircle2 :size="20" /></span><strong>934</strong><small>完成流转</small></div><div><span><FileCheck2 :size="20" /></span><strong>18</strong><small>待审核事项</small></div><div><span><HeartHandshake :size="20" /></span><strong>136</strong><small>已登记捐赠</small></div></div>
      <div class="auth-inline" style="margin: 16px 0; flex-wrap: wrap;">
        <RouterLink class="auth-secondary" :to="{ name: 'admin-audit', query: { tab: 'items' } }">物品审核</RouterLink>
        <RouterLink class="auth-secondary" :to="{ name: 'admin-audit' }">校园身份复核</RouterLink>
        <RouterLink class="auth-secondary" :to="{ name: 'admin-audit', query: { tab: 'reports' } }">举报与申诉</RouterLink>
        <RouterLink class="auth-secondary" :to="{ name: 'admin-audit', query: { tab: 'categories' } }">物品分类</RouterLink>
      </div>
      <div class="admin-review"><div class="admin-tabs"><button v-for="t in ['物品审核', '捐赠审核', '信用申诉', '操作日志']" :key="t" :class="{ active: adminTab === t }" @click="adminTab = t">{{ t }}</button></div><div class="admin-table-head"><strong>{{ adminTab }}</strong><span>演示记录</span></div><div class="admin-table"><div class="admin-table-label"><span>申请编号</span><span>申请内容</span><span>申请人</span><span>状态</span><span>操作</span></div><div v-for="(n, i) in 4" :key="i" class="admin-table-row"><span>CL2026112{{ n }}0{{ i }}</span><span>{{ adminTab === '物品审核' ? ['九成新笔记本电脑', '毕业季台灯转让', '高数教材套装', '二手城市自行车'][i] : adminTab === '捐赠审核' ? '社团实收物资申请' : adminTab === '信用申诉' ? '履约评价争议' : '业务操作记录' }}</span><span>{{ ['林同学', '王同学', '陈同学', '周同学'][i] }}</span><span class="pending">待处理</span><button @click="emit('toast', '审核操作为 UI 演示，需要后端权限与审计校验')"><Eye :size="15" /> 查看</button></div></div></div></section></template>
  </div>
</template>
