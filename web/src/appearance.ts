export type Appearance = 'system' | 'light' | 'dark'

const themeKey = 'acx:appearance'

export function readAppearance(): Appearance {
  try {
    const value = localStorage.getItem(themeKey)
    return value === 'light' || value === 'dark' ? value : 'system'
  } catch {
    return 'system'
  }
}

export function writeAppearance(value: Appearance) {
  document.documentElement.dataset.appearance = value
  try {
    localStorage.setItem(themeKey, value)
  } catch {
    // Browser storage may be blocked; the current document still honors the choice.
  }
}
