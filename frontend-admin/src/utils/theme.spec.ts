import { afterEach, describe, expect, it } from 'vitest'
import {
  DEFAULT_THEME_COLOR,
  DEFAULT_TITLE,
  THEME_STORAGE_KEY,
  applyThemeMode,
  applyTenantTheme,
  applyTenantTitle,
  buildThemeVariables,
  clearTenantTheme,
  contrastRatio,
  ensureAccessibleOnDark,
  ensureAccessibleOnWhite,
  getThemeMode,
  getStoredThemeMode,
  initThemeMode,
  isValidHexColor,
  MIN_TEXT_CONTRAST,
  mixHex,
  resolveThemeColor,
  toggleThemeMode,
} from './theme'

afterEach(() => {
  clearTenantTheme()
  applyTenantTitle(null)
  delete document.documentElement.dataset.theme
  localStorage.clear()
})

describe('theme color', () => {
  it('validates six-digit hex colors only', () => {
    expect(isValidHexColor('#1f6feb')).toBe(true)
    expect(isValidHexColor('#0F766E')).toBe(true)
    expect(isValidHexColor('1f6feb')).toBe(false)
    expect(isValidHexColor('#12g456')).toBe(false)
    expect(isValidHexColor('red;background:url(x)')).toBe(false)
    expect(isValidHexColor(null)).toBe(false)
  })

  it('falls back to the default color for invalid or missing values', () => {
    expect(DEFAULT_THEME_COLOR).toBe('#0071e3')
    expect(resolveThemeColor('#0f766e')).toBe('#0f766e')
    expect(resolveThemeColor(null)).toBe(DEFAULT_THEME_COLOR)
    expect(resolveThemeColor('bad')).toBe(DEFAULT_THEME_COLOR)
  })

  it('mixes hex colors toward white and black', () => {
    expect(mixHex('#000000', '#ffffff', 0.5)).toBe('#808080')
    expect(mixHex('#000000', '#000000', 0.2)).toBe('#000000')
  })

  it('builds element-plus primary variables with light and dark variants', () => {
    const vars = buildThemeVariables('#1f6feb')
    expect(vars['--el-color-primary']).toBe('#1f6feb')
    expect(vars['--el-color-primary-light-3']).toBeDefined()
    expect(vars['--el-color-primary-light-9']).toBeDefined()
    expect(vars['--el-color-primary-dark-2']).toBeDefined()
  })

  it('applies and clears css variables on the document root', () => {
    applyTenantTheme('#0f766e')
    const style = document.documentElement.style
    expect(style.getPropertyValue('--el-color-primary')).toBe('#0f766e')
    expect(style.getPropertyValue('--el-color-primary-light-5')).not.toBe('')
    expect(style.getPropertyValue('--el-color-primary-dark-2')).not.toBe('')
    clearTenantTheme()
    expect(style.getPropertyValue('--el-color-primary')).toBe('')
  })

  it('computes WCAG contrast and darkens light colors until readable on white', () => {
    expect(contrastRatio('#ffffff', '#000000')).toBeCloseTo(21, 0)
    expect(contrastRatio('#1f6feb', '#ffffff')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
    expect(contrastRatio('#0f766e', '#ffffff')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
    const adjusted = ensureAccessibleOnWhite('#f2d675')
    expect(adjusted).not.toBe('#f2d675')
    expect(contrastRatio(adjusted, '#ffffff')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
    expect(ensureAccessibleOnWhite('#1f6feb')).toBe('#1f6feb')
  })

  it('lightens tenant colors for dark mode so they stay readable on dark surfaces', () => {
    const darkA = ensureAccessibleOnDark('#1f6feb')
    const darkB = ensureAccessibleOnDark('#0f766e')
    expect(contrastRatio(darkA, '#111113')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
    expect(contrastRatio(darkB, '#111113')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
    expect(contrastRatio(darkA, '#0b0b0d')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
    expect(contrastRatio(darkB, '#0b0b0d')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
    expect(darkA).not.toBe('#1f6feb')
    expect(darkB).not.toBe('#0f766e')
  })

  it('builds dark-mode primary variables and re-applies the active tenant color', () => {
    applyTenantTheme('#1f6feb', 'light')
    const lightPrimary = document.documentElement.style.getPropertyValue('--el-color-primary')
    applyThemeMode('dark')
    expect(document.documentElement.dataset.theme).toBe('dark')
    expect(document.documentElement.style.getPropertyValue('--el-color-primary')).not.toBe(lightPrimary)
    expect(getThemeMode()).toBe('dark')
    expect(getStoredThemeMode()).toBe('dark')
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('dark')
    toggleThemeMode()
    expect(document.documentElement.dataset.theme).toBe('light')
    expect(document.documentElement.style.getPropertyValue('--el-color-primary')).toBe(lightPrimary)
  })

  it('restores the stored theme mode on init and defaults to light', () => {
    expect(initThemeMode()).toBe('light')
    localStorage.setItem(THEME_STORAGE_KEY, 'dark')
    expect(initThemeMode()).toBe('dark')
    expect(document.documentElement.dataset.theme).toBe('dark')
  })

  it('keeps dark primary button text readable against the dark accent surface', () => {
    const vars = buildThemeVariables('#1f6feb', 'dark')
    expect(contrastRatio(vars['--el-color-primary'], '#0b0b0d')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
    expect(contrastRatio(vars['--color-primary-hover'], '#0b0b0d')).toBeGreaterThanOrEqual(MIN_TEXT_CONTRAST)
  })
})

describe('document title', () => {
  it('uses tenant name when present and default title otherwise', () => {
    applyTenantTitle('华东汽车集团')
    expect(document.title).toBe('华东汽车集团 · ERP')
    applyTenantTitle('')
    expect(document.title).toBe(DEFAULT_TITLE)
  })
})
