"use client";

import React, { useEffect, useState } from "react";
import { useAdminAuth } from "@/lib/auth-context";

const FALLBACK_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001";

export function LoginPanel() {
  const { tenants, error, signIn } = useAdminAuth();
  const [tenantId, setTenantId] = useState<string>(FALLBACK_TENANT_ID);
  const [username, setUsername] = useState<string>("");
  const [pin, setPin] = useState<string>("");
  const [submitting, setSubmitting] = useState<boolean>(false);

  useEffect(() => {
    if (tenants.length > 0 && !tenants.some((t) => t.id === tenantId)) {
      setTenantId(tenants[0].id);
    }
  }, [tenants, tenantId]);

  async function handleSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setSubmitting(true);
    try {
      await signIn(tenantId, username.trim(), pin.trim());
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="login-page">
      <section className="card login-card" aria-labelledby="login-heading">
        <div className="brand-chip">GramSetu Admin Console · ग्रामसेतु</div>
        <h1 id="login-heading">Panchayat Staff Sign In</h1>
        <p className="muted">
          Scoped to your selected Gram Panchayat (`official`, `verifier`, `admin` roles only).
        </p>

        <form onSubmit={handleSubmit} className="stack">
          <label className="field">
            <span>Gram Panchayat</span>
            <select
              aria-label="Gram Panchayat"
              value={tenantId}
              onChange={(e) => setTenantId(e.target.value)}
            >
              {tenants.length === 0 ? (
                <option value={FALLBACK_TENANT_ID}>Rampur GP (default)</option>
              ) : (
                tenants.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.name} — {t.district}, {t.state}
                  </option>
                ))
              )}
            </select>
          </label>

          <label className="field">
            <span>Username</span>
            <input
              aria-label="Username"
              type="text"
              required
              minLength={3}
              placeholder="e.g. pradhan_rampur"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
            />
          </label>

          <label className="field">
            <span>PIN (4–6 digits)</span>
            <input
              aria-label="PIN"
              type="password"
              required
              pattern="\d{4,6}"
              minLength={4}
              maxLength={6}
              placeholder="••••"
              value={pin}
              onChange={(e) => setPin(e.target.value)}
            />
          </label>

          {error && (
            <div role="alert" className="alert-error">
              {error}
            </div>
          )}

          <button type="submit" disabled={submitting} className="btn-primary">
            {submitting ? "Signing in…" : "Sign In"}
          </button>
        </form>
      </section>
    </main>
  );
}
