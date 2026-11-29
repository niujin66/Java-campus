import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import header from '../src/components/SiteHeader.vue?raw'
import form from '../src/views/PublishView.vue?raw'
import market from '../src/views/MarketplaceView.vue?raw'
import community from '../src/views/CommunityView.vue?raw'
import bootstrap from '../src/main.ts?raw'
import messages from '../src/views/MessagesView.vue?raw'
import app from '../src/App.vue?raw'

const messageStyles = readFileSync(new URL('../src/styles/messages.css', import.meta.url), 'utf8')

describe('Campus Loop design feedback', () => {
  it('makes the six primary navigation links evenly distributed', () => {
    expect(header).toContain('class="nav-tabs"')
    expect(header).toContain('v-for="tab in tabs"')
    expect(bootstrap).toContain("import './styles/refinement.css'")
  })

  it('clearly labels the publishing title field before item categories', () => {
    const titlePosition = form.indexOf('物品标题 <span>*</span>')
    const categoryPosition = form.indexOf('物品分类 <span>*</span>')
    expect(titlePosition).toBeGreaterThan(-1)
    expect(titlePosition).toBeLessThan(categoryPosition)
    expect(form).toContain('class="field title-field"')
  })

  it('uses text-first product categories instead of decorative icon tiles', () => {
    expect(market).not.toContain('class="category-icon"')
    expect(market).not.toContain('class="category-chevron"')
    expect(market).toContain('class="category-tile"')
  })

  it('uses a flatter hero without floating product cards', () => {
    expect(market).not.toContain('hero-art-card')
    expect(market).not.toContain('hero-art-sticker')
    expect(community).not.toContain('community-orbit')
    expect(community).toContain('community-graphic-word')
  })

  it('uses a full-height messages workspace without a large demo hero or legacy drawer', () => {
    expect(messages).toContain('class="messages-workspace"')
    expect(messages).toContain('class="messages-demo-label"')
    expect(messages).not.toContain('class="section-eyebrow">MESSAGES')
    expect(messages).not.toContain('所有操作均为本地界面演示')
    expect(messageStyles).toContain('height:calc(100dvh - 146px)')
    expect(messageStyles).toContain('grid-template-columns:340px minmax(0,1fr)')
    expect(app).toContain('<MessagesView')
    expect(app).not.toContain('<ChatDrawer')
  })
})
