import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react'
import { api } from './api'
import type { User } from './types'

interface AuthCtx {
  user: User | null
  loading: boolean
  signup: (email: string, password: string, displayName?: string) => Promise<void>
  login: (email: string, password: string) => Promise<void>
  logout: () => Promise<void>
  updateProfile: (patch: { displayName?: string; defaultBankAccountId?: string | null }) => Promise<void>
}

const Ctx = createContext<AuthCtx | null>(null)

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(true)
  const started = useRef(false)

  useEffect(() => {
    if (started.current) return
    started.current = true
    api.me()
      .then(setUser)
      .catch(() => setUser(null))
      .finally(() => setLoading(false))
  }, [])

  const signup = useCallback(async (email: string, password: string, displayName?: string) => {
    setUser(await api.signup({ email, password, displayName }))
  }, [])
  const login = useCallback(async (email: string, password: string) => {
    setUser(await api.login({ email, password }))
  }, [])
  const logout = useCallback(async () => {
    await api.logout()
    setUser(null)
  }, [])
  const updateProfile = useCallback(async (patch: { displayName?: string; defaultBankAccountId?: string | null }) => {
    setUser(await api.updateProfile(patch))
  }, [])

  return (
    <Ctx.Provider value={{ user, loading, signup, login, logout, updateProfile }}>
      {children}
    </Ctx.Provider>
  )
}

export function useAuth(): AuthCtx {
  const c = useContext(Ctx)
  if (!c) throw new Error('useAuth outside AuthProvider')
  return c
}
