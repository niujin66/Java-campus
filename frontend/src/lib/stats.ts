export type StatsPreset = '7' | '30' | 'custom'

export interface DateRange {
  startDate: string
  endDate: string
}

export const ALL_CAMPUS = '全部校区'

/** 与物品发布页、首页推荐统一后的校区口径（展示时再合并库中实际出现的校区）。 */
export const DEFAULT_CAMPUS_OPTIONS = ['校本部', '新校区', '铁道校区', '湘雅校区']

export const SETTLEMENT_LABELS: Record<string, string> = {
  goods: '以物易物',
  cash: '低价寄售',
  skill: '技能换物',
}

function pad(value: number): string {
  return String(value).padStart(2, '0')
}

/** 用本地年月日拼 ISO 日期，避免 toISOString() 的 UTC 偏移把日期减一天。 */
export function formatIsoDate(date: Date): string {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

function daysInMonth(year: number, month: number): number {
  if (month === 2) {
    const leap = (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0
    return leap ? 29 : 28
  }
  return [4, 6, 9, 11].includes(month) ? 30 : 31
}

export function isValidIsoDate(value: string): boolean {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  if (!match) return false
  const year = Number(match[1])
  const month = Number(match[2])
  const day = Number(match[3])
  if (year < 1 || month < 1 || month > 12 || day < 1) return false
  return day <= daysInMonth(year, month)
}

/**
 * 预设区间的截止日是「昨日」：每日 01:00 才预聚合昨日数据，
 * 若把今天算进预设区间，最后一个点永远是 0，容易被误读为断档。
 */
export function presetStatsRange(days: number, today: Date = new Date()): DateRange {
  const span = Math.max(1, Math.floor(days))
  const end = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  end.setDate(end.getDate() - 1)
  const start = new Date(end.getFullYear(), end.getMonth(), end.getDate())
  start.setDate(start.getDate() - (span - 1))
  return { startDate: formatIsoDate(start), endDate: formatIsoDate(end) }
}

/** 与服务端一致的区间校验；返回 null 表示通过。 */
export function validateStatsRange(startDate: string, endDate: string): string | null {
  if (!startDate || !endDate) return '请选择开始日期和结束日期'
  if (!isValidIsoDate(startDate) || !isValidIsoDate(endDate)) return '日期格式应为 yyyy-MM-dd'
  if (startDate > endDate) return '开始日期不能晚于结束日期'
  const start = Date.parse(`${startDate}T00:00:00Z`)
  const end = Date.parse(`${endDate}T00:00:00Z`)
  if (Number.isFinite(start) && Number.isFinite(end) && (end - start) / 86_400_000 > 3660) {
    return '统计区间不能超过 3660 天'
  }
  return null
}

/** 后端 LocalDateTime 可能是 ISO 或 "yyyy-MM-dd HH:mm:ss"，这里统一展示到分钟。 */
export function formatUpdatedAt(value: string | null | undefined): string {
  if (!value) return '暂无预聚合数据'
  const text = value.trim()
  const matched = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/.exec(text)
  if (matched) return `${matched[1]} ${matched[2]}`
  const parsed = new Date(text)
  if (Number.isNaN(parsed.getTime())) return text
  return `${parsed.getFullYear()}-${pad(parsed.getMonth() + 1)}-${pad(parsed.getDate())} ${pad(parsed.getHours())}:${pad(parsed.getMinutes())}`
}

export function formatStatNumber(value: number | null | undefined): string {
  if (value == null || !Number.isFinite(value)) return '0'
  return new Intl.NumberFormat('zh-CN').format(value)
}

export function settlementLabel(value: string): string {
  return SETTLEMENT_LABELS[value] ?? value
}

export function mergeCampusNames(current: string[], incoming: string[]): string[] {
  const merged = [...current]
  for (const name of incoming) {
    const trimmed = name?.trim()
    if (trimmed && !merged.includes(trimmed)) merged.push(trimmed)
  }
  return merged
}

export function statsExportFilename(range: DateRange): string {
  return `stats-${range.startDate}_${range.endDate}.csv`
}
