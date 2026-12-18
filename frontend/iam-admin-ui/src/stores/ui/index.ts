import { create } from 'zustand'
import type { AppLocale, WorkspaceScope } from '@/i18n'

const LOCALE_STORAGE_KEY = 'iam.locale'
const WORKSPACE_STORAGE_KEY = 'iam.workspace'

function readInitialLocale(): AppLocale {
  try {
    const saved = typeof window !== 'undefined' ? window.localStorage.getItem(LOCALE_STORAGE_KEY) : null
    if (saved === 'en-US' || saved === 'zh-CN') return saved
  } catch {
    // ignore storage errors
  }
  return 'zh-CN'
}

function readInitialWorkspace(): WorkspaceScope {
  try {
    const saved = typeof window !== 'undefined' ? window.localStorage.getItem(WORKSPACE_STORAGE_KEY) : null
    if (saved === 'ALL' || saved === 'PLATFORM' || saved === 'TENANT') return saved
  } catch {
    // ignore storage errors
  }
  return 'ALL'
}

interface UiState {
  siderCollapsed: boolean
  locale: AppLocale
  workspace: WorkspaceScope
  toggleSider: () => void
  setLocale: (locale: AppLocale) => void
  setWorkspace: (workspace: WorkspaceScope) => void
}

export const useUiStore = create<UiState>()((set) => ({
  siderCollapsed: false,
  locale: readInitialLocale(),
  workspace: readInitialWorkspace(),
  toggleSider: () => set((state) => ({ siderCollapsed: !state.siderCollapsed })),
  setLocale: (locale) => {
    try {
      window.localStorage.setItem(LOCALE_STORAGE_KEY, locale)
    } catch {
      // ignore storage errors
    }
    set({ locale })
  },
  setWorkspace: (workspace) => {
    try {
      window.localStorage.setItem(WORKSPACE_STORAGE_KEY, workspace)
    } catch {
      // ignore storage errors
    }
    set({ workspace })
  },
}))
