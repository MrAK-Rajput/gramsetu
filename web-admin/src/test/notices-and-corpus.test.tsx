import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import React from "react";
import { afterEach, describe, expect, it, vi } from "vitest";
import AdminHomePage from "@/app/page";
import { AuthProvider } from "@/lib/auth-context";

import type { NoticeSummary, SchemeDocumentItem } from "@/lib/types";

const SESSION_KEY = "gramsetu_admin_session_v1";

function seedSession(role: "official" | "verifier", username: string, userId: string) {
  window.sessionStorage.setItem(
    SESSION_KEY,
    JSON.stringify({
      accessToken: `${role}-token`,
      refreshToken: "refresh-1",
      tenantId: "t-alpha",
      tenantName: "Rampur GP",
      role,
      profile: {
        user_id: userId,
        tenant_id: "t-alpha",
        username,
        display_name: username,
        language: "en",
        ward: null,
        role,
        status: "active",
      },
    }),
  );
}

describe("Notice publishing and corpus verification workflow", () => {
  afterEach(() => {
    window.sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it("allows official to publish/archive/expire notices and submit pending doc without self-verifying", async () => {
    seedSession("official", "sarpanch_alpha", "u-off");

    const noticesList: NoticeSummary[] = [
      {
        id: "n-1",
        tenant_id: "t-alpha",
        category: "water",
        title: "Morning Tank Cleaning",
        body: "Overhead tank cleaning at 7 AM.",
        audio_asset_id: null,
        audio_url: null,
        publish_at: "2026-12-09T06:00:00Z",
        expires_at: null,
        status: "published",
        tts_status: "not_requested",
        created_at: "2026-12-09T06:00:00Z",
        updated_at: "2026-12-09T06:00:00Z",
      },
    ];
    const docsList: SchemeDocumentItem[] = [
      {
        id: "doc-1",
        title: "JJM Handpump Manual",
        source_url: "https://jaljeevanmission.gov.in/manual.pdf",
        publisher: "DDWS",
        published_at: null,
        verified_at: null,
        verified_by: null,
        language: "en",
        sector: "water_sanitation",
        status: "pending",
        updated_at: "2026-12-09T09:00:00Z",
      },
    ];

    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.endsWith("/v1/tenants")) {
        return new Response(
          JSON.stringify([
            { id: "t-alpha", name: "Rampur GP", district: "Varanasi", state: "UP", languages: ["hi", "en"] },
          ]),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/me")) {
        return new Response(
          JSON.stringify({
            user_id: "u-off",
            tenant_id: "t-alpha",
            username: "sarpanch_alpha",
            display_name: "sarpanch_alpha",
            language: "en",
            ward: null,
            role: "official",
            status: "active",
          }),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/admin/metrics")) {
        return new Response(
          JSON.stringify({
            tenant_id: "t-alpha",
            total_grievances: 1,
            open_grievances: 1,
            resolved_grievances: 0,
            verified_closed_grievances: 0,
            avg_resolution_hours: null,
            by_status: { SUBMITTED: 1 },
            by_category: { water: 1 },
            active_notices: noticesList.length,
            pending_corpus_documents: docsList.filter((d) => d.status === "pending").length,
            departments: [],
            server_time: "2026-12-09T10:00:00Z",
          }),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/notices") && (!init?.method || init.method === "GET")) {
        return new Response(
          JSON.stringify({ items: noticesList, server_time: "2026-12-09T10:00:00Z" }),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/admin/notices") && init?.method === "POST") {
        const body = JSON.parse(String(init.body));
        const created = {
          id: "n-2",
          tenant_id: "t-alpha",
          category: body.category,
          title: body.title,
          body: body.body,
          audio_asset_id: "audio-1",
          audio_url: "https://minio/n-2.wav",
          publish_at: "2026-12-09T10:05:00Z",
          expires_at: body.expires_at ?? null,
          status: "published",
          tts_status: "ready",
          created_at: "2026-12-09T10:05:00Z",
          updated_at: "2026-12-09T10:05:00Z",
        };
        noticesList.push(created);
        return new Response(JSON.stringify(created), { status: 201 });
      }
      if (url.endsWith("/v1/admin/notices/expire-stale") && init?.method === "POST") {
        return new Response(
          JSON.stringify({
            expired_count: 1,
            expired_ids: ["old-1"],
            swept_at: "2026-12-09T10:06:00Z",
          }),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/admin/notices/n-1") && init?.method === "DELETE") {
        const idx = noticesList.findIndex((n) => n.id === "n-1");
        if (idx >= 0) {
          noticesList.splice(idx, 1);
        }
        return new Response(
          JSON.stringify({
            id: "n-1",
            tenant_id: "t-alpha",
            category: "water",
            title: "Morning Tank Cleaning",
            body: "Overhead tank cleaning at 7 AM.",
            audio_asset_id: null,
            audio_url: null,
            publish_at: "2026-12-09T06:00:00Z",
            expires_at: null,
            status: "archived",
            tts_status: "not_requested",
            created_at: "2026-12-09T06:00:00Z",
            updated_at: "2026-12-09T10:07:00Z",
          }),
          { status: 200 },
        );
      }
      if (url.includes("/v1/admin/documents") && (!init?.method || init.method === "GET")) {
        return new Response(
          JSON.stringify({ items: docsList, server_time: "2026-12-09T10:00:00Z" }),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/admin/documents") && init?.method === "POST") {
        const body = JSON.parse(String(init.body));
        const created = {
          id: "doc-2",
          title: body.title,
          source_url: body.source_url,
          publisher: body.publisher,
          published_at: null,
          verified_at: null,
          verified_by: null,
          language: body.language,
          sector: body.sector,
          status: "pending",
          updated_at: "2026-12-09T10:08:00Z",
        };
        docsList.push(created);
        return new Response(JSON.stringify(created), { status: 201 });
      }
      return new Response(JSON.stringify({ detail: "Unexpected" }), { status: 404 });
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
      <AuthProvider>
        <AdminHomePage />
      </AuthProvider>,
    );

    await screen.findByText(/Total Grievances/i);
    fireEvent.click(screen.getByRole("button", { name: /^Notices$/i }));
    await screen.findByText("Morning Tank Cleaning");

    fireEvent.change(screen.getByLabelText(/Notice title/i), {
      target: { value: "Gram Sabha Water Review" },
    });
    fireEvent.change(screen.getByLabelText(/Notice body/i), {
      target: { value: "Sunday 10 AM at Panchayat Bhavan." },
    });
    fireEvent.click(screen.getByRole("button", { name: /Publish Notice/i }));
    await screen.findByText("Gram Sabha Water Review");

    fireEvent.click(screen.getByRole("button", { name: /Run Expiry Sweep/i }));
    await screen.findByText(/1 stale notice\(s\) expired/i);

    fireEvent.click(screen.getAllByRole("button", { name: /^Archive$/i })[0]);
    await waitFor(() => {
      expect(screen.queryByText("Morning Tank Cleaning")).not.toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole("button", { name: /Corpus Verification/i }));
    await screen.findByText("JJM Handpump Manual");
    expect(screen.getByText(/Read-only moderation status/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Approve$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /^Retire$/i })).not.toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Document title/i), {
      target: { value: "SBM-G Phase II Operational Guidelines" },
    });
    fireEvent.change(screen.getByLabelText(/Source URL/i), {
      target: { value: "https://swachhbharatmission.gov.in/sbm.pdf" },
    });
    fireEvent.change(screen.getByLabelText(/Publisher/i), {
      target: { value: "DDWS" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Submit for Verification/i }));
    await screen.findByText("SBM-G Phase II Operational Guidelines");
  });

  it("allows verifier to approve and retire corpus documents", async () => {
    seedSession("verifier", "verifier_alpha", "u-ver");

    const docsList: SchemeDocumentItem[] = [
      {
        id: "doc-10",
        title: "Amrit Sarovar Guidelines",
        source_url: "https://missionamritsarovar.gov.in/guide.pdf",
        publisher: "MoRD",
        published_at: null,
        verified_at: null,
        verified_by: null,
        language: "en",
        sector: "water_sanitation",
        status: "pending",
        updated_at: "2026-12-09T09:00:00Z",
      },
    ];

    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input);
        if (url.endsWith("/v1/tenants")) {
          return new Response(
            JSON.stringify([
              { id: "t-alpha", name: "Rampur GP", district: "Varanasi", state: "UP", languages: ["hi", "en"] },
            ]),
            { status: 200 },
          );
        }
        if (url.endsWith("/v1/me")) {
          return new Response(
            JSON.stringify({
              user_id: "u-ver",
              tenant_id: "t-alpha",
              username: "verifier_alpha",
              display_name: "verifier_alpha",
              language: "en",
              ward: null,
              role: "verifier",
              status: "active",
            }),
            { status: 200 },
          );
        }
        if (url.endsWith("/v1/admin/metrics")) {
          return new Response(
            JSON.stringify({
              tenant_id: "t-alpha",
              total_grievances: 0,
              open_grievances: 0,
              resolved_grievances: 0,
              verified_closed_grievances: 0,
              avg_resolution_hours: null,
              by_status: {},
              by_category: {},
              active_notices: 0,
              pending_corpus_documents: docsList.filter((d) => d.status === "pending").length,
              departments: [],
              server_time: "2026-12-09T10:00:00Z",
            }),
            { status: 200 },
          );
        }
        if (url.includes("/v1/admin/documents") && (!init?.method || init.method === "GET")) {
          return new Response(
            JSON.stringify({ items: docsList, server_time: "2026-12-09T10:00:00Z" }),
            { status: 200 },
          );
        }
        if (url.endsWith("/v1/admin/documents/doc-10/verify") && init?.method === "POST") {
          const body = JSON.parse(String(init.body));
          docsList[0] = {
            ...docsList[0],
            status: body.decision,
            verified_at: "2026-12-09T10:15:00Z",
            verified_by: "u-ver",
          };
          return new Response(JSON.stringify(docsList[0]), { status: 200 });
        }
        return new Response(JSON.stringify({ detail: "Not found" }), { status: 404 });
      }),
    );

    render(
      <AuthProvider>
        <AdminHomePage />
      </AuthProvider>,
    );

    await screen.findByText(/Total Grievances/i);
    fireEvent.click(screen.getByRole("button", { name: /Corpus Verification/i }));
    await screen.findByText("Amrit Sarovar Guidelines");

    fireEvent.click(screen.getByRole("button", { name: /^Approve$/i }));
    await screen.findByText(/marked verified/i);

    fireEvent.click(screen.getByRole("button", { name: /^Retire$/i }));
    await screen.findByText(/marked retired/i);
  });
});
