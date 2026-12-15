"use client";

import React, { createContext, useCallback, useContext, useEffect, useState } from "react";
import { fetchMe, fetchTenants, loginWithPin } from "./api-client";
import { isConsoleStaffRole, type MeProfile, type StaffRole, type TenantSummary } from "./types";

const STORAGE_KEY = "gramsetu_admin_session_v1";

export interface AdminSession {
  accessToken: string;
  refreshToken: string | null;
  tenantId: string;
  tenantName: string;
  role: StaffRole;
  profile: MeProfile;
}

interface AuthContextValue {
  session: AdminSession | null;
  tenants: TenantSummary[];
  loading: boolean;
  error: string | null;
  signIn: (tenantId: string, username: string, pin: string) => Promise<void>;
  signOut: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [session, setSession] = useState<AdminSession | null>(null);
  const [tenants, setTenants] = useState<TenantSummary[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    async function bootstrap() {
      try {
        const list = await fetchTenants();
        if (active) {
          setTenants(list);
        }
      } catch {
        // Backend may still be starting; login form allows retry.
      }

      const raw = typeof window !== "undefined" ? window.sessionStorage.getItem(STORAGE_KEY) : null;
      if (raw && active) {
        try {
          const parsed = JSON.parse(raw) as AdminSession;
          const me = await fetchMe(parsed.accessToken);
          if (isConsoleStaffRole(me.role) && me.tenant_id === parsed.tenantId && active) {
            setSession({ ...parsed, profile: me, role: me.role });
          } else {
            window.sessionStorage.removeItem(STORAGE_KEY);
          }
        } catch {
          window.sessionStorage.removeItem(STORAGE_KEY);
        }
      }
      if (active) {
        setLoading(false);
      }
    }
    void bootstrap();
    return () => {
      active = false;
    };
  }, []);

  const signIn = useCallback(
    async (tenantId: string, username: string, pin: string) => {
      setError(null);
      try {
        const tokens = await loginWithPin({ tenant_id: tenantId, username, pin });
        if (!isConsoleStaffRole(tokens.role)) {
          setError(
            `Role "${tokens.role}" does not have Panchayat Console access (requires official, verifier, or admin).`,
          );
          return;
        }
        const me = await fetchMe(tokens.access_token);
        if (me.tenant_id !== tenantId || !isConsoleStaffRole(me.role)) {
          setError("Tenant or role verification failed.");
          return;
        }
        const tenantName = tenants.find((t) => t.id === tenantId)?.name ?? tenantId;
        const nextSession: AdminSession = {
          accessToken: tokens.access_token,
          refreshToken: tokens.refresh_token,
          tenantId,
          tenantName,
          role: me.role,
          profile: me,
        };
        setSession(nextSession);
        if (typeof window !== "undefined") {
          window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify(nextSession));
        }
      } catch (err) {
        setError(err instanceof Error ? err.message : "Authentication failed");
      }
    },
    [tenants],
  );

  const signOut = useCallback(() => {
    setSession(null);
    setError(null);
    if (typeof window !== "undefined") {
      window.sessionStorage.removeItem(STORAGE_KEY);
    }
  }, []);

  return (
    <AuthContext.Provider value={{ session, tenants, loading, error, signIn, signOut }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAdminAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAdminAuth must be used inside AuthProvider");
  }
  return ctx;
}
