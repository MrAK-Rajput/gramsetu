import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import AdminHomePage from "@/app/page";
import { AuthProvider } from "@/lib/auth-context";

const TENANT_ALPHA = "0193a8f0-0000-7000-8000-000000000001";
const DEPT_WATER = "0193a8f1-0000-7000-8000-000000000001";

describe("web-admin grievance dashboard & analytics metrics", () => {
  beforeEach(() => {
    window.sessionStorage.setItem(
      "gramsetu_admin_session_v1",
      JSON.stringify({
        accessToken: "tok-off",
        refreshToken: "ref-off",
        tenantId: TENANT_ALPHA,
        tenantName: "Rampur GP",
        role: "official",
        profile: {
          user_id: "u-off",
          tenant_id: TENANT_ALPHA,
          username: "pradhan_rampur",
          display_name: "Pradhan Ji",
          language: "hi",
          ward: null,
          role: "official",
          status: "active",
        },
      }),
    );
    vi.restoreAllMocks();
  });

  it("renders analytics KPIs, filters queue, assigns department, and transitions status", async () => {
    const assignCalls: string[] = [];
    const statusCalls: string[] = [];
    let currentStatus = "SUBMITTED";

    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.endsWith("/v1/tenants")) {
        return new Response(
          JSON.stringify([
            { id: TENANT_ALPHA, name: "Rampur GP", district: "Sitapur", state: "UP", languages: ["hi", "en"] },
          ]),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/me")) {
        return new Response(
          JSON.stringify({
            user_id: "u-off",
            tenant_id: TENANT_ALPHA,
            username: "pradhan_rampur",
            display_name: "Pradhan Ji",
            language: "hi",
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
            tenant_id: TENANT_ALPHA,
            total_grievances: 4,
            open_grievances: 3,
            resolved_grievances: 1,
            verified_closed_grievances: 0,
            avg_resolution_hours: 18.5,
            by_status: { SUBMITTED: 3, RESOLVED: 1 },
            by_category: { water: 4 },
            active_notices: 2,
            pending_corpus_documents: 1,
            departments: [
              { id: DEPT_WATER, name: "Drinking Water & Sanitation", contact: "Jal Desk" },
            ],
            server_time: "2026-12-09T10:00:00Z",
          }),
          { status: 200 },
        );
      }
      if (url.includes("/v1/grievances/") && url.endsWith("/events")) {
        return new Response(
          JSON.stringify({
            grievance_id: "g-1",
            tracking_id: "GS-2026-1001",
            events: [
              {
                id: "e-1",
                grievance_id: "g-1",
                from_status: null,
                to_status: currentStatus,
                actor_id: "u-1",
                note: "Submitted",
                created_at: "2026-12-09T09:00:00Z",
              },
            ],
          }),
          { status: 200 },
        );
      }
      if (url.includes("/v1/admin/grievances/g-1/assign")) {
        assignCalls.push(String(init?.body));
        currentStatus = "ASSIGNED";
        return new Response(
          JSON.stringify({
            id: "g-1",
            tracking_id: "GS-2026-1001",
            client_uuid: "c-1",
            tenant_id: TENANT_ALPHA,
            reporter_id: "u-1",
            channel: "voice",
            category: "water",
            department_id: DEPT_WATER,
            description: "Handpump broken in Ward 2",
            status: "ASSIGNED",
            priority: "high",
            created_at: "2026-12-09T09:00:00Z",
            updated_at: "2026-12-09T09:30:00Z",
          }),
          { status: 200 },
        );
      }
      if (url.includes("/v1/admin/grievances/g-1/status")) {
        statusCalls.push(String(init?.body));
        currentStatus = "IN_PROGRESS";
        return new Response(
          JSON.stringify({
            id: "g-1",
            tracking_id: "GS-2026-1001",
            client_uuid: "c-1",
            tenant_id: TENANT_ALPHA,
            reporter_id: "u-1",
            channel: "voice",
            category: "water",
            department_id: DEPT_WATER,
            description: "Handpump broken in Ward 2",
            status: "IN_PROGRESS",
            priority: "high",
            created_at: "2026-12-09T09:00:00Z",
            updated_at: "2026-12-09T10:00:00Z",
          }),
          { status: 200 },
        );
      }
      if (url.includes("/v1/grievances")) {
        return new Response(
          JSON.stringify({
            items: [
              {
                id: "g-1",
                tracking_id: "GS-2026-1001",
                client_uuid: "c-1",
                tenant_id: TENANT_ALPHA,
                reporter_id: "u-1",
                channel: "voice",
                category: "water",
                department_id: null,
                description: "Handpump broken in Ward 2",
                status: currentStatus,
                priority: "normal",
                created_at: "2026-12-09T09:00:00Z",
                updated_at: "2026-12-09T09:00:00Z",
              },
            ],
            server_time: "2026-12-09T10:00:00Z",
          }),
          { status: 200 },
        );
      }
      return new Response("{}", { status: 404 });
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
      <AuthProvider>
        <AdminHomePage />
      </AuthProvider>,
    );

    expect(await screen.findByTestId("kpi-total-grievances")).toHaveTextContent("4");
    expect(screen.getByTestId("kpi-avg-hours")).toHaveTextContent("18.5 h");

    fireEvent.click(screen.getByRole("button", { name: "Grievances & Metrics" }));
    expect(await screen.findByText("GS-2026-1001")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Manage" }));
    expect(await screen.findByTestId("grievance-detail-panel")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Save Assignment" }));
    await waitFor(() => expect(assignCalls).toHaveLength(1));

    fireEvent.click(await screen.findByRole("button", { name: "Mark IN_PROGRESS" }));
    await waitFor(() => expect(statusCalls).toHaveLength(1));
  });
});
