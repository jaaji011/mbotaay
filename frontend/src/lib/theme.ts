export type Theme = 'light' | 'dark'

const KEY = 'mbotaay-theme'

export function readTheme(): Theme {
  const saved = localStorage.getItem(KEY)
  if (saved === 'light' || saved === 'dark') return saved
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

export function applyTheme(theme: Theme, persist = false) {
  document.documentElement.setAttribute('data-bs-theme', theme)
  if (persist) localStorage.setItem(KEY, theme)
}
