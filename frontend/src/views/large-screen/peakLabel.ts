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

// 分时峰值标签水平偏移（R49）：先做绘图区边界避让，再基于校正后的标签范围检查与当前小时
// 时间标记的水平重叠（含同小时及相邻小时）；冲突时错开显示，优先远离时间标记所在方向，
// 放不下时改放另一侧，并保持在绘图区边界内。
export function computeHourlyPeakLabelDx(
  peakX: number,
  plotLeft: number,
  plotRight: number,
  labelWidth: number,
  currentHourLabelWidth: number | null,
  clear = 12,
  gap = 4,
  currentHourX = peakX,
): number {
  if (![peakX, plotLeft, plotRight, labelWidth].every((v) => Number.isFinite(v))) return 0
  if (plotRight <= plotLeft) return 0
  if (currentHourLabelWidth == null || !Number.isFinite(currentHourLabelWidth) || currentHourLabelWidth <= 0) {
    return computePeakLabelDx(peakX, plotLeft, plotRight, labelWidth, clear)
  }
  const hourX = Number.isFinite(currentHourX) ? currentHourX : peakX
  const halfLabel = labelWidth / 2
  const halfMarker = currentHourLabelWidth / 2
  const minLeft = plotLeft + clear
  const maxRight = plotRight - clear
  const markerLeft = hourX - halfMarker
  const markerRight = hourX + halfMarker
  const boundaryDx = computePeakLabelDx(peakX, plotLeft, plotRight, labelWidth, clear)
  const labelLeft = peakX - halfLabel + boundaryDx
  const labelRight = peakX + halfLabel + boundaryDx
  if (labelRight + gap <= markerLeft || labelLeft >= markerRight + gap) {
    return boundaryDx
  }
  const rightLabelLeft = markerRight + gap
  const rightFits = rightLabelLeft >= minLeft && rightLabelLeft + labelWidth <= maxRight
  const leftLabelRight = markerLeft - gap
  const leftFits = leftLabelRight - labelWidth >= minLeft && leftLabelRight <= maxRight
  const rightDx = rightLabelLeft + halfLabel - peakX
  const leftDx = leftLabelRight - halfLabel - peakX
  if (hourX <= peakX) {
    if (rightFits) return rightDx
    if (leftFits) return leftDx
  } else {
    if (leftFits) return leftDx
    if (rightFits) return rightDx
  }
  const spaceLeft = markerLeft - minLeft
  const spaceRight = maxRight - markerRight
  if (spaceRight >= spaceLeft) {
    const center = Math.min(markerRight + gap + halfLabel, maxRight - halfLabel)
    return center - peakX
  }
  const center = Math.max(markerLeft - gap - halfLabel, minLeft + halfLabel)
  return center - peakX
}
