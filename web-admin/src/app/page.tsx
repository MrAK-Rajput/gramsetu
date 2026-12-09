"use client";

import React, { useState } from "react";
import { ConsoleShell, type ConsoleTab } from "@/components/ConsoleShell";
import { LoginPanel } from "@/components/LoginPanel";
import { useAdminAuth } from "@/lib/auth-context";

export default function AdminHomePage() {
  const { session, loading } = useAdminAuth();
  const [activeTab, setActiveTab] = useState<ConsoleTab>("overview");

  if (loading) {
    return (
      <main className="login-page">
        <p className="muted">Loading GramSetu Console…</p>
      </main>
    );
  }

  if (!session) {
    return <LoginPanel />;
  }

  return (
    <ConsoleShell activeTab={activeTab} onSelectTab={setActiveTab}>
      <section className="card">
        <h2>Welcome, {session.profile.display_name}</h2>
        <p className="muted">
          Tenant ID: <code>{session.tenantId}</code> · Role: <strong>{session.role}</strong>
        </p>
        <p>Use the navigation tabs above to manage grievances, notices, and verified RAG sources.</p>
      </section>
    </ConsoleShell>
  );
}
