import type { MeProfile, ProblemDetail, TenantSummary, TokenResponse } from "./types";

const DEFAULT_API_BASE = "http://localhost:8000";

export function getApiBaseUrl(): string {
  const configured = process.env.NEXT_PUBLIC_API_BASE_URL?.trim();
  return (configured || DEFAULT_API_BASE).replace(/\/+$/, "");
}

export class ApiError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

async function parseErrorMessage(response: Response): Promise<string> {
  try {
    const body = (await response.json()) as ProblemDetail;
    return body.detail || body.title || `HTTP ${response.status}`;
  } catch {
    return `HTTP ${response.status}`;
  }
}

export async function apiRequest<T>(
  path: string,
  options: {
    method?: string;
    token?: string | null;
    body?: unknown;
  } = {},
): Promise<T> {
  const headers: Record<string, string> = {};
  if (options.body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (options.token) {
    headers.Authorization = `Bearer ${options.token}`;
  }

  const response = await fetch(`${getApiBaseUrl()}${path}`, {
    method: options.method ?? "GET",
    headers,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  });

  if (!response.ok) {
    throw new ApiError(response.status, await parseErrorMessage(response));
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export async function fetchTenants(): Promise<TenantSummary[]> {
  return apiRequest<TenantSummary[]>("/v1/tenants");
}

export async function loginWithPin(payload: {
  tenant_id: string;
  username: string;
  pin: string;
}): Promise<TokenResponse> {
  return apiRequest<TokenResponse>("/v1/auth/login", {
    method: "POST",
    body: payload,
  });
}

export async function fetchMe(token: string): Promise<MeProfile> {
  return apiRequest<MeProfile>("/v1/me", { token });
}
