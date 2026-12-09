"use client";

import React from "react";
import { useAdminAuth } from "@/lib/auth-context";

export type ConsoleTab = "overview" | "grievances" | "notices" | "corpus";

interface ConsoleShellProps {
  activeTab: ConsoleTab;
  onSelectTab: (tab: ConsoleTab) => void;
  children: React.ReactNode;
}

export function ConsoleShell({ activeTab, onSelectTab, children }: ConsoleShellProps) {
  const { session, signOut } = useAdminAuth();
  if (!session) {
    return null;
  }

  const canManageOps = session.role === "official" || session.role === "admin";
  const canAccessCorpus =
    session.role === "official" || session.role === "verifier" || session.role === "admin";

  return (
    <div className="shell">
      <header className="topbar">
        <div>
          <span className="brand-chip">{session.tenantName}</span>
          <h1>GramSetu Panchayat Console</h1>
        </div>
        <div className="topbar-meta">
          <span className="role-pill" data-testid="staff-role-pill">
            {session.profile.display_name} ({session.role})
          </span>
          <button type="button" onClick={signOut} className="btn-secondary">
            Sign Out
          </button>
        </div>
      </header>

      <nav className="tab-nav" aria-label="Console Sections">
        <button
          type="button"
          className={activeTab === "overview" ? "tab-active" : "tab-idle"}
          onClick={() => onSelectTab("overview")}
        >
          Overview
        </button>
        {canManageOps && (
          <button
            type="button"
            className={activeTab === "grievances" ? "tab-active" : "tab-idle"}
            onClick={() => onSelectTab("grievances")}
          >
            Grievances &amp; Metrics
          </button>
        )}
        {canManageOps && (
          <button
            type="button"
            className={activeTab === "notices" ? "tab-active" : "tab-idle"}
            onClick={() => onSelectTab("notices")}
          >
            Notices
          </button>
        )}
        {canAccessCorpus && (
          <button
            type="button"
            className={activeTab === "corpus" ? "tab-active" : "tab-idle"}
            onClick={() => onSelectTab("corpus")}
          >
            Corpus Verification
          </button>
        )}
      </nav>

      <main className="main-content">{children}</main>
    </div>
  );
}
