"use client";

import React, { useState } from "react";
import { ConsoleShell, type ConsoleTab } from "@/components/ConsoleShell";
import { CorpusVerificationConsole } from "@/components/CorpusVerificationConsole";
import { GrievanceDashboard } from "@/components/GrievanceDashboard";
import { LoginPanel } from "@/components/LoginPanel";
import { MetricsOverview } from "@/components/MetricsOverview";
import { NoticeManager } from "@/components/NoticeManager";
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
      {activeTab === "overview" && <MetricsOverview />}
      {activeTab === "grievances" && <GrievanceDashboard />}
      {activeTab === "notices" && <NoticeManager />}
      {activeTab === "corpus" && <CorpusVerificationConsole />}
    </ConsoleShell>
  );
}
