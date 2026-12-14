export type ThemeKey = 'tech-blue' | 'obsidian-gold' | 'medical-teal' | 'cyber-neon'

export interface LargeScreenPalette {
  bgPage: string
  bgPanel: string
  bgPanelSolid: string
  bgCardInner: string
  borderPanel: string
  borderGlow: string
  primary: string
  primarySoft: string
  accentWarm: string
  accentWarmSoft: string
  accentCluster: string
  accentClusterSoft: string
  statusOk: string
  statusErr: string
  textMain: string
  textSub: string
  textMuted: string
  gridLine: string
  panelInset: string
  titleGrad: string
  topoFilter: string
}

export const THEME_OPTIONS: { value: ThemeKey; label: string }[] = [
  { value: 'tech-blue', label: '深蓝科技' },
  { value: 'obsidian-gold', label: '黑金商务' },
  { value: 'medical-teal', label: '医疗青绿' },
  { value: 'cyber-neon', label: '赛博霓虹' },
]

export const DEFAULT_THEME: ThemeKey = 'tech-blue'
export const THEME_STORAGE_KEY = 'mirror-dashboard-theme'

export const THEME_PALETTES: Record<ThemeKey, LargeScreenPalette> = {
  'tech-blue': {
    bgPage: '#030917',
    bgPanel: 'linear-gradient(180deg, rgba(10, 28, 62, 0.92) 0%, rgba(5, 16, 38, 0.96) 100%)',
    bgPanelSolid: '#061530',
    bgCardInner: 'rgba(11, 30, 66, 0.76)',
    borderPanel: 'rgba(56, 152, 255, 0.38)',
    borderGlow: '#00e1ff',
    primary: '#00e5ff',
    primarySoft: 'rgba(0, 229, 255, 0.18)',
    accentWarm: '#ffb300',
    accentWarmSoft: 'rgba(255, 179, 0, 0.22)',
    accentCluster: '#9b7bff',
    accentClusterSoft: 'rgba(155, 123, 255, 0.2)',
    statusOk: '#00e676',
    statusErr: '#ff5252',
    textMain: '#f2f8ff',
    textSub: '#b0cef0',
    textMuted: '#7195bf',
    gridLine: 'rgba(90, 155, 235, 0.1)',
    panelInset: 'inset 0 0 32px rgba(0, 140, 255, 0.14)',
    titleGrad: 'linear-gradient(180deg, #ffffff 15%, #7de8ff 95%)',
    topoFilter: 'contrast(1.08) saturate(1.15)',
  },
  'obsidian-gold': {
    bgPage: '#08090d',
    bgPanel: 'linear-gradient(180deg, rgba(22, 24, 31, 0.94) 0%, rgba(12, 14, 18, 0.97) 100%)',
    bgPanelSolid: '#101317',
    bgCardInner: 'rgba(30, 34, 43, 0.8)',
    borderPanel: 'rgba(245, 197, 99, 0.38)',
    borderGlow: '#f5c563',
    primary: '#26c6da',
    primarySoft: 'rgba(38, 198, 218, 0.16)',
    accentWarm: '#ff9800',
    accentWarmSoft: 'rgba(255, 152, 0, 0.22)',
    accentCluster: '#f5c563',
    accentClusterSoft: 'rgba(245, 197, 99, 0.18)',
    statusOk: '#00e676',
    statusErr: '#ff5252',
    textMain: '#fcf9f2',
    textSub: '#ddd2bc',
    textMuted: '#988f7d',
    gridLine: 'rgba(245, 197, 99, 0.08)',
    panelInset: 'inset 0 0 32px rgba(245, 197, 99, 0.09)',
    titleGrad: 'linear-gradient(180deg, #fffdf5 15%, #f5c563 95%)',
    topoFilter: 'sepia(0.55) hue-rotate(-14deg) saturate(1.35) contrast(1.06)',
  },
  'medical-teal': {
    bgPage: '#031318',
    bgPanel: 'linear-gradient(180deg, rgba(8, 38, 46, 0.92) 0%, rgba(4, 22, 28, 0.96) 100%)',
    bgPanelSolid: '#061c23',
    bgCardInner: 'rgba(11, 50, 58, 0.76)',
    borderPanel: 'rgba(29, 233, 182, 0.38)',
    borderGlow: '#1de9b6',
    primary: '#38bdf8',
    primarySoft: 'rgba(56, 189, 248, 0.18)',
    accentWarm: '#ff8a65',
    accentWarmSoft: 'rgba(255, 138, 101, 0.22)',
    accentCluster: '#1de9b6',
    accentClusterSoft: 'rgba(29, 233, 182, 0.18)',
    statusOk: '#1de9b6',
    statusErr: '#ff6b6b',
    textMain: '#f0fdfa',
    textSub: '#b0e8de',
    textMuted: '#6baaa1',
    gridLine: 'rgba(29, 233, 182, 0.1)',
    panelInset: 'inset 0 0 32px rgba(29, 233, 182, 0.11)',
    titleGrad: 'linear-gradient(180deg, #ffffff 15%, #5eead4 95%)',
    topoFilter: 'hue-rotate(-24deg) saturate(1.2) contrast(1.06)',
  },
  'cyber-neon': {
    bgPage: '#050314',
    bgPanel: 'linear-gradient(180deg, rgba(18, 12, 46, 0.94) 0%, rgba(9, 6, 26, 0.97) 100%)',
    bgPanelSolid: '#0d0924',
    bgCardInner: 'rgba(28, 19, 68, 0.78)',
    borderPanel: 'rgba(0, 240, 255, 0.44)',
    borderGlow: '#00f0ff',
    primary: '#00f0ff',
    primarySoft: 'rgba(0, 240, 255, 0.18)',
    accentWarm: '#ffe600',
    accentWarmSoft: 'rgba(255, 230, 0, 0.22)',
    accentCluster: '#ff2a85',
    accentClusterSoft: 'rgba(255, 42, 133, 0.2)',
    statusOk: '#00e676',
    statusErr: '#ff3b6b',
    textMain: '#f7f4ff',
    textSub: '#d0c3f7',
    textMuted: '#8f7ec7',
    gridLine: 'rgba(0, 240, 255, 0.1)',
    panelInset: 'inset 0 0 32px rgba(255, 42, 133, 0.12)',
    titleGrad: 'linear-gradient(180deg, #ffffff 15%, #00f0ff 95%)',
    topoFilter: 'hue-rotate(16deg) saturate(1.45) contrast(1.1)',
  },
}

export function paletteOf(theme: ThemeKey | undefined): LargeScreenPalette {
  return THEME_PALETTES[theme ?? DEFAULT_THEME] ?? THEME_PALETTES[DEFAULT_THEME]
}

// ECharts 需要具体颜色字符串；CSS 变量不能作为 canvas 颜色，这里统一从调色板取值。
export interface ChartColors {
  primary: string
  warm: string
  cluster: string
  ok: string
  err: string
  textMain: string
  textSub: string
  gridLine: string
}

export function chartColorsOf(theme: ThemeKey | undefined): ChartColors {
  const p = paletteOf(theme)
  return {
    primary: p.primary,
    warm: p.accentWarm,
    cluster: p.accentCluster,
    ok: p.statusOk,
    err: p.statusErr,
    textMain: p.textMain,
    textSub: p.textSub,
    gridLine: p.gridLine,
  }
}
