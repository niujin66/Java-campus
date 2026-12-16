import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { ApiError } from '../src/api/http'
import type { OrderDetail } from '../src/api/order'
import {
  APPOINT_PLACES, APPOINT_VERSION_INVALID_HINT, SKILL_NOT_READY_HINT,
  appointVersionLabel, buildSlotGrid, canAppoint, canVerify, describeAppointError,
  describeVerifyOutcome, extractVerifyCode, formatAppointTime, isSkillBlocked, validateAppoint,
} from '../src/lib/appoint'
import view from '../src/views/OrderAppointView.vue?raw'
import appointApi from '../src/api/appoint.ts?raw'
import app from '../src/App.vue?raw'
import detail from '../src/views/OrderDetailView.vue?raw'

const pagesStyles = readFileSync(new URL('../src/styles/pages.css', import.meta.url), 'utf8')
/** 32 位十六进制核销码（测试数据；视图源码里不允许出现任何硬编码核销码） */
const TOKEN = `${'a'.repeat(31)}b`

function orderOf(patch: Partial<OrderDetail> = {}): OrderDetail {
  return {
    orderId: 88,
    orderNo: 'LOOP202612050001',
    itemId: 1001,
    offerItemId: null,
    tradeMode: 'exchange',
    settlement: 'goods',
    dealPrice: null,
    orderStatus: 2,
    createTime: '2026-12-05T10:00:00',
    lockedItems: [1001],
    fromUserId: 11,
    toUserId: 22,
    actorRole: 'from',
    appointTime: null,
    appointPlace: null,
    appointVersion: null,
    finishTime: null,
    serviceProviderId: null,
    serviceProgress: null,
    serviceTerms: null,
    serviceDue: null,
    serviceDelivery: null,
    closeReason: null,
    ...patch,
  }
}

describe('appoint slot grid', () => {
  it('offers 25 half-hour slots from 09:00 to 21:00 on a future date', () => {
    const slots = buildSlotGrid('2026-12-06', new Date('2026-12-05T10:00:00'))
    expect(slots).toHaveLength(25)
    expect(slots[0]).toEqual({ value: '2026-12-06 09:00:00', label: '09:00', disabled: false })
    expect(slots[24]).toEqual({ value: '2026-12-06 21:00:00', label: '21:00', disabled: false })
    expect(slots.every(slot => slot.disabled === false)).toBe(true)
    expect(slots.map(slot => slot.label)).toContain('12:30')
  })

  it('greys out the slots that are already past on the same day', () => {
    const slots = buildSlotGrid('2026-12-06', new Date('2026-12-06T18:20:00'))
    const byLabel = new Map(slots.map(slot => [slot.label, slot.disabled]))
    expect(byLabel.get('09:00')).toBe(true)
    expect(byLabel.get('18:00')).toBe(true)
    expect(byLabel.get('17:30')).toBe(true)
    expect(byLabel.get('18:30')).toBe(false)
    expect(byLabel.get('21:00')).toBe(false)
  })

  it('also greys out caller-provided occupied slots', () => {
    const slots = buildSlotGrid('2026-12-06', new Date('2026-12-05T10:00:00'), ['2026-12-06 18:30:00'])
    const byValue = new Map(slots.map(slot => [slot.value, slot.disabled]))
    expect(byValue.get('2026-12-06 18:30:00')).toBe(true)
    expect(byValue.get('2026-12-06 18:00:00')).toBe(false)
    expect(slots.filter(slot => slot.disabled)).toHaveLength(1)
  })

  it('returns no slot for an empty or malformed date', () => {
    expect(buildSlotGrid('', new Date('2026-12-05T10:00:00'))).toEqual([])
    expect(buildSlotGrid('2026/12/06', new Date('2026-12-05T10:00:00'))).toEqual([])
  })
})

describe('appoint validation', () => {
  it('accepts an on-grid slot with a place', () => {
    expect(validateAppoint({ appointTime: '2026-12-06 18:00:00', appointPlace: '图书馆正门' })).toBeNull()
    expect(validateAppoint({ appointTime: '2026-12-06 21:00:00', appointPlace: '二食堂门口' })).toBeNull()
  })

  it('rejects off-grid minutes, out-of-range hours, empty and oversized places', () => {
    expect(validateAppoint({ appointTime: '2026-12-06 18:15:00', appointPlace: '图书馆正门' })).toMatch(/整点或半点/)
    expect(validateAppoint({ appointTime: '2026-12-06 08:30:00', appointPlace: '图书馆正门' })).toMatch(/09:00/)
    expect(validateAppoint({ appointTime: '2026-12-06 21:30:00', appointPlace: '图书馆正门' })).toMatch(/09:00/)
    expect(validateAppoint({ appointTime: '', appointPlace: '图书馆正门' })).toMatch(/时段/)
    expect(validateAppoint({ appointTime: '2026-12-06 18:00:00', appointPlace: '   ' })).toMatch(/自提点/)
    expect(validateAppoint({ appointTime: '2026-12-06 18:00:00', appointPlace: '点'.repeat(51) })).toMatch(/50 字/)
    expect(validateAppoint({ appointTime: '2026-12-06T18:00:00', appointPlace: '图书馆正门' })).toMatch(/yyyy-MM-dd HH:mm:ss/)
    expect(validateAppoint({ appointTime: '2026-12-06 18:00:00', appointPlace: '点'.repeat(50) })).toBeNull()
  })
})

describe('appoint formatters', () => {
  it('formats ISO and contract timestamps down to the minute', () => {
    expect(formatAppointTime('2026-12-05T18:00:00')).toBe('2026-12-05 18:00')
    expect(formatAppointTime('2026-12-06 18:00:00')).toBe('2026-12-06 18:00')
    expect(formatAppointTime('2026-12-07T18:00:00.000')).toBe('2026-12-07 18:00')
    expect(formatAppointTime('2026-12-07T18:00:00+08:00')).toBe('2026-12-07 18:00')
    expect(formatAppointTime(null)).toBe('尚未预约')
    expect(formatAppointTime(undefined)).toBe('尚未预约')
    expect(formatAppointTime('')).toBe('尚未预约')
  })

  it('labels the appoint version and hides the empty ones', () => {
    expect(appointVersionLabel(2)).toBe('V2')
    expect(appointVersionLabel(0)).toBe('尚未生成')
    expect(appointVersionLabel(null)).toBe('尚未生成')
    expect(appointVersionLabel(undefined)).toBe('尚未生成')
  })

  it('extracts the verify token from a full scan payload', () => {
    expect(extractVerifyCode(`campus-loop://order/verify?orderId=88&version=1&code=${TOKEN}`)).toBe(TOKEN)
    expect(extractVerifyCode(`  campus-loop://order/verify?orderId=88&version=1&code=${TOKEN}&from=scan  `)).toBe(TOKEN)
    expect(extractVerifyCode(`code=${TOKEN}`)).toBe(TOKEN)
    expect(extractVerifyCode(TOKEN)).toBe(TOKEN)
    expect(extractVerifyCode(`  ${TOKEN}\n`)).toBe(TOKEN)
    expect(extractVerifyCode(TOKEN.toUpperCase())).toBe(TOKEN.toUpperCase())
    expect(extractVerifyCode('完全不是核销码')).toBe('完全不是核销码')
    expect(extractVerifyCode('   ')).toBe('')
  })
})

describe('appoint error mapping', () => {
  it('keeps the business meaning of 1001 / 1003 / 2005 / 2011 / 2012 / 2017 / 1002 / 1005', () => {
    const code2011 = describeAppointError(new ApiError(2011, '核销码无效', 400))
    expect(`${code2011.text}${code2011.hint}`).toContain('作废')
    expect(`${code2011.text}${code2011.hint}`).toContain('刷新')

    const code2017 = describeAppointError(new ApiError(2017, '预约版本已变化', 409))
    expect(`${code2017.text}${code2017.hint}`).toContain('版本')
    expect(`${code2017.text}${code2017.hint}`).toContain('重提')

    const code2005 = describeAppointError(new ApiError(2005, '当前状态不允许', 409))
    expect(`${code2005.text}${code2005.hint}`).toContain('service_progress=2')
    expect(`${code2005.text}${code2005.hint}`).toContain('orderStatus=1')

    const code2012 = describeAppointError(new ApiError(2012, '订单已完成', 409))
    expect(`${code2012.text}${code2012.hint}`).toContain('已完成')
    expect(`${code2012.text}${code2012.hint}`).toContain('取消')

    const code1003 = describeAppointError(new ApiError(1003, '非参与方', 403))
    expect(`${code1003.text}${code1003.hint}`).toContain('无权')
    expect(`${code1003.text}${code1003.hint}`).toContain('双方')

    const code1001 = describeAppointError(new ApiError(1001, '时段不合法', 400))
    expect(`${code1001.text}${code1001.hint}`).toContain('50 字')

    const code1002 = describeAppointError(new ApiError(1002, '', 401))
    expect(`${code1002.text}${code1002.hint}`).toContain('登录')
    const code1005 = describeAppointError(new ApiError(1005, '', 403))
    expect(`${code1005.text}${code1005.hint}`).toContain('登录')
  })

  it('falls back to the message or a generic network hint', () => {
    expect(describeAppointError(new Error('boom')).text).toBe('boom')
    expect(describeAppointError(new ApiError(9999, '', 500)).text).toContain('网络或系统繁忙')
    expect(describeAppointError(null).text).toContain('网络或系统繁忙')
  })
})

describe('verify outcome', () => {
  it('reports a first-time verification as success', () => {
    const outcome = describeVerifyOutcome({
      orderId: 88, orderStatus: 3, finishTime: '2026-12-06T18:05:00', alreadyVerified: false,
    })
    expect(outcome.tone).toBe('success')
    expect(outcome.text).toContain('2026-12-06 18:05')
  })

  it('reports a repeated scan as an idempotent repeat with the original finish time', () => {
    const outcome = describeVerifyOutcome({
      orderId: 88, orderStatus: 3, finishTime: '2026-12-06T18:05:00', alreadyVerified: true,
    })
    expect(outcome.tone).toBe('repeat')
    expect(outcome.text).toContain('2026-12-06 18:05')
    expect(outcome.text).toContain('重复扫码')
    expect(outcome.text).toContain('不重复计分')
  })
})

describe('appoint / verify availability', () => {
  it('allows appointing on 1 and 2, verifying only on 2', () => {
    expect(canAppoint(orderOf({ orderStatus: 1 }))).toBe(true)
    expect(canVerify(orderOf({ orderStatus: 1 }))).toBe(false)
    expect(canAppoint(orderOf({ orderStatus: 2 }))).toBe(true)
    expect(canVerify(orderOf({ orderStatus: 2 }))).toBe(true)
    expect(canAppoint(orderOf({ orderStatus: 0 }))).toBe(false)
    expect(canAppoint(orderOf({ orderStatus: 3 }))).toBe(false)
    expect(canVerify(orderOf({ orderStatus: 3 }))).toBe(false)
    expect(canAppoint(null)).toBe(false)
    expect(canVerify(null)).toBe(false)
  })

  it('keeps skill orders blocked until serviceProgress reaches 2', () => {
    const skill = (orderStatus: number, serviceProgress: number | null) =>
      orderOf({ orderStatus, settlement: 'skill', tradeMode: 'consign', serviceProgress })
    expect(canAppoint(skill(2, 0))).toBe(false)
    expect(canAppoint(skill(2, 1))).toBe(false)
    expect(canAppoint(skill(1, 1))).toBe(false)
    expect(canAppoint(skill(2, 2))).toBe(true)
    expect(canAppoint(skill(1, 2))).toBe(true)
    expect(canVerify(skill(2, 1))).toBe(false)
    expect(canVerify(skill(2, 2))).toBe(true)
    expect(canVerify(skill(1, 2))).toBe(false)
    expect(isSkillBlocked(skill(2, 1))).toBe(true)
    expect(isSkillBlocked(skill(2, 2))).toBe(false)
    expect(isSkillBlocked(orderOf({ orderStatus: 2 }))).toBe(false)
    expect(SKILL_NOT_READY_HINT).toContain('service_progress=2')
  })
})

describe('UI 09 view contract', () => {
  const structureClasses = [
    'appoint-page', 'appoint-head', 'appoint-version-card', 'appoint-version-badge',
    'appoint-slot-grid', 'appoint-slot', 'appoint-qr-panel', 'appoint-qr-frame',
    'appoint-qr-image', 'appoint-code', 'appoint-verify-form', 'appoint-guard',
    'appoint-version-note', 'appoint-banner',
  ]

  it('renders the appoint structure and defines every class in pages.css', () => {
    expect(view).toContain('class="appoint-slot-grid"')
    expect(view).toContain('class="appoint-slot"')
    expect(view).toContain('class="appoint-qr-frame"')
    expect(view).toContain('class="appoint-code"')
    expect(view).toContain('class="appoint-verify-form"')
    expect(view).toContain('class="appoint-guard"')
    expect(view).toContain('aria-pressed')
    expect(view).toContain('APPOINT &amp; VERIFY')
    expect(view).toContain('预约面交与现场核销')
    expect(view).toContain('APPOINT_PLACES')
    for (const className of structureClasses) {
      expect(view).toContain(className)
      expect(pagesStyles).toContain(`.${className}`)
    }
    expect(APPOINT_PLACES.length).toBeGreaterThanOrEqual(5)
    expect(APPOINT_PLACES.length).toBeLessThanOrEqual(6)
    expect(APPOINT_PLACES).toContain('图书馆正门')
  })

  it('uses only the frozen appoint / qrcode / verify endpoints and hard-codes no verify code', () => {
    expect(view).toContain('fetchOrderDetail')
    expect(view).toContain('submitAppoint')
    expect(view).toContain('fetchOrderQrCode')
    expect(view).toContain('submitVerify')
    expect(view).toContain('expectedVersion')
    expect(view).toContain("current.appointVersion ?? 0")
    expect(view).not.toMatch(/[0-9a-fA-F]{32}/)
    expect(appointApi).toContain("'/order/appoint'")
    expect(appointApi).toContain("'/order/qrcode'")
    expect(appointApi).toContain("'/order/verify'")
    expect(appointApi).toContain('expectedVersion: number')
    expect(APPOINT_VERSION_INVALID_HINT).toContain('2011')
  })

  it('keeps the verify code out of the order detail contract', () => {
    expect(appointApi).toContain('核销码只由 `/order/qrcode` 回传')
    expect(detail).not.toContain('verifyCode')
  })

  it('wires the 08 → 09 entry and the order-appoint route', () => {
    expect(app).toContain("import OrderAppointView from './views/OrderAppointView.vue'")
    expect(app).toContain("'order-appoint': 'order-appoint-view'")
    expect(app).toContain('<OrderAppointView')
    expect(app).toContain(":order-id=\"String(route.params.id ?? '')\"")
    expect(detail).toContain("name: 'order-appoint'")
    expect(detail).toContain('预约面交 / 改约 / 扫码核销')
    expect(detail).toContain('预约面交与扫码核销在「预约面交」页完成，本页不展示核销码。')
    expect(detail).toContain('SKILL_NOT_READY_HINT')
    expect(detail).toContain('appointEntryBlocked')
  })
})
