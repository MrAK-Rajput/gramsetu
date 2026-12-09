"use client";

import React, { useCallback, useEffect, useState } from "react";
import {
  assignGrievance,
  fetchAdminMetrics,
  fetchGrievanceEvents,
  fetchGrievances,
  updateGrievanceStatus,
} from "@/lib/api-client";
import { useAdminAuth } from "@/lib/auth-context";
import type {
  DepartmentSummaryItem,
  GrievanceEventItem,
  GrievanceSummary,
} from "@/lib/types";

const ALLOWED_NEXT_STATUSES: Record<string, readonly string[]> = {
  SUBMITTED: ["ASSIGNED", "IN_PROGRESS"],
  ASSIGNED: ["IN_PROGRESS", "RESOLVED"],
  IN_PROGRESS: ["RESOLVED"],
  REOPENED: ["ASSIGNED", "IN_PROGRESS", "RESOLVED"],
};

export function GrievanceDashboard() {
  const { session } = useAdminAuth();
  const [items, setItems] = useState<GrievanceSummary[]>([]);
  const [departments, setDepartments] = useState<DepartmentSummaryItem[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [categoryFilter, setCategoryFilter] = useState<string>("");
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [events, setEvents] = useState<GrievanceEventItem[]>([]);
  const [assignDeptId, setAssignDeptId] = useState<string>("");
  const [assignPriority, setAssignPriority] = useState<string>("high");
  const [statusNote, setStatusNote] = useState<string>("");
  const [banner, setBanner] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadData = useCallback(async () => {
    if (!session) {
      return;
    }
    setError(null);
    try {
      const [gRes, mRes] = await Promise.all([
        fetchGrievances(session.accessToken, {
          status: statusFilter || undefined,
          category: categoryFilter || undefined,
        }),
        fetchAdminMetrics(session.accessToken),
      ]);
      setItems(gRes.items);
      setDepartments(mRes.departments);
      if (mRes.departments.length > 0 && !assignDeptId) {
        setAssignDeptId(mRes.departments[0].id);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load grievances");
    }
  }, [session, statusFilter, categoryFilter, assignDeptId]);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  async function handleSelect(g: GrievanceSummary) {
    if (!session) {
      return;
    }
    setSelectedId(g.id);
    setBanner(null);
    setError(null);
    if (g.department_id) {
      setAssignDeptId(g.department_id);
    }
    try {
      const res = await fetchGrievanceEvents(session.accessToken, g.id);
      setEvents(res.events);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to fetch events");
    }
  }

  async function handleAssign() {
    if (!session || !selectedId) {
      return;
    }
    setError(null);
    try {
      const updated = await assignGrievance(session.accessToken, selectedId, {
        department_id: assignDeptId || null,
        priority: assignPriority,
        note: statusNote.trim() || "Assigned via Web Admin Console",
      });
      setBanner(`Assigned ${updated.tracking_id} (${updated.priority})`);
      setStatusNote("");
      await loadData();
      const res = await fetchGrievanceEvents(session.accessToken, selectedId);
      setEvents(res.events);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to assign grievance");
    }
  }

  async function handleTransition(toStatus: string) {
    if (!session || !selectedId) {
      return;
    }
    setError(null);
    try {
      const updated = await updateGrievanceStatus(session.accessToken, selectedId, {
        to_status: toStatus,
        note: statusNote.trim() || `Updated to ${toStatus}`,
      });
      setBanner(`${updated.tracking_id} moved to ${updated.status}`);
      setStatusNote("");
      await loadData();
      const res = await fetchGrievanceEvents(session.accessToken, selectedId);
      setEvents(res.events);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Status transition failed");
    }
  }

  if (!session) {
    return null;
  }

  const selectedItem = items.find((item) => item.id === selectedId) ?? null;
  const nextStatuses = selectedItem ? (ALLOWED_NEXT_STATUSES[selectedItem.status] ?? []) : [];

  return (
    <section className="stack">
      <div className="card">
        <h2>Grievance Queue &amp; Assignment</h2>
        <div className="topbar">
          <div className="topbar-meta">
            <label className="field">
              <span>Filter Status</span>
              <select
                aria-label="Filter Status"
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value)}
              >
                <option value="">All Statuses</option>
                <option value="SUBMITTED">SUBMITTED</option>
                <option value="ASSIGNED">ASSIGNED</option>
                <option value="IN_PROGRESS">IN_PROGRESS</option>
                <option value="RESOLVED">RESOLVED</option>
                <option value="VERIFIED_CLOSED">VERIFIED_CLOSED</option>
                <option value="REOPENED">REOPENED</option>
              </select>
            </label>
            <label className="field">
              <span>Filter Category</span>
              <select
                aria-label="Filter Category"
                value={categoryFilter}
                onChange={(e) => setCategoryFilter(e.target.value)}
              >
                <option value="">All Categories</option>
                <option value="water">water</option>
                <option value="sanitation">sanitation</option>
                <option value="roads">roads</option>
                <option value="electricity">electricity</option>
                <option value="health">health</option>
                <option value="general">general</option>
              </select>
            </label>
          </div>
          <button type="button" onClick={() => void loadData()} className="btn-secondary">
            Refresh List
          </button>
        </div>

        {error && (
          <div role="alert" className="alert-error">
            {error}
          </div>
        )}
        {banner && <p className="brand-chip">{banner}</p>}

        <table className="data-table">
          <thead>
            <tr>
              <th>Tracking ID</th>
              <th>Category</th>
              <th>Status</th>
              <th>Priority</th>
              <th>Description</th>
              <th>Action</th>
            </tr>
          </thead>
          <tbody>
            {items.length === 0 ? (
              <tr>
                <td colSpan={6} className="muted">
                  No grievances match current filters.
                </td>
              </tr>
            ) : (
              items.map((g) => (
                <tr key={g.id}>
                  <td>
                    <code>{g.tracking_id}</code>
                  </td>
                  <td>{g.category}</td>
                  <td>{g.status}</td>
                  <td>{g.priority}</td>
                  <td>{g.description}</td>
                  <td>
                    <button
                      type="button"
                      onClick={() => void handleSelect(g)}
                      className="btn-secondary"
                    >
                      Manage
                    </button>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>

      {selectedItem && (
        <div className="card" data-testid="grievance-detail-panel">
          <h3>
            Manage {selectedItem.tracking_id} ({selectedItem.status})
          </h3>
          <p>{selectedItem.description}</p>

          <div className="topbar-meta">
            <label className="field">
              <span>Department</span>
              <select
                aria-label="Assign Department"
                value={assignDeptId}
                onChange={(e) => setAssignDeptId(e.target.value)}
              >
                <option value="">Unassigned</option>
                {departments.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>Priority</span>
              <select
                aria-label="Assign Priority"
                value={assignPriority}
                onChange={(e) => setAssignPriority(e.target.value)}
              >
                <option value="low">low</option>
                <option value="normal">normal</option>
                <option value="high">high</option>
                <option value="urgent">urgent</option>
              </select>
            </label>
          </div>

          <label className="field">
            <span>Action Note</span>
            <input
              aria-label="Action Note"
              type="text"
              value={statusNote}
              onChange={(e) => setStatusNote(e.target.value)}
              placeholder="Optional official note"
            />
          </label>

          <div className="topbar-meta" style={{ marginTop: 12 }}>
            <button type="button" onClick={() => void handleAssign()} className="btn-primary">
              Save Assignment
            </button>
            {nextStatuses.map((next) => (
              <button
                key={next}
                type="button"
                onClick={() => void handleTransition(next)}
                className="btn-secondary"
              >
                Mark {next}
              </button>
            ))}
          </div>

          <h4 style={{ marginTop: 16 }}>Audit Timeline</h4>
          <ul>
            {events.map((evt) => (
              <li key={evt.id}>
                <strong>{evt.to_status}</strong> ({evt.created_at})
                {evt.note ? ` — ${evt.note}` : ""}
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  );
}
