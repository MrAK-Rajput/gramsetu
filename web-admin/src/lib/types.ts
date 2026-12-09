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
