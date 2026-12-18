import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { ApiError } from '../src/api/http'
import type { ConversationItem, MessageItem, NotifyItem } from '../src/api/notify'
import {
  CONVERSATION_UNREAD_HINT, MESSAGE_MAX_LENGTH, NO_REAL_ITEM_HINT, PREVIEW_MAX_LENGTH,
  applyLocalRead, applyLocalReadAll, appendOlderHistory, canAcceptQuote, canOpenOrder, canQuote,
  canRejectQuote, canWithdrawQuote, conversationPreview, conversationSubtitle, conversationTitle,
  currentQuoteVersion, describeConversationError, describeQuote, formatMessageTime, hasMorePage,
  highestQuoteVersion, isQuote, isRealItemId, matchesConversation, matchesNotify, mergeConversations,
  mergeNotifies, newRequestKey, notifyTypeLabel, previewText, quoteStatus, quoteTimeline,
  quoteVersionLabel, toDisplayOrder, toQuoteView, toRealItemId, unreadBadgeText,
} from '../src/lib/messages'
import messages from '../src/views/MessagesView.vue?raw'
import notifyApi from '../src/api/notify.ts?raw'
import app from '../src/App.vue?raw'
import detail from '../src/views/ProductDetailView.vue?raw'

const messagesStyles = readFileSync(new URL('../src/styles/messages.css', import.meta.url), 'utf8')

function conversationOf(patch: Partial<ConversationItem> = {}): ConversationItem {
  return {
    conversationId: 55,
    itemId: 1001,
    initiatorId: 7,
    ownerId: 8,
    version: 1,
    latestQuoteId: 900,
    lastMessageTime: '2026-12-05T10:30:00',
    orderId: null,
    peerId: 8,
    peerName: '书主同学',
    itemTitle: '旧书一本',
    itemPrice: 30,
    lastMessageKind: 'quote',
    lastMessageSenderId: 8,
    lastMessagePreview: '报价 V1',
    ...patch,
  }
}

function messageOf(patch: Partial<MessageItem> = {}): MessageItem {
  return {
    messageId: 900,
    senderId: 8,
    kind: 'quote',
    content: null,
    quoteVersion: 1,
    settlement: 'cash',
    dealPrice: 12.5,
    offerItemId: null,
    serviceTerms: null,
    createTime: '2026-12-05T10:30:00',
    serviceDue: null,
    serviceDelivery: null,
    ...patch,
  }
}

function notifyOf(patch: Partial<NotifyItem> = {}): NotifyItem {
  return {
    notifyId: 31,
    title: '收到新的流转申请',
    content: '对方对你发布的「旧书一本」发起了流转申请',
    notifyType: 'order',
    isRead: 0,
    createTime: '2026-12-05T10:30:00',
    refId: 88,
    decision: null,
    ...patch,
  }
}

describe('UI 15 消息与交易报价中心 · 幂等键与编号', () => {
  it('生成 ≤36 字符且互不相同的 requestKey', () => {
    const first = newRequestKey('quote', 1_700_000_000_000)
    const second = newRequestKey('quote', 1_700_000_000_000)
    expect(first.length).toBeLessThanOrEqual(36)
    expect(first).not.toBe(second)
    expect(first.startsWith('quote-')).toBe(true)
  })

  it('只把纯数字编号当作后端真实物品编号', () => {
    expect(isRealItemId('1001')).toBe(true)
    expect(isRealItemId(1001)).toBe(true)
    expect(toRealItemId('1001')).toBe(1001)
    // 演示目录里的 id 不能拿去建真实会话
    expect(isRealItemId('ipad')).toBe(false)
    expect(isRealItemId('')).toBe(false)
    expect(isRealItemId(null)).toBe(false)
    expect(toRealItemId('ipad')).toBeNull()
  })
})

describe('UI 15 · 报价卡与按钮可见性', () => {
  it('三种结算方式都翻译成人话', () => {
    expect(describeQuote(messageOf({ settlement: 'cash', dealPrice: 12.5 }))).toBe('V1 现金 ¥12.5')
    expect(describeQuote(messageOf({ settlement: 'goods', offerItemId: 205 }))).toBe('V1 换物 · 换取物 #205')
    expect(describeQuote(messageOf({
      settlement: 'skill', serviceTerms: '上门修电脑', serviceDue: '2026-12-20T18:00', serviceDelivery: '当面交付',
    }))).toContain('V1 技能互助 · 上门修电脑')
    expect(describeQuote(messageOf({ settlement: 'skill', serviceTerms: '上门修电脑', serviceDue: '2026-12-20T18:00' })))
      .toContain('截止 12-20 18:00')
    // 文本消息不是报价
    expect(isQuote(messageOf({ kind: 'text' }))).toBe(false)
    expect(describeQuote(messageOf({ kind: 'text' }))).toBe('')
    expect(toQuoteView(messageOf({ kind: 'text' }))).toBeNull()
    expect(quoteVersionLabel(null)).toBe('报价')
    expect(quoteVersionLabel(2)).toBe('V2')
  })

  it('接受 / 拒绝 / 撤回严格按后端出参判定', () => {
    const mine = 7
    const conversation = conversationOf()
    const theirs = messageOf({ messageId: 900, senderId: 8 })
    const ownQuote = messageOf({ messageId: 900, senderId: mine })

    // 对方发的、且正是当前有效报价 ⇒ 我能接受与拒绝
    expect(canAcceptQuote(conversation, theirs, mine)).toBe(true)
    expect(canRejectQuote(conversation, theirs, mine)).toBe(true)
    expect(canWithdrawQuote(conversation, theirs, mine)).toBe(false)

    // 自己发的 ⇒ 只能撤回
    expect(canAcceptQuote(conversation, ownQuote, mine)).toBe(false)
    expect(canRejectQuote(conversation, ownQuote, mine)).toBe(false)
    expect(canWithdrawQuote(conversation, ownQuote, mine)).toBe(true)

    // 已被新版本取代（latestQuoteId 指向别人）⇒ 三个动作全不可用
    const superseded = messageOf({ messageId: 800, senderId: 8, quoteVersion: 1 })
    const advanced = conversationOf({ latestQuoteId: 900, version: 2 })
    expect(canAcceptQuote(advanced, superseded, mine)).toBe(false)
    expect(canRejectQuote(advanced, superseded, mine)).toBe(false)
    expect(canWithdrawQuote(advanced, superseded, mine)).toBe(false)

    // 会话已成交 ⇒ 不能再报价 / 接受 / 拒绝 / 撤回
    const closed = conversationOf({ orderId: 88, version: 3 })
    expect(isQuote(theirs)).toBe(true)
    expect(canAcceptQuote(closed, theirs, mine)).toBe(false)
    expect(canRejectQuote(closed, theirs, mine)).toBe(false)
    expect(canWithdrawQuote(closed, ownQuote, mine)).toBe(false)
    expect(canQuote(closed, mine)).toBe(false)
    expect(canOpenOrder(closed)).toBe(true)
    expect(canOpenOrder(conversation)).toBe(false)
  })

  it('报价卡状态区分当前 / 被取代 / 已失效', () => {
    const v1 = messageOf({ messageId: 800, quoteVersion: 1 })
    const v2 = messageOf({ messageId: 900, quoteVersion: 2 })
    const history = [v2, v1]

    expect(quoteStatus(conversationOf({ latestQuoteId: 900 }), v2, history)).toBe('current')
    expect(quoteStatus(conversationOf({ latestQuoteId: 900 }), v1, history)).toBe('superseded')
    // 当前报价被拒绝 / 撤回后指针清空：最高版本是"已失效"，更低版本是"已被取代"
    expect(quoteStatus(conversationOf({ latestQuoteId: null }), v2, history)).toBe('cleared')
    expect(quoteStatus(conversationOf({ latestQuoteId: null }), v1, history)).toBe('superseded')

    expect(currentQuoteVersion(conversationOf({ latestQuoteId: 900 }), history)).toBe(2)
    expect(currentQuoteVersion(conversationOf({ latestQuoteId: null }), history)).toBeNull()
    expect(highestQuoteVersion(history)).toBe(2)
    expect(highestQuoteVersion([messageOf({ kind: 'text', quoteVersion: null })])).toBeNull()
  })

  it('按版本归并报价时间线（V1 → V2，同版本只留最早一条）', () => {
    const timeline = quoteTimeline([
      messageOf({ messageId: 902, quoteVersion: 2, dealPrice: 20 }),
      messageOf({ messageId: 900, quoteVersion: 1 }),
      messageOf({ messageId: 901, quoteVersion: 2, dealPrice: 18 }),
      messageOf({ messageId: 903, kind: 'text', quoteVersion: null }),
    ])
    expect(timeline.map(item => item.version)).toEqual([1, 2])
    expect(timeline[1].messageId).toBe(901)
    expect(timeline[1].dealPrice).toBe(18)
  })
})

describe('UI 15 · 列表、分页与格式化', () => {
  it('历史倒序渲染、旧页拼在更旧的一端且不重复', () => {
    const newest = messageOf({ messageId: 902 })
    const older = messageOf({ messageId: 900 })
    expect(toDisplayOrder([newest, older]).map(item => item.messageId)).toEqual([900, 902])
    expect(appendOlderHistory([newest], [older, newest]).map(item => item.messageId)).toEqual([902, 900])
  })

  it('会话列表标题 / 副标题 / 预览都来自后端字段', () => {
    const conversation = conversationOf()
    expect(conversationTitle(conversation)).toBe('书主同学')
    expect(conversationTitle(conversationOf({ peerName: null }))).toBe('旧书一本')
    expect(conversationTitle(null, '校园闲置')).toBe('校园闲置')
    expect(conversationSubtitle(conversation)).toBe('旧书一本')
    expect(conversationPreview(conversation)).toBe('[报价] 报价 V1')
    expect(conversationPreview(conversationOf({ lastMessageKind: 'text', lastMessagePreview: '在吗' }))).toBe('在吗')
  })

  it('搜索、分页与去重合并都按主键收敛', () => {
    expect(matchesConversation(conversationOf(), '书主')).toBe(true)
    expect(matchesConversation(conversationOf(), '旧书')).toBe(true)
    expect(matchesConversation(conversationOf(), '不存在')).toBe(false)
    expect(matchesConversation(conversationOf(), '  ')).toBe(true)
    expect(matchesNotify(notifyOf(), '流转申请')).toBe(true)
    expect(matchesNotify(notifyOf(), '积分')).toBe(false)

    expect(hasMorePage({ page: 1, pages: 3, total: 30 })).toBe(true)
    expect(hasMorePage({ page: 3, pages: 3, total: 30 })).toBe(false)
    expect(hasMorePage(null)).toBe(false)

    const merged = mergeNotifies([notifyOf({ isRead: 1 })], [notifyOf({ isRead: 0 }), notifyOf({ notifyId: 30 })])
    expect(merged.map(item => item.notifyId)).toEqual([31, 30])
    expect(merged[0].isRead).toBe(0)

    const conversations = mergeConversations([conversationOf({ version: 1 })], [conversationOf({ version: 4 })])
    expect(conversations).toHaveLength(1)
    expect(conversations[0].version).toBe(4)
  })

  it('本地已读只改状态，不改归属', () => {
    const list = [notifyOf(), notifyOf({ notifyId: 30, notifyType: 'credit' })]
    expect(applyLocalRead(list, 31)[0].isRead).toBe(1)
    expect(applyLocalRead(list, 31)[1].isRead).toBe(0)
    expect(applyLocalReadAll(list).every(item => item.isRead === 1)).toBe(true)
    expect(applyLocalReadAll(list, 'credit').map(item => item.isRead)).toEqual([0, 1])
  })

  it('时间 / 摘要 / 角标格式化', () => {
    const now = new Date('2026-12-05T12:00:00')
    expect(formatMessageTime('2026-12-05T10:30:00', now)).toBe('10:30')
    expect(formatMessageTime('2026-11-30 09:05:00', now)).toBe('11-30 09:05')
    expect(formatMessageTime('', now)).toBe('')
    expect(formatMessageTime('不是时间', now)).toBe('不是时间')

    expect(previewText('啊'.repeat(200))).toBe(`${'啊'.repeat(PREVIEW_MAX_LENGTH)}…`)
    expect(previewText('短文本')).toBe('短文本')
    expect(previewText(null)).toBe('')

    expect(unreadBadgeText(0)).toBe('')
    expect(unreadBadgeText(3)).toBe('3')
    expect(unreadBadgeText(120)).toBe('99+')
    expect(notifyTypeLabel('order')).toBe('流转单')
    expect(notifyTypeLabel('unknown')).toBe('通知')
  })
})

describe('UI 15 · 错误码文案', () => {
  it('逐个错误码给出「能做什么」的提示，不掩盖后端判定', () => {
    const cases: Array<[number, string]> = [
      [1001, '提交内容不合规'],
      [1003, '无权'],
      [2002, '报价金额不合法'],
      [2004, '占用'],
      [2005, '状态'],
      [2016, '加急'],
      [2017, '有效报价'],
    ]
    for (const [code, fragment] of cases) {
      const described = describeConversationError(new ApiError(code, ''))
      expect(described.text, `code=${code}`).toContain(fragment)
      expect(described.hint.length, `code=${code} 需要给出可操作提示`).toBeGreaterThan(0)
    }
    // 后端 msg 优先，不被前端文案覆盖
    expect(describeConversationError(new ApiError(2017, '会话版本已变化，请刷新后重试')).text)
      .toBe('会话版本已变化，请刷新后重试')
    expect(describeConversationError(new Error('网络断了')).text).toBe('网络断了')
  })
})

describe('UI 15 · 视图与接口层口径', () => {
  it('消息中心不再有本地演示会话，全部走后端接口', () => {
    // 布局契约要求的两个类名必须保留（见 layout-contract.test.ts）
    expect(messages).toContain('class="messages-workspace"')
    expect(messages).toContain('class="messages-demo-label"')
    // 双面板：交易会话 + 站内通知
    expect(messages).toContain("scope === 'conversation'")
    expect(messages).toContain("scope === 'notify'")
    expect(messages).toContain('fetchConversations')
    expect(messages).toContain('fetchConversationDetail')
    expect(messages).toContain('actConversation')
    expect(messages).toContain('fetchNotifies')
    expect(messages).toContain('markNotifyRead')
    expect(messages).toContain('markAllNotifiesRead')
    // 不允许再出现本地演示会话常量
    expect(messages).not.toContain('ensureConversation')
    // 按钮可见性必须用 lib 里的判定函数，而不是自己比较 id 字符串
    expect(messages).toContain('canAcceptQuote(')
    expect(messages).toContain('canWithdrawQuote(')
    expect(messages).toContain('expectedVersion: conversation.version')
    // 接单成功要能跳转到 08 流转单详情
    expect(messages).toContain("emit('openOrder'")
    expect(messagesStyles).toContain('.quote-actions')
    expect(messagesStyles).toContain('.messages-scope-tabs')
    expect(messagesStyles).toContain('.notify-entry')
  })

  it('接口层只认会话主体并覆盖 B32～B34 / X04 / X08 / X09', () => {
    expect(notifyApi).toContain("apiGet<Page<NotifyItem>>('/notify/list'")
    expect(notifyApi).toContain("apiPost<NotifyReadState>('/notify/read'")
    expect(notifyApi).toContain("apiGet<UnreadCount>('/notify/unreadCount'")
    expect(notifyApi).toContain("apiPost<NotifyReadAllResult>('/notify/readAll'")
    expect(notifyApi).toContain("'/notify/conversations'")
    expect(notifyApi).toContain("'/notify/conversation/action'")
    // 操作人只来自会话：任何请求体/参数都不许出现 userId 赋值
    expect(notifyApi).not.toMatch(/userId\s*[:=]/)
    expect(notifyApi).not.toContain('verifyCode')
  })

  it('顶栏未读角标取真实 B34 数据，且明确只统计通知', () => {
    expect(app).toContain('fetchUnreadCount')
    expect(app).toContain('markAllNotifiesRead')
    expect(app).toContain('@open-order="openOrder"')
    expect(app).toContain('@unread="unreadCount = $event"')
    expect(app).toContain('@notifications="toggleNotifications"')
    // 旧的硬编码角标与假通知必须消失
    expect(app).not.toContain('auth.isVerifiedStudent ? 2 : 0')
    expect(app).not.toContain('换物面交提醒')
  })

  it('04 详情页入口与诚实边界同时存在', () => {
    expect(detail).toMatch(/emit\('chat',\s*(item|view)\.id\)/)
    expect(CONVERSATION_UNREAD_HINT).toContain('未读角标只统计站内通知')
    expect(NO_REAL_ITEM_HINT).toContain('没有后端物品编号')
    expect(MESSAGE_MAX_LENGTH).toBe(500)
  })
})
