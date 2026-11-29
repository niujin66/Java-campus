import { reactive } from 'vue'
import type { Listing } from '../data/items'

export type MessageLine = {
  id: string
  sender: 'me' | 'them' | 'system'
  text: string
  time: string
}

export type Conversation = {
  id: string
  itemId: string
  seller: string
  unread: number
  updated: string
  messages: MessageLine[]
}

// Local UI demonstration state. It survives page changes within this session,
// but deliberately does not impersonate a real messaging service.
export const conversations = reactive<Conversation[]>([
  {
    id: 'demo-ipad', itemId: 'ipad', seller: '林同学', unread: 2, updated: '14:26',
    messages: [
      { id: 'seed-1', sender: 'them', text: '你好，iPad 还在。可以先沟通使用情况和面交时间。', time: '14:26' },
      { id: 'seed-2', sender: 'system', text: '站内消息为课程项目演示。请勿在对话中提供支付密码或敏感信息。', time: '' },
    ],
  },
  {
    id: 'demo-mouse', itemId: 'mouse', seller: '周同学', unread: 0, updated: '昨天',
    messages: [
      { id: 'seed-3', sender: 'them', text: '周末可以在新校区图书馆附近面交。', time: '昨天 18:20' },
    ],
  },
])

export function ensureConversation(item: Listing): Conversation {
  const current = conversations.find(thread => thread.itemId === item.id)
  if (current) return current

  const thread: Conversation = {
    id: `item-${item.id}`,
    itemId: item.id,
    seller: item.seller,
    unread: 0,
    updated: '刚刚',
    messages: [
      { id: `intro-${item.id}`, sender: 'system', text: '你可以在这里询问物品情况、提出报价或讨论交换方式。', time: '' },
    ],
  }
  conversations.unshift(thread)
  return thread
}
