import type {
  AdminMetrics,
  GrievanceEventListResponse,
  GrievanceListResponse,
  GrievanceSummary,
  MeProfile,
  NoticeExpireSweepResponse,
  NoticeListResponse,
  NoticeSummary,
  ProblemDetail,
  SchemeDocumentItem,
  SchemeDocumentListResponse,
  TenantSummary,
  TokenResponse,
} from "./types";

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

export async function fetchAdminMetrics(token: string): Promise<AdminMetrics> {
  return apiRequest<AdminMetrics>("/v1/admin/metrics", { token });
}

export async function fetchGrievances(
  token: string,
  filters: { status?: string; category?: string } = {},
): Promise<GrievanceListResponse> {
  const params = new URLSearchParams();
  if (filters.status) {
    params.set("status_filter", filters.status);
  }
  if (filters.category) {
    params.set("category", filters.category);
  }
  const qs = params.toString();
  return apiRequest<GrievanceListResponse>(qs ? `/v1/grievances?${qs}` : "/v1/grievances", { token });
}

export async function fetchGrievanceEvents(
  token: string,
  grievanceId: string,
): Promise<GrievanceEventListResponse> {
  return apiRequest<GrievanceEventListResponse>(`/v1/grievances/${grievanceId}/events`, { token });
}

export async function assignGrievance(
  token: string,
  grievanceId: string,
  payload: { department_id?: string | null; priority?: string | null; note?: string | null },
): Promise<GrievanceSummary> {
  return apiRequest<GrievanceSummary>(`/v1/admin/grievances/${grievanceId}/assign`, {
    method: "POST",
    token,
    body: payload,
  });
}

export async function updateGrievanceStatus(
  token: string,
  grievanceId: string,
  payload: { to_status: string; note?: string | null },
): Promise<GrievanceSummary> {
  return apiRequest<GrievanceSummary>(`/v1/admin/grievances/${grievanceId}/status`, {
    method: "POST",
    token,
    body: payload,
  });
}

export async function fetchNotices(
  token: string,
  category?: string,
): Promise<NoticeListResponse> {
  const qs = category ? `?category=${encodeURIComponent(category)}` : "";
  return apiRequest<NoticeListResponse>(`/v1/notices${qs}`, { token });
}

export async function createAdminNotice(
  token: string,
  payload: {
    category: string;
    title: string;
    body: string;
    expires_at?: string | null;
    generate_tts?: boolean;
    tts_language?: string;
  },
): Promise<NoticeSummary> {
  return apiRequest<NoticeSummary>("/v1/admin/notices", {
    method: "POST",
    token,
    body: payload,
  });
}

export async function archiveAdminNotice(
  token: string,
  noticeId: string,
): Promise<NoticeSummary> {
  return apiRequest<NoticeSummary>(`/v1/admin/notices/${noticeId}`, {
    method: "DELETE",
    token,
  });
}

export async function expireStaleNotices(
  token: string,
): Promise<NoticeExpireSweepResponse> {
  return apiRequest<NoticeExpireSweepResponse>("/v1/admin/notices/expire-stale", {
    method: "POST",
    token,
  });
}

export async function fetchAdminDocuments(
  token: string,
  statusFilter?: string,
): Promise<SchemeDocumentListResponse> {
  const qs = statusFilter ? `?status_filter=${encodeURIComponent(statusFilter)}` : "";
  return apiRequest<SchemeDocumentListResponse>(`/v1/admin/documents${qs}`, { token });
}

export async function createAdminDocument(
  token: string,
  payload: {
    title: string;
    source_url: string;
    publisher: string;
    language: string;
    sector: string;
  },
): Promise<SchemeDocumentItem> {
  return apiRequest<SchemeDocumentItem>("/v1/admin/documents", {
    method: "POST",
    token,
    body: payload,
  });
}

export async function verifyAdminDocument(
  token: string,
  docId: string,
  payload: { decision: "verified" | "retired"; note?: string | null },
): Promise<SchemeDocumentItem> {
  return apiRequest<SchemeDocumentItem>(`/v1/admin/documents/${docId}/verify`, {
    method: "POST",
    token,
    body: payload,
  });
}
