export type StaffRole = "official" | "verifier" | "admin";
export type AnyRole =
  | "guest"
  | "resident"
  | "sahayak"
  | "field_worker"
  | "official"
  | "verifier"
  | "admin";

export const CONSOLE_ALLOWED_ROLES: readonly StaffRole[] = ["official", "verifier", "admin"];

export function isConsoleStaffRole(role: string): role is StaffRole {
  return (CONSOLE_ALLOWED_ROLES as readonly string[]).includes(role);
}

export interface TenantSummary {
  id: string;
  name: string;
  district: string;
  state: string;
  languages: string[];
}

export interface TokenResponse {
  access_token: string;
  refresh_token: string | null;
  token_type: "bearer";
  expires_in: number;
  role: AnyRole;
  tenant_id: string;
}

export interface MeProfile {
  user_id: string;
  tenant_id: string;
  username: string;
  display_name: string;
  language: string;
  ward: string | null;
  role: AnyRole;
  status: string;
}

export interface ProblemDetail {
  title?: string;
  detail?: string;
  status?: number;
}

export interface DepartmentSummaryItem {
  id: string;
  name: string;
  contact: string;
}

export interface AdminMetrics {
  tenant_id: string;
  total_grievances: number;
  open_grievances: number;
  resolved_grievances: number;
  verified_closed_grievances: number;
  avg_resolution_hours: number | null;
  by_status: Record<string, number>;
  by_category: Record<string, number>;
  active_notices: number;
  pending_corpus_documents: number;
  departments: DepartmentSummaryItem[];
  server_time: string;
}

export interface GrievanceSummary {
  id: string;
  tracking_id: string;
  client_uuid: string;
  tenant_id: string;
  reporter_id: string;
  channel: string;
  category: string;
  department_id: string | null;
  description: string;
  status: string;
  priority: string;
  created_at: string;
  updated_at: string;
}

export interface GrievanceListResponse {
  items: GrievanceSummary[];
  server_time: string;
}

export interface GrievanceEventItem {
  id: string;
  grievance_id: string;
  from_status: string | null;
  to_status: string;
  actor_id: string;
  note: string | null;
  created_at: string;
}

export interface GrievanceEventListResponse {
  grievance_id: string;
  tracking_id: string;
  events: GrievanceEventItem[];
}
