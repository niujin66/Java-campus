import { apiGet, apiPost } from './http'
import type { Page } from './order'

/**
 * 技能交换板块（B14～B17 / X16 / 关闭与配额）接口封装
 * 对齐后端 SkillController / SkillSummaryVO / SkillDetailVO / SkillQuotaVO
 */
export interface SkillSummary {
  skillId: number
  userId: number
  skillName: string
  /** 1 我能提供 / 2 我需要 */
  skillType: number
  level: string | null
  status: number
}

export interface SkillDetail extends SkillSummary {
  description: string | null
  expectSkill: string | null
  complementary: boolean
  matchReasons: string[]
}

export interface SkillQuota {
  offerUsed: number
  offerLimit: number
  wantedUsed: number
  wantedLimit: number
}

export interface SkillPublishInput {
  skillName: string
  skillType: 1 | 2
  level?: string
  description?: string
  expectSkill?: string
}

export interface SkillResult {
  skillId: number
  status: number
}

export interface SkillInviteInput {
  skillId: number
  message?: string
  requestKey: string
}

export interface SkillInviteResult {
  notifyId: number
  decision: string
}

export function skillTypeLabel(skillType: number): string {
  return skillType === 1 ? '我能提供' : '我需要'
}

/** B15 公开技能分页列表（支持方向、熟练度、关键词、仅看互补过滤） */
export const fetchSkillList = (params: {
  page?: number
  pageSize?: number
  keyword?: string
  skillType?: number
  level?: string
  onlyComplementary?: boolean
} = {}) => apiGet<Page<SkillSummary>>('/skill/list', { params })

/** B14 发布技能 */
export const publishSkill = (input: SkillPublishInput) =>
  apiPost<SkillResult>('/skill/publish', input)

/** B16 技能详情与互补分析 */
export const fetchSkillDetail = (skillId: number) =>
  apiGet<SkillDetail>('/skill/detail', { params: { skillId } })

/** B17 发起技能互换邀约 */
export const inviteSkill = (input: SkillInviteInput) =>
  apiPost<SkillInviteResult>('/skill/invite', input)

/** X16 受邀方答复技能邀约 */
export const respondSkillInvite = (notifyId: number, decision: 'accept' | 'decline') =>
  apiPost<SkillInviteResult>('/skill/invite/respond', { notifyId, decision })

/** 关闭本人发布的技能 */
export const closeSkill = (skillId: number) =>
  apiPost<SkillResult>('/skill/close', { skillId })

/** 查询本人当前两方向有效技能配额（最多各 3 条） */
export const fetchSkillQuota = () => apiGet<SkillQuota>('/skill/quota')
