import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import AdminHomePage from "@/app/page";
import { AuthProvider } from "@/lib/auth-context";

const TENANT_ALPHA = "0193a8f0-0000-7000-8000-000000000001";

describe("web-admin tenant login & RBAC shell", () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it("blocks resident accounts from console access", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.endsWith("/v1/tenants")) {
        return new Response(
          JSON.stringify([
            { id: TENANT_ALPHA, name: "Rampur GP", district: "Sitapur", state: "UP", languages: ["hi", "en"] },
          ]),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/auth/login")) {
        return new Response(
          JSON.stringify({
            access_token: "tok-res",
            refresh_token: null,
            token_type: "bearer",
            expires_in: 1800,
            role: "resident",
            tenant_id: TENANT_ALPHA,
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

    await screen.findByRole("button", { name: "Sign In" });
    fireEvent.change(screen.getByLabelText("Username"), { target: { value: "sita_res" } });
    fireEvent.change(screen.getByLabelText("PIN"), { target: { value: "4321" } });
    fireEvent.click(screen.getByRole("button", { name: "Sign In" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("does not have Panchayat Console access");
  });

  it("allows verifier login and hides official-only tabs while exposing Corpus Verification", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.endsWith("/v1/tenants")) {
        return new Response(
          JSON.stringify([
            { id: TENANT_ALPHA, name: "Rampur GP", district: "Sitapur", state: "UP", languages: ["hi", "en"] },
          ]),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/auth/login")) {
        return new Response(
          JSON.stringify({
            access_token: "tok-ver",
            refresh_token: "ref-ver",
            token_type: "bearer",
            expires_in: 1800,
            role: "verifier",
            tenant_id: TENANT_ALPHA,
          }),
          { status: 200 },
        );
      }
      if (url.endsWith("/v1/me")) {
        return new Response(
          JSON.stringify({
            user_id: "u-ver",
            tenant_id: TENANT_ALPHA,
            username: "verifier_rampur",
            display_name: "Dr. Verifier",
            language: "en",
            ward: null,
            role: "verifier",
            status: "active",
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

    await screen.findByRole("button", { name: "Sign In" });
    fireEvent.change(screen.getByLabelText("Username"), { target: { value: "verifier_rampur" } });
    fireEvent.change(screen.getByLabelText("PIN"), { target: { value: "4321" } });
    fireEvent.click(screen.getByRole("button", { name: "Sign In" }));

    await waitFor(() => {
      expect(screen.getByTestId("staff-role-pill")).toHaveTextContent("verifier");
    });
    expect(screen.getByRole("button", { name: "Corpus Verification" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Grievances & Metrics/i })).not.toBeInTheDocument();
  });
});
