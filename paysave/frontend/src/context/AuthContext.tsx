import { createContext, useContext, useState, type ReactNode } from "react";
import { api, clearToken, getToken, setToken } from "../lib/api";

interface AuthContextValue {
  isAuthenticated: boolean;
  username: string | null;
  login: (username: string, password: string) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setTokenState] = useState<string | null>(getToken());
  const [username, setUsername] = useState<string | null>(localStorage.getItem("paysave.username"));

  async function login(usernameInput: string, password: string) {
    const res = await api.post("/auth/login", { username: usernameInput, password });
    setToken(res.data.token);
    localStorage.setItem("paysave.username", res.data.username);
    setTokenState(res.data.token);
    setUsername(res.data.username);
  }

  function logout() {
    clearToken();
    localStorage.removeItem("paysave.username");
    setTokenState(null);
    setUsername(null);
  }

  return (
    <AuthContext.Provider value={{ isAuthenticated: !!token, username, login, logout }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used within AuthProvider");
  return ctx;
}
