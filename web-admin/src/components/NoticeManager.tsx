"use client";

import React, { useCallback, useEffect, useState } from "react";
import {
  archiveAdminNotice,
  createAdminNotice,
  expireStaleNotices,
  fetchNotices,
} from "@/lib/api-client";
import { useAdminAuth } from "@/lib/auth-context";
import type { NoticeSummary } from "@/lib/types";

const NOTICE_CATEGORIES = [
  "gram_sabha",
  "water",
  "health",
  "agriculture",
  "emergency",
  "general",
] as const;

export function NoticeManager() {
  const { session } = useAdminAuth();
  const [notices, setNotices] = useState<NoticeSummary[]>([]);
  const [category, setCategory] = useState<string>("gram_sabha");
  const [title, setTitle] = useState<string>("");
  const [body, setBody] = useState<string>("");
  const [expiresAt, setExpiresAt] = useState<string>("");
  const [generateTts, setGenerateTts] = useState<boolean>(true);
  const [ttsLanguage, setTtsLanguage] = useState<string>("hi");
  const [submitting, setSubmitting] = useState<boolean>(false);
  const [banner, setBanner] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadNotices = useCallback(async () => {
    if (!session) {
      return;
    }
    setError(null);
    try {
      const res = await fetchNotices(session.accessToken);
      setNotices(res.items);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load notices");
    }
  }, [session]);

  useEffect(() => {
    void loadNotices();
  }, [loadNotices]);

  async function handleCreateNotice(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!session) {
      return;
    }
    setSubmitting(true);
    setError(null);
    setBanner(null);
    try {
      const created = await createAdminNotice(session.accessToken, {
        category,
        title: title.trim(),
        body: body.trim(),
        expires_at: expiresAt ? new Date(expiresAt).toISOString() : null,
        generate_tts: generateTts,
        tts_language: ttsLanguage,
      });
      setTitle("");
      setBody("");
      setExpiresAt("");
      setBanner(`Published "${created.title}" (TTS: ${created.tts_status}).`);
      await loadNotices();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to publish notice");
    } finally {
      setSubmitting(false);
    }
  }

  async function handleArchive(notice: NoticeSummary) {
    if (!session) {
      return;
    }
    setError(null);
    setBanner(null);
    try {
      await archiveAdminNotice(session.accessToken, notice.id);
      setBanner(`Archived notice "${notice.title}". Delta clients will receive tombstone.`);
      await loadNotices();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to archive notice");
    }
  }

  async function handleExpireSweep() {
    if (!session) {
      return;
    }
    setError(null);
    setBanner(null);
    try {
      const res = await expireStaleNotices(session.accessToken);
      setBanner(`Expiry sweep finished: ${res.expired_count} stale notice(s) expired.`);
      await loadNotices();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to sweep expired notices");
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

      <div className="card">
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 12, flexWrap: "wrap" }}>
          <div>
            <h2 style={{ margin: 0 }}>Publish Panchayat Notice</h2>
            <p className="muted" style={{ margin: "4px 0 0" }}>
              Notices sync automatically to offline resident apps with optional Hindi/English TTS audio.
            </p>
          </div>
          <button type="button" className="btn-secondary" onClick={() => void handleExpireSweep()}>
            Run Expiry Sweep
          </button>
        </div>

        <form onSubmit={handleCreateNotice} className="stack">
          <div className="grid-cards">
            <label className="field">
              Category
              <select
                aria-label="Notice category"
                value={category}
                onChange={(e) => setCategory(e.target.value)}
              >
                {NOTICE_CATEGORIES.map((cat) => (
                  <option key={cat} value={cat}>
                    {cat}
                  </option>
                ))}
              </select>
            </label>

            <label className="field">
              Expires at (optional)
              <input
                aria-label="Notice expiry"
                type="datetime-local"
                value={expiresAt}
                onChange={(e) => setExpiresAt(e.target.value)}
              />
            </label>

            <label className="field">
              TTS language
              <select
                aria-label="TTS language"
                value={ttsLanguage}
                onChange={(e) => setTtsLanguage(e.target.value)}
              >
                <option value="hi">Hindi (hi)</option>
                <option value="en">English (en)</option>
              </select>
            </label>
          </div>

          <label className="field">
            Notice title
            <input
              aria-label="Notice title"
              type="text"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              required
              minLength={3}
              maxLength={240}
              placeholder="e.g., Gram Sabha Meeting on Water Conservation"
            />
          </label>

          <label className="field">
            Notice body
            <textarea
              aria-label="Notice body"
              rows={3}
              value={body}
              onChange={(e) => setBody(e.target.value)}
              required
              minLength={3}
              placeholder="Full announcement text..."
            />
          </label>

          <label style={{ display: "flex", alignItems: "center", gap: 8, fontWeight: 600 }}>
            <input
              type="checkbox"
              checked={generateTts}
              onChange={(e) => setGenerateTts(e.target.checked)}
            />
            Generate server audio announcement (TTS)
          </label>

          <div>
            <button type="submit" className="btn-primary" disabled={submitting}>
              {submitting ? "Publishing..." : "Publish Notice"}
            </button>
          </div>
        </form>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Active Panchayat Notices ({notices.length})</h3>
        {notices.length === 0 ? (
          <p className="muted">No active notices published for this Gram Panchayat.</p>
        ) : (
          <table className="data-table">
            <thead>
              <tr>
                <th>Title &amp; Summary</th>
                <th>Category</th>
                <th>TTS / Audio</th>
                <th>Expires</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {notices.map((n) => (
                <tr key={n.id}>
                  <td>
                    <strong>{n.title}</strong>
                    <div className="muted">{n.body}</div>
                  </td>
                  <td>{n.category}</td>
                  <td>{n.audio_asset_id ? `Audio ready (${n.tts_status})` : n.tts_status}</td>
                  <td>{n.expires_at ? new Date(n.expires_at).toLocaleString() : "No expiry"}</td>
                  <td>
                    <button
                      type="button"
                      className="btn-secondary"
                      onClick={() => void handleArchive(n)}
                    >
                      Archive
                    </button>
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
