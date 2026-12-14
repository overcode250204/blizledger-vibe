import { create } from 'zustand'

export type Toast = {
  id: string
  title: string
  description?: string
  variant: 'success' | 'error' | 'info'
}

type UIState = {
  toasts: Toast[]
  sidebarCollapsed: boolean
  pushToast: (toast: Omit<Toast, 'id'>) => void
  dismissToast: (id: string) => void
  toggleSidebar: () => void
}

export const useUIStore = create<UIState>((set) => ({
  toasts: [],
  sidebarCollapsed: false,
  pushToast: (toast) => {
    const id = Math.random().toString(36).slice(2)
    set((s) => ({ toasts: [...s.toasts, { ...toast, id }] }))
    setTimeout(() => {
      set((s) => ({ toasts: s.toasts.filter((t) => t.id !== id) }))
    }, 3800)
  },
  dismissToast: (id) => set((s) => ({ toasts: s.toasts.filter((t) => t.id !== id) })),
  toggleSidebar: () => set((s) => ({ sidebarCollapsed: !s.sidebarCollapsed })),
}))
