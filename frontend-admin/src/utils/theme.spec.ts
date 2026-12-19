import { afterEach, describe, expect, it } from 'vitest'
import {
  DEFAULT_THEME_COLOR,
  DEFAULT_TITLE,
  applyTenantTheme,
  applyTenantTitle,
  buildThemeVariables,
  clearTenantTheme,
  contrastRatio,
  ensureAccessibleOnWhite,
  isValidHexColor,
  MIN_TEXT_CONTRAST,
  mixHex,
  resolveThemeColor,
} from './theme'

afterEach(() => {
  clearTenantTheme()
  applyTenantTitle(null)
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
})

describe('document title', () => {
  it('uses tenant name when present and default title otherwise', () => {
    applyTenantTitle('华东汽车集团')
    expect(document.title).toBe('华东汽车集团 · ERP')
    applyTenantTitle('')
    expect(document.title).toBe(DEFAULT_TITLE)
  })
})
