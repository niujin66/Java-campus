import { describe, expect, it } from 'vitest'
import {
  DEFAULT_CAMPUS_OPTIONS,
  formatStatNumber,
  formatUpdatedAt,
  isValidIsoDate,
  mergeCampusNames,
  presetStatsRange,
  settlementLabel,
  statsExportFilename,
  validateStatsRange,
} from '../src/lib/stats'

describe('stats date helpers', () => {
  it('builds 7/30 day presets ending at yesterday', () => {
    const today = new Date(2026, 11, 26)
    expect(presetStatsRange(7, today)).toEqual({ startDate: '2026-12-19', endDate: '2026-12-25' })
    expect(presetStatsRange(30, today)).toEqual({ startDate: '2026-11-26', endDate: '2026-12-25' })
  })

  it('crosses year and leap-month boundaries with local calendar dates', () => {
    expect(presetStatsRange(7, new Date(2026, 0, 3)))
      .toEqual({ startDate: '2025-12-27', endDate: '2026-01-02' })
    expect(presetStatsRange(7, new Date(2024, 2, 2)))
      .toEqual({ startDate: '2024-02-24', endDate: '2024-03-01' })
  })

  it('rejects missing, malformed, reversed and over-long ranges', () => {
    expect(validateStatsRange('', '2026-12-25')).toBe('请选择开始日期和结束日期')
    expect(validateStatsRange('2026-13-01', '2026-12-25')).toBe('日期格式应为 yyyy-MM-dd')
    expect(validateStatsRange('2026-02-30', '2026-03-01')).toBe('日期格式应为 yyyy-MM-dd')
    expect(validateStatsRange('2026-12-26', '2026-12-25')).toBe('开始日期不能晚于结束日期')
    expect(validateStatsRange('2026-12-20', '2026-12-25')).toBeNull()
    expect(validateStatsRange('2000-01-01', '2026-12-25')).toBe('统计区间不能超过 3660 天')
  })

  it('validates leap days without Date constructor quirks', () => {
    expect(isValidIsoDate('2024-02-29')).toBe(true)
    expect(isValidIsoDate('2025-02-29')).toBe(false)
    expect(isValidIsoDate('2026-04-31')).toBe(false)
    expect(isValidIsoDate('2026-1-1')).toBe(false)
  })

  it('formats aggregate update time from ISO and SQL style timestamps', () => {
    expect(formatUpdatedAt(null)).toBe('暂无预聚合数据')
    expect(formatUpdatedAt('2026-12-26T01:05:00')).toBe('2026-12-26 01:05')
    expect(formatUpdatedAt('2026-12-26 01:05:00')).toBe('2026-12-26 01:05')
  })
})

describe('stats labels and export', () => {
  it('keeps the required campus vocabulary and merges newly discovered campuses', () => {
    expect(DEFAULT_CAMPUS_OPTIONS).toEqual(['校本部', '新校区', '铁道校区', '湘雅校区'])
    expect(mergeCampusNames(['校本部', '新校区'], [' 新校区 ', '本部', '其他', '']))
      .toEqual(['校本部', '新校区', '本部', '其他'])
  })

  it('maps settlement values to the three UI labels', () => {
    expect(settlementLabel('goods')).toBe('以物易物')
    expect(settlementLabel('cash')).toBe('低价寄售')
    expect(settlementLabel('skill')).toBe('技能换物')
    expect(settlementLabel('other')).toBe('other')
  })

  it('formats KPI numbers and export file names', () => {
    expect(formatStatNumber(null)).toBe('0')
    expect(formatStatNumber(1286)).toMatch(/1[,.]?286/)
    expect(statsExportFilename({ startDate: '2026-12-20', endDate: '2026-12-26' }))
      .toBe('stats-2026-12-20_2026-12-26.csv')
  })
})
