"use client";

import React, { useCallback, useEffect, useState } from "react";
import {
  createAdminDocument,
  fetchAdminDocuments,
  verifyAdminDocument,
} from "@/lib/api-client";
import { useAdminAuth } from "@/lib/auth-context";
import type { SchemeDocumentItem } from "@/lib/types";

const SECTORS = [
  "water_sanitation",
  "agriculture",
  "social_welfare",
  "health",
  "panchayat_raj",
] as const;

export function CorpusVerificationConsole() {
  const { session } = useAdminAuth();
  const [docs, setDocs] = useState<SchemeDocumentItem[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>("");
  const [title, setTitle] = useState<string>("");
  const [sourceUrl, setSourceUrl] = useState<string>("");
  const [publisher, setPublisher] = useState<string>("");
  const [language, setLanguage] = useState<string>("en");
  const [sector, setSector] = useState<string>("water_sanitation");
  const [decisionNote, setDecisionNote] = useState<string>("");
  const [submitting, setSubmitting] = useState<boolean>(false);
  const [banner, setBanner] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const role = session?.role ?? "";
  const canVerify = role === "verifier" || role === "admin";

  const loadDocuments = useCallback(async () => {
    if (!session) {
      return;
    }
    setError(null);
    try {
      const res = await fetchAdminDocuments(
        session.accessToken,
        statusFilter || undefined,
      );
      setDocs(res.items);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load corpus documents");
    }
  }, [session, statusFilter]);

  useEffect(() => {
    void loadDocuments();
  }, [loadDocuments]);

  async function handleSubmitDocument(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session) {
      return;
    }
    setSubmitting(true);
    setError(null);
    setBanner(null);
    try {
      const created = await createAdminDocument(session.accessToken, {
        title: title.trim(),
        source_url: sourceUrl.trim(),
        publisher: publisher.trim(),
        language,
        sector,
      });
      setTitle("");
      setSourceUrl("");
      setPublisher("");
      setBanner(
        `Submitted "${created.title}" into pending review. A Verifier must approve it before RAG answers cite it.`,
      );
      await loadDocuments();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to submit source document");
    } finally {
      setSubmitting(false);
    }
  }

  async function handleDecision(
    doc: SchemeDocumentItem,
    decision: "verified" | "retired",
  ) {
    if (!session || !canVerify) {
      return;
    }
    setError(null);
    setBanner(null);
    try {
      const updated = await verifyAdminDocument(session.accessToken, doc.id, {
        decision,
        note: decisionNote.trim() || null,
      });
      setDecisionNote("");
      setBanner(`Document "${updated.title}" marked ${updated.status}.`);
      await loadDocuments();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to verify document");
    }
  }

  return (
    <div className="stack">
      {error && (
        <div role="alert" className="alert-error">
          {error}
        </div>
      )}
      {banner && (
        <div role="status" className="card">
          <strong>{banner}</strong>
        </div>
      )}

      {!canVerify && (
        <div role="note" className="card">
          <strong>Read-only moderation status:</strong> You are signed in as{" "}
          <code>{role}</code>. You may submit candidate scheme documents, while only a{" "}
          <strong>Verifier</strong> or <strong>Admin</strong> may approve or retire corpus sources.
        </div>
      )}

      <div className="card">
        <h2 style={{ marginTop: 0 }}>Submit Candidate Scheme Document</h2>
        <form onSubmit={handleSubmitDocument} className="stack">
          <div className="grid-cards">
            <label className="field">
              Document title
              <input
                aria-label="Document title"
                type="text"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                required
                minLength={3}
                placeholder="e.g., Swachh Bharat Mission Grameen Phase II"
              />
            </label>

            <label className="field">
              Official source URL
              <input
                aria-label="Source URL"
                type="url"
                value={sourceUrl}
                onChange={(e) => setSourceUrl(e.target.value)}
                required
                placeholder="https://swachhbharatmission.gov.in/..."
              />
            </label>

            <label className="field">
              Publisher / Ministry
              <input
                aria-label="Publisher"
                type="text"
                value={publisher}
                onChange={(e) => setPublisher(e.target.value)}
                required
                placeholder="Ministry of Jal Shakti (DDWS)"
              />
            </label>
          </div>

          <div className="grid-cards">
            <label className="field">
              Sector
              <select
                aria-label="Corpus sector"
                value={sector}
                onChange={(e) => setSector(e.target.value)}
              >
                {SECTORS.map((item) => (
                  <option key={item} value={item}>
                    {item}
                  </option>
                ))}
              </select>
            </label>

            <label className="field">
              Language
              <select
                aria-label="Corpus language"
                value={language}
                onChange={(e) => setLanguage(e.target.value)}
              >
                <option value="en">English (en)</option>
                <option value="hi">Hindi (hi)</option>
              </select>
            </label>
          </div>

          <div>
            <button type="submit" className="btn-primary" disabled={submitting}>
              {submitting ? "Submitting..." : "Submit for Verification"}
            </button>
          </div>
        </form>
      </div>

      <div className="card">
        <div
          style={{
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            gap: 12,
            flexWrap: "wrap",
            marginBottom: 12,
          }}
        >
          <h3 style={{ margin: 0 }}>RAG Corpus Sources ({docs.length})</h3>
          <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
            <label style={{ fontSize: "0.9rem", fontWeight: 600 }}>
              Filter status:{" "}
              <select
                aria-label="Filter corpus status"
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value)}
              >
                <option value="">All</option>
                <option value="pending">pending</option>
                <option value="verified">verified</option>
                <option value="retired">retired</option>
              </select>
            </label>
            {canVerify && (
              <input
                aria-label="Verification note"
                type="text"
                placeholder="Optional audit note..."
                value={decisionNote}
                onChange={(e) => setDecisionNote(e.target.value)}
              />
            )}
          </div>
        </div>

        {docs.length === 0 ? (
          <p className="muted">No corpus documents match the selected status filter.</p>
        ) : (
          <table className="data-table">
            <thead>
              <tr>
                <th>Title &amp; Source</th>
                <th>Sector / Lang</th>
                <th>Status</th>
                <th>Verified At</th>
                <th>Verification Actions</th>
              </tr>
            </thead>
            <tbody>
              {docs.map((doc) => (
                <tr key={doc.id}>
                  <td>
                    <strong>{doc.title}</strong>
                    <div className="muted">{doc.publisher}</div>
                    <a href={doc.source_url} target="_blank" rel="noreferrer">
                      {doc.source_url}
                    </a>
                  </td>
                  <td>
                    {doc.sector} ({doc.language})
                  </td>
                  <td>
                    <span className="role-pill">{doc.status}</span>
                  </td>
                  <td>
                    {doc.verified_at ? new Date(doc.verified_at).toLocaleString() : "Unverified"}
                  </td>
                  <td>
                    {canVerify ? (
                      <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                        {doc.status !== "verified" && (
                          <button
                            type="button"
                            className="btn-primary"
                            onClick={() => void handleDecision(doc, "verified")}
                          >
                            Approve
                          </button>
                        )}
                        {doc.status !== "retired" && (
                          <button
                            type="button"
                            className="btn-secondary"
                            onClick={() => void handleDecision(doc, "retired")}
                          >
                            Retire
                          </button>
                        )}
                      </div>
                    ) : (
                      <span className="muted">Verifier role required</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}
