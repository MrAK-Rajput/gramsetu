"use client";

import React, { useCallback, useEffect, useState } from "react";
import {
  assignGrievance,
  checkSlaBreaches,
  createAdminDepartment,
  fetchAdminMetrics,
  fetchAssignableUsers,
  fetchGrievanceEvents,
  fetchGrievances,
  retriageGrievance,
  updateGrievanceStatus,
} from "@/lib/api-client";
import { useAdminAuth } from "@/lib/auth-context";
import type {
  AssignableUserItem,
  DepartmentSummaryItem,
  GrievanceEventItem,
  GrievanceSummary,
} from "@/lib/types";

const ALLOWED_NEXT_STATUSES: Record<string, readonly string[]> = {
  SUBMITTED: ["ASSIGNED", "IN_PROGRESS"],
  ASSIGNED: ["IN_PROGRESS", "RESOLVED"],
  IN_PROGRESS: ["RESOLVED"],
  RESOLVED: ["VERIFIED_CLOSED", "REOPENED"],
  REOPENED: ["ASSIGNED", "IN_PROGRESS", "RESOLVED"],
};

const CATEGORIES = ["water", "sanitation", "roads", "electricity", "health", "general"] as const;

export function GrievanceDashboard() {
  const { session } = useAdminAuth();
  const [items, setItems] = useState<GrievanceSummary[]>([]);
  const [departments, setDepartments] = useState<DepartmentSummaryItem[]>([]);
  const [staff, setStaff] = useState<AssignableUserItem[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [categoryFilter, setCategoryFilter] = useState<string>("");
  const [sortOrder, setSortOrder] = useState<string>("priority_sla");
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [events, setEvents] = useState<GrievanceEventItem[]>([]);
  const [assignCategory, setAssignCategory] = useState<string>("");
  const [assignDeptId, setAssignDeptId] = useState<string>("");
  const [assignUserId, setAssignUserId] = useState<string>("");
  const [assignPriority, setAssignPriority] = useState<string>("high");
  const [statusNote, setStatusNote] = useState<string>("");
  const [newDeptName, setNewDeptName] = useState<string>("");
  const [newDeptContact, setNewDeptContact] = useState<string>("");
  const [showAddDept, setShowAddDept] = useState<boolean>(false);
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
          sort: sortOrder,
        }),
        fetchAdminMetrics(session.accessToken),
      ]);
      setItems(gRes.items);
      setDepartments(mRes.departments);
      if (mRes.departments.length > 0 && !assignDeptId) {
        setAssignDeptId(mRes.departments[0].id);
      }
      // Best-effort staff load (optional in unit tests that omit assignable endpoint mock)
      try {
        const staffRes = await fetchAssignableUsers(session.accessToken);
        setStaff(staffRes.items);
      } catch {
        setStaff([]);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load grievances");
    }
  }, [session, statusFilter, categoryFilter, sortOrder, assignDeptId]);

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
    setAssignCategory(g.category);
    if (g.department_id) {
      setAssignDeptId(g.department_id);
    }
    setAssignUserId(g.assignee_id ?? "");
    setAssignPriority(g.priority || "normal");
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
        category: assignCategory || null,
        department_id: assignDeptId || null,
        assignee_id: assignUserId || null,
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

  async function handleRetriage() {
    if (!session || !selectedId) {
      return;
    }
    setError(null);
    try {
      const updated = await retriageGrievance(session.accessToken, selectedId);
      setAssignCategory(updated.category);
      if (updated.department_id) {
        setAssignDeptId(updated.department_id);
      }
      setAssignUserId(updated.assignee_id ?? "");
      setAssignPriority(updated.priority);
      setBanner(
        `AI re-triaged ${updated.tracking_id}: ${updated.category}, priority=${updated.priority}`,
      );
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : "AI re-triage failed");
    }
  }

  async function handleSlaCheck() {
    if (!session) {
      return;
    }
    setError(null);
    try {
      const res = await checkSlaBreaches(session.accessToken);
      setBanner(`SLA scan complete: ${res.breached_count} overdue tickets escalated.`);
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : "SLA breach check failed");
    }
  }

  async function handleCreateDepartment(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session || !newDeptName.trim()) {
      return;
    }
    setError(null);
    try {
      const created = await createAdminDepartment(session.accessToken, {
        name: newDeptName.trim(),
        contact: newDeptContact.trim() || "Panchayat Office",
      });
      setNewDeptName("");
      setNewDeptContact("");
      setShowAddDept(false);
      setBanner(`Added department "${created.name}".`);
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to add department");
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
                {CATEGORIES.map((cat) => (
                  <option key={cat} value={cat}>
                    {cat}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>Sort Queue</span>
              <select
                aria-label="Sort Queue"
                value={sortOrder}
                onChange={(e) => setSortOrder(e.target.value)}
              >
                <option value="priority_sla">Priority &amp; SLA Due</option>
                <option value="newest">Newest First</option>
              </select>
            </label>
          </div>
          <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
            <button
              type="button"
              onClick={() => setShowAddDept((v) => !v)}
              className="btn-secondary"
            >
              {showAddDept ? "Close Dept Form" : "+ Add Department"}
            </button>
            <button type="button" onClick={() => void handleSlaCheck()} className="btn-secondary">
              Check SLA Breaches
            </button>
            <button type="button" onClick={() => void loadData()} className="btn-secondary">
              Refresh List
            </button>
          </div>
        </div>

        {showAddDept && (
          <form onSubmit={handleCreateDepartment} className="card" style={{ marginTop: 12 }}>
            <div className="topbar-meta">
              <label className="field">
                <span>Department Name</span>
                <input
                  type="text"
                  value={newDeptName}
                  onChange={(e) => setNewDeptName(e.target.value)}
                  placeholder="e.g. Solar & Streetlight Cell"
                  required
                />
              </label>
              <label className="field">
                <span>Contact Desk</span>
                <input
                  type="text"
                  value={newDeptContact}
                  onChange={(e) => setNewDeptContact(e.target.value)}
                  placeholder="Phone or email"
                  required
                />
              </label>
              <button type="submit" className="btn-primary">
                Create Department
              </button>
            </div>
          </form>
        )}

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
              <th>Priority / SLA</th>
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
                    {g.cluster_id && (
                      <div className="muted" style={{ fontSize: "0.75rem" }}>
                        Clustered
                      </div>
                    )}
                  </td>
                  <td>{g.category}</td>
                  <td>{g.status}</td>
                  <td>
                    <strong>{g.priority}</strong>
                    {typeof g.urgency_score === "number" && (
                      <span className="muted"> ({g.urgency_score})</span>
                    )}
                    {g.sla_due_at && (
                      <div className="muted" style={{ fontSize: "0.75rem" }}>
                        Due {new Date(g.sla_due_at).toLocaleString()}
                      </div>
                    )}
                  </td>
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
          <div
            style={{
              display: "flex",
              justifyContent: "space-between",
              alignItems: "center",
              gap: 8,
              flexWrap: "wrap",
            }}
          >
            <h3 style={{ margin: 0 }}>
              Manage {selectedItem.tracking_id} ({selectedItem.status})
            </h3>
            <button type="button" onClick={() => void handleRetriage()} className="btn-secondary">
              Re-run AI Triage
            </button>
          </div>
          <p>{selectedItem.description}</p>

          {selectedItem.ai_triage && (
            <div className="card" style={{ marginBottom: 12 }}>
              <strong>
                AI Triage ({selectedItem.ai_triage.triage_provider ?? "ai"} ·{" "}
                {Math.round((selectedItem.ai_triage.confidence ?? 0) * 100)}% conf)
              </strong>
              {selectedItem.ai_triage.rationale && (
                <p style={{ margin: "4px 0" }}>{selectedItem.ai_triage.rationale}</p>
              )}
              {selectedItem.ai_triage.safety_flags &&
                selectedItem.ai_triage.safety_flags.length > 0 && (
                  <p style={{ margin: "4px 0", color: "#b91c1c" }}>
                    Safety Flags: {selectedItem.ai_triage.safety_flags.join(", ")}
                  </p>
                )}
            </div>
          )}

          <div className="topbar-meta">
            <label className="field">
              <span>Category Override</span>
              <select
                aria-label="Assign Category"
                value={assignCategory}
                onChange={(e) => setAssignCategory(e.target.value)}
              >
                {CATEGORIES.map((cat) => (
                  <option key={cat} value={cat}>
                    {cat}
                  </option>
                ))}
              </select>
            </label>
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
            {staff.length > 0 && (
              <label className="field">
                <span>Forward to Responder</span>
                <select
                  aria-label="Assign Responder"
                  value={assignUserId}
                  onChange={(e) => setAssignUserId(e.target.value)}
                >
                  <option value="">Unassigned</option>
                  {staff.map((u) => (
                    <option key={u.id} value={u.id}>
                      {u.username} ({u.role}, open: {u.active_grievances})
                    </option>
                  ))}
                </select>
              </label>
            )}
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
