export const DEFAULT_THEME_COLOR = '#0071e3'
export const DEFAULT_TITLE = 'LD Car Dealer ERP Demo'

const HEX_PATTERN = /^#[0-9a-fA-F]{6}$/

export function isValidHexColor(value: string | null | undefined): value is string {
  return typeof value === 'string' && HEX_PATTERN.test(value)
}

export function resolveThemeColor(value: string | null | undefined): string {
  return isValidHexColor(value) ? value : DEFAULT_THEME_COLOR
}

function parseHex(color: string): [number, number, number] {
  return [
    parseInt(color.slice(1, 3), 16),
    parseInt(color.slice(3, 5), 16),
    parseInt(color.slice(5, 7), 16),
  ]
}

function toHex(channel: number): string {
  return Math.round(Math.max(0, Math.min(255, channel)))
    .toString(16)
    .padStart(2, '0')
}

export function mixHex(color: string, target: string, weight: number): string {
  const [r1, g1, b1] = parseHex(color)
  const [r2, g2, b2] = parseHex(target)
  return (
    '#' +
    toHex(r1 + (r2 - r1) * weight) +
    toHex(g1 + (g2 - g1) * weight) +
    toHex(b1 + (b2 - b1) * weight)
  )
}

function channelLuminance(channel: number): number {
  const value = channel / 255
  return value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4)
}

export function contrastRatio(colorA: string, colorB: string): number {
  const [r1, g1, b1] = parseHex(colorA)
  const [r2, g2, b2] = parseHex(colorB)
  const lumA = 0.2126 * channelLuminance(r1) + 0.7152 * channelLuminance(g1) + 0.0722 * channelLuminance(b1)
  const lumB = 0.2126 * channelLuminance(r2) + 0.7152 * channelLuminance(g2) + 0.0722 * channelLuminance(b2)
  const lighter = Math.max(lumA, lumB)
  const darker = Math.min(lumA, lumB)
  return (lighter + 0.05) / (darker + 0.05)
}

export const MIN_TEXT_CONTRAST = 4.5

export function ensureAccessibleOnWhite(color: string): string {
  let candidate = color
  for (let step = 0; step <= 6; step += 1) {
    if (contrastRatio(candidate, '#ffffff') >= MIN_TEXT_CONTRAST) {
      return candidate
    }
    candidate = mixHex(color, '#000000', (step + 1) * 0.1)
  }
  return candidate
}

const LIGHT_WEIGHTS = [3, 5, 7, 8, 9] as const

export function buildThemeVariables(value: string | null | undefined): Record<string, string> {
  const primary = ensureAccessibleOnWhite(resolveThemeColor(value))
  const vars: Record<string, string> = { '--el-color-primary': primary }
  for (const level of LIGHT_WEIGHTS) {
    vars[`--el-color-primary-light-${level}`] = mixHex(primary, '#ffffff', level / 10)
  }
  vars['--el-color-primary-dark-2'] = mixHex(primary, '#000000', 0.2)
  return vars
}

export function applyTenantTheme(value: string | null | undefined): void {
  if (typeof document === 'undefined') return
  const vars = buildThemeVariables(value)
  const root = document.documentElement
  for (const [name, color] of Object.entries(vars)) {
    root.style.setProperty(name, color)
  }
}

export function clearTenantTheme(): void {
  if (typeof document === 'undefined') return
  const root = document.documentElement
  root.style.removeProperty('--el-color-primary')
  for (const level of LIGHT_WEIGHTS) {
    root.style.removeProperty(`--el-color-primary-light-${level}`)
  }
  root.style.removeProperty('--el-color-primary-dark-2')
}

export function applyTenantTitle(tenantName: string | null | undefined): void {
  if (typeof document === 'undefined') return
  const name = tenantName?.trim()
  document.title = name ? `${name} · ERP` : DEFAULT_TITLE
}
