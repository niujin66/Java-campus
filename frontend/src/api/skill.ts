import { apiGet, apiPost } from './http'
import type { Page } from './order'

/**
 * 技能交换板块（B14～B17 / X16）接口封装
 */
export interface SkillSummary {
  skillId: number
  userId: number
  skillName: string
  /** 1 我能提供 / 2 我需要 */
  skillType: number
  level: string | null
  status: number
  expectSkill: string | null
  publisherName: string | null
  campus: string | null
  createTime: string | null
}

export interface SkillDetail extends SkillSummary {
  description: string | null
  complementary: boolean
  complementaryReasons: string[]
  creditScore: number | null
}

export interface SkillPublishInput {
  skillName: string
  skillType: 1 | 2
  level?: string
  description?: string
  expectSkill?: string
}

export interface SkillPublishResult {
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

/** B15 公开技能分页列表 */
export const fetchSkillList = (params: {
  page?: number
  pageSize?: number
  keyword?: string
  skillType?: number
} = {}) => apiGet<Page<SkillSummary>>('/skill/list', { params })

/** B14 发布技能 */
export const publishSkill = (input: SkillPublishInput) =>
  apiPost<SkillPublishResult>('/skill/publish', input)

/** B16 技能详情与互补分析 */
export const fetchSkillDetail = (skillId: number) =>
  apiGet<SkillDetail>('/skill/detail', { params: { skillId } })

/** B17 发起技能互换邀约 */
export const inviteSkill = (input: SkillInviteInput) =>
  apiPost<SkillInviteResult>('/skill/invite', input)

/** X16 受邀方答复技能邀约 */
export const respondSkillInvite = (notifyId: number, decision: 'accept' | 'decline') =>
  apiPost<SkillInviteResult>('/skill/invite/respond', { notifyId, decision })

/** 查询本人有效技能 */
export const fetchMySkills = () => apiGet<SkillSummary[]>('/skill/my')
