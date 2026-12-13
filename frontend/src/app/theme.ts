export type Theme = 'light' | 'dark'

const KEY = 'mutirao-theme'

export function currentTheme(): Theme {
  try {
    const saved = localStorage.getItem(KEY)
    if (saved === 'light' || saved === 'dark') return saved
  } catch {
    /* armazenamento bloqueado: segue o sistema */
  }
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

/** Sem escolha salva, o app segue o sistema também quando ele muda (ex.: modo escuro automático à noite). */
export function followSystemTheme() {
  window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => applyTheme(currentTheme()))
}

export function applyTheme(theme: Theme, persist = false) {
  document.documentElement.classList.toggle('dark', theme === 'dark')
  if (persist) {
    try {
      localStorage.setItem(KEY, theme)
    } catch {
      /* sem persistência, só nesta aba */
    }
  }
}
