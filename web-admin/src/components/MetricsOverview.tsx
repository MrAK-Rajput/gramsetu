"use client";

import React, { useCallback, useEffect, useState } from "react";
import { fetchAdminMetrics } from "@/lib/api-client";
import { useAdminAuth } from "@/lib/auth-context";
import type { AdminMetrics } from "@/lib/types";

function BarDistributionCard({
  title,
  counts,
}: {
  title: string;
  counts: Record<string, number>;
}) {
  const entries = Object.entries(counts);
  const maxVal = Math.max(1, ...entries.map(([, v]) => v));

  return (
    <div className="card">
      <h3>{title}</h3>
      {entries.length === 0 ? (
        <p className="muted">No records recorded yet.</p>
      ) : (
        entries.map(([label, val]) => (
          <div className="bar-row" key={label}>
            <span>{label}</span>
            <div className="bar-track" aria-label={`${label}: ${val}`}>
              <div
                className="bar-fill"
                style={{ width: `${Math.round((val / maxVal) * 100)}%` }}
              />
            </div>
            <strong>{val}</strong>
          </div>
        ))
      )}
    </div>
  );
}

export function MetricsOverview() {
  const { session } = useAdminAuth();
  const [metrics, setMetrics] = useState<AdminMetrics | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadMetrics = useCallback(async () => {
    if (!session) {
      return;
    }
    setError(null);
    try {
      const data = await fetchAdminMetrics(session.accessToken);
      setMetrics(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load metrics");
    }
  }, [session]);

  useEffect(() => {
    void loadMetrics();
  }, [loadMetrics]);

  if (!session) {
    return null;
  }

  return (
    <section className="stack">
      <div className="topbar">
        <div>
          <h2>Gram Panchayat Overview &amp; Metrics</h2>
          <p className="muted">Tenant-scoped analytics for {session.tenantName}</p>
        </div>
        <button type="button" onClick={() => void loadMetrics()} className="btn-secondary">
          Refresh Metrics
        </button>
      </div>

      {error && (
        <div role="alert" className="alert-error">
          {error}
        </div>
      )}

      {metrics && (
        <>
          <div className="grid-cards">
            <div className="card">
              <div className="muted">Total Grievances</div>
              <div className="kpi-value" data-testid="kpi-total-grievances">
                {metrics.total_grievances}
              </div>
            </div>
            <div className="card">
              <div className="muted">Open Queue</div>
              <div className="kpi-value" data-testid="kpi-open-grievances">
                {metrics.open_grievances}
              </div>
            </div>
            <div className="card">
              <div className="muted">Resolved / Verified</div>
              <div className="kpi-value">
                {metrics.resolved_grievances + metrics.verified_closed_grievances}
              </div>
            </div>
            <div className="card">
              <div className="muted">Mean Resolution Time</div>
              <div className="kpi-value" data-testid="kpi-avg-hours">
                {metrics.avg_resolution_hours !== null ? `${metrics.avg_resolution_hours} h` : "—"}
              </div>
            </div>
            <div className="card">
              <div className="muted">Active Notices</div>
              <div className="kpi-value">{metrics.active_notices}</div>
            </div>
            <div className="card">
              <div className="muted">Pending Corpus Docs</div>
              <div className="kpi-value">{metrics.pending_corpus_documents}</div>
            </div>
          </div>

          <div className="grid-cards">
            <BarDistributionCard title="Grievances by Status" counts={metrics.by_status} />
            <BarDistributionCard title="Grievances by Category" counts={metrics.by_category} />
          </div>
        </>
      )}
    </section>
  );
}
