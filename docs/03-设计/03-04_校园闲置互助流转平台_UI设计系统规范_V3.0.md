# Campus Loop · Claude 暖调编辑风 UI 设计系统规范（Design System V3.0）

本规范对应 [03_UI设计_V3.0.pdf](../03_UI设计_V3.0.pdf)，基于 **Anthropic / Claude Warm Editorial Minimalism** 美学风格与中南大学实训任务书语义要求制定，供 **Vue 3 + TypeScript + Tailwind CSS** 前端开发直接复用。

## 1. 核心设计原则
1. **暖调纸张质感替代冷白惨灰**：主画布采用暖米羊皮纸色 `#FAF8F3`（外框 `#F1EDE5`），次级表面采用亚麻浅沙 `#F4F2EC`，可叠加极淡噪点纹理营造纸张触感。
2. **多层暖调阴影与内高光**：摒弃厚重纯黑投影，采用暖棕调多层柔和阴影（`rgba(60, 45, 30, ...)`）配合 `1px` 顶部内高光（`inset`），让卡片与按钮呈现克制的浮起质感。
3. **编辑级字体排版对比**：页面主标题与关键 KPI 数字优先采用衬线体（`"Noto Serif SC", Georgia, "STSong", serif`），正文与表单控件采用现代无衬线体（`"Noto Sans SC", system-ui, sans-serif`），单号/时间/API 采用等宽字体（`Consolas, monospace`）并开启 `font-feature-settings: "tnum"`。
4. **低饱和莫兰迪语义色**：严格保留任务书规定的五类业务语义色，全面降低饱和度以融入暖调画布。

## 2. CSS Design Tokens（可直接引入 Vue 3 `src/styles/tokens.css`）

```css
:root {
  /* 背景与表面 */
  --bg-canvas: #FAF8F3;       /* 主画布：Claude 暖米羊皮纸 */
  --bg-subtle: #F4F2EC;       /* 侧边栏 / 次级容器：亚麻浅沙 */
  --bg-muted: #ECE8DF;        /* 悬停 / 选中胶囊底色 */
  --bg-card: #FFFFFF;         /* 卡片纯白表面 */
  --bg-dark: #191817;         /* 深炭黑主视觉（登录左栏、信用主卡、集市 Banner） */

  /* 文字色阶 */
  --ink-primary: #1A1918;     /* 主标题与核心正文 */
  --ink-secondary: #4D4B46;   /* 次级正文 */
  --ink-muted: #868278;       /* 辅助说明、时间戳 */
  --ink-faint: #ABA79E;       /* 占位符与禁用文字 */

  /* 边框 */
  --border: #E6E0D4;          /* 默认卡片与分割线 */
  --border-strong: #D3CCBD;   /* 输入框与按钮描边 */

  /* 品牌点缀（Claude Terracotta 赤陶橙） */
  --brand: #C96442;
  --brand-hover: #B25435;
  --brand-soft: #FBF0EC;
  --brand-border: #EFD2C7;

  /* 语义色（低饱和出版物调色，严格对齐任务书） */
  --green: #2D6A56;           /* 主流程 / 以物易物 / 优秀信用 */
  --green-soft: #ECF4F0;
  --green-border: #C9E1D6;

  --blue: #3B668E;            /* 低价寄售 / 锁定状态 */
  --blue-soft: #EEF3F8;
  --blue-border: #CBDCEB;

  --purple: #6E5590;          /* 闲置快捐 / 公益社团 / 支持技能换物 */
  --purple-soft: #F3EFF8;
  --purple-border: #DCD2EA;

  --amber: #B5711A;           /* 待审核 / 加急专区 / 进行中 */
  --amber-soft: #FCF4E7;
  --amber-border: #F0DCB8;

  --red: #B84238;             /* 违约 / 驳回 / 危险操作 */
  --red-soft: #FBEFEB;
  --red-border: #EDCCC8;

  /* V3.0 暖调层级阴影与内高光 */
  --shadow-xs: 0 1px 0 rgba(255, 255, 255, 0.75) inset, 0 1px 2px rgba(60, 45, 30, 0.05);
  --shadow-sm: 0 1px 0 rgba(255, 255, 255, 0.85) inset, 0 1px 2px rgba(60, 45, 30, 0.05), 0 2px 6px -2px rgba(60, 45, 30, 0.06);
  --shadow-md: 0 1px 0 rgba(255, 255, 255, 0.90) inset, 0 1px 2px rgba(60, 45, 30, 0.04), 0 6px 16px -6px rgba(60, 45, 30, 0.10), 0 18px 36px -18px rgba(60, 45, 30, 0.10);
  --shadow-lg: 0 2px 4px rgba(60, 45, 30, 0.04), 0 12px 28px -8px rgba(60, 45, 30, 0.14), 0 32px 64px -24px rgba(60, 45, 30, 0.16);

  /* 字体 */
  --font-serif: "Noto Serif SC", Georgia, "STSong", serif;
  --font-sans: "Noto Sans SC", "Segoe UI", "Microsoft YaHei", sans-serif;
  --font-mono: Consolas, "SF Mono", monospace;

  /* 圆角与尺寸 */
  --radius-sm: 6px;
  --radius-md: 9px;
  --radius-lg: 12px;
  --radius-xl: 14px;
  --content-max-width: 1240px;
}
```

## 3. Tailwind CSS v4 接入映射（搭配 HyperUI / FlyonUI 结构复用）

如果前端工程采用 **Tailwind CSS v4**，可在 `src/styles/app.css` 中通过 `@theme` 映射上述变量，随后即可直接借鉴 **HyperUI / FlyonUI** 的布局与组件 HTML 结构，并自动获得 Claude 暖调质感：

```css
@import "tailwindcss";

@theme {
  --color-canvas: var(--bg-canvas);
  --color-subtle: var(--bg-subtle);
  --color-muted: var(--bg-muted);
  --color-ink: var(--ink-primary);
  --color-ink-secondary: var(--ink-secondary);
  --color-ink-muted: var(--ink-muted);
  --color-border-warm: var(--border);
  --color-brand: var(--brand);

  --font-serif: var(--font-serif);
  --font-sans: var(--font-sans);
  --font-mono: var(--font-mono);
}
```

### 开源组件结构参考建议
| 平台页面场景 | 推荐参考库 | 借鉴重点 |
| --- | --- | --- |
| 首页物品卡片、导航栏、分页、空状态 | **HyperUI** | 卡片网格栅格、Badge 定位、响应式间距 |
| 搜索筛选栏、发布表单、确认弹窗 | **HyperUI / FlyonUI** | 左侧筛选折叠面板、表单校验错误态、模态框 |
| 捐赠审核台、后台审核、数据看板表格 | **FlyonUI** | 高密度数据表头、复选框批量操作、统计卡片 |
| 主题切换与语义变量规范 | **daisyUI** | `surface / ink / semantic` 分层变量命名思路 |
