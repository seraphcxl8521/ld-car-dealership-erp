export const DEFAULT_THEME_COLOR = '#0071e3'
export const DEFAULT_TITLE = 'LD Car Dealer ERP Demo'
export const THEME_STORAGE_KEY = 'ld-erp-theme'

export type ThemeMode = 'light' | 'dark'

const HEX_PATTERN = /^#[0-9a-fA-F]{6}$/
const DARK_SURFACE = '#2c2c2e'
const DARK_TEXT = '#0b0b0d'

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

export function ensureAccessibleOnDark(color: string): string {
  let candidate = color
  for (let step = 0; step <= 10; step += 1) {
    if (
      contrastRatio(candidate, DARK_SURFACE) >= MIN_TEXT_CONTRAST &&
      contrastRatio(candidate, DARK_TEXT) >= MIN_TEXT_CONTRAST
    ) {
      return candidate
    }
    candidate = mixHex(color, '#ffffff', (step + 1) * 0.08)
  }
  return candidate
}

const LIGHT_WEIGHTS = [3, 5, 7, 8, 9] as const

export function buildThemeVariables(
  value: string | null | undefined,
  mode: ThemeMode = 'light',
): Record<string, string> {
  const raw = resolveThemeColor(value)
  if (mode === 'dark') {
    const primary = ensureAccessibleOnDark(raw)
    const hover = mixHex(primary, '#ffffff', 0.16)
    const active = mixHex(primary, '#ffffff', 0.28)
    const vars: Record<string, string> = {
      '--el-color-primary': primary,
      '--color-primary-hover': hover,
      '--color-primary-active': active,
      '--el-color-primary-dark-2': hover,
    }
    for (const level of LIGHT_WEIGHTS) {
      vars[`--el-color-primary-light-${level}`] = mixHex(primary, DARK_SURFACE, level / 10)
    }
    return vars
  }
  const primary = ensureAccessibleOnWhite(raw)
  const vars: Record<string, string> = {
    '--el-color-primary': primary,
    '--color-primary-hover': mixHex(primary, '#000000', 0.15),
    '--color-primary-active': mixHex(primary, '#000000', 0.25),
  }
  for (const level of LIGHT_WEIGHTS) {
    vars[`--el-color-primary-light-${level}`] = mixHex(primary, '#ffffff', level / 10)
  }
  vars['--el-color-primary-dark-2'] = mixHex(primary, '#000000', 0.2)
  return vars
}

let activeTenantColor: string | null = null

export function getThemeMode(): ThemeMode {
  if (typeof document === 'undefined') return 'light'
  return document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light'
}

export function getStoredThemeMode(): ThemeMode {
  if (typeof localStorage === 'undefined') return 'light'
  return localStorage.getItem(THEME_STORAGE_KEY) === 'dark' ? 'dark' : 'light'
}

export function applyThemeMode(mode: ThemeMode): void {
  if (typeof document === 'undefined') return
  document.documentElement.dataset.theme = mode
  if (typeof localStorage !== 'undefined') {
    localStorage.setItem(THEME_STORAGE_KEY, mode)
  }
  if (activeTenantColor) {
    applyTenantTheme(activeTenantColor, mode)
  }
}

export function initThemeMode(): ThemeMode {
  const mode = getStoredThemeMode()
  if (typeof document !== 'undefined') {
    document.documentElement.dataset.theme = mode
  }
  return mode
}

export function toggleThemeMode(): ThemeMode {
  const next: ThemeMode = getThemeMode() === 'dark' ? 'light' : 'dark'
  applyThemeMode(next)
  return next
}

export function applyTenantTheme(
  value: string | null | undefined,
  mode: ThemeMode = getThemeMode(),
): void {
  if (typeof document === 'undefined') return
  activeTenantColor = resolveThemeColor(value)
  const vars = buildThemeVariables(activeTenantColor, mode)
  const root = document.documentElement
  for (const [name, color] of Object.entries(vars)) {
    root.style.setProperty(name, color)
  }
}

export function clearTenantTheme(): void {
  if (typeof document === 'undefined') return
  activeTenantColor = null
  const root = document.documentElement
  root.style.removeProperty('--el-color-primary')
  root.style.removeProperty('--color-primary-hover')
  root.style.removeProperty('--color-primary-active')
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
