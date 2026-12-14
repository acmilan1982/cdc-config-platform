// 峰值气泡标签的水平边界避让（R4-补充01）。
// 标签默认以峰值数据点为水平中心；当中心布局会侵入绘图区左右边界时，
// 返回需要施加的水平像素偏移（正值右移、负值左移、0 保持居中）。
// clear 为标签边缘与绘图区边界之间需保留的净距（默认 12px，要求下限 8px）。
export function computePeakLabelDx(
  peakX: number,
  plotLeft: number,
  plotRight: number,
  labelWidth: number,
  clear = 12,
): number {
  if (![peakX, plotLeft, plotRight, labelWidth].every((v) => Number.isFinite(v))) return 0
  if (plotRight <= plotLeft) return 0
  const half = labelWidth / 2
  const left = peakX - half
  const right = peakX + half
  const minLeft = plotLeft + clear
  const maxRight = plotRight - clear
  // 优先保证左侧（贴近纵轴最高刻度一侧）净距；首日峰值向右偏移。
  if (left < minLeft) return minLeft - left
  // 末日峰值向左偏移，避免超出右侧绘图区被裁切。
  if (right > maxRight) return maxRight - right
  return 0
}
