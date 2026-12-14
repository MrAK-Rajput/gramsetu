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
  assignee_id?: string | null;
  description: string;
  status: string;
  priority: string;
  urgency_score?: number | null;
  sla_due_at?: string | null;
  cluster_id?: string | null;
  ai_triage?: {
    confidence?: number;
    triage_provider?: string;
    safety_flags?: string[];
    bilingual_summary_en?: string;
    bilingual_summary_hi?: string;
    suggested_checklist?: string[];
    rationale?: string;
    cluster_size?: number;
  } | null;
  created_at: string;
  updated_at: string;
}

export interface AssignableUserItem {
  id: string;
  username: string;
  role: string;
  active_grievances: number;
}

export interface AssignableUserListResponse {
  items: AssignableUserItem[];
}

export interface SlaBreachCheckResponse {
  checked_at: string;
  breached_count: number;
  escalated_ids: string[];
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

export interface NoticeSummary {
  id: string;
  tenant_id: string;
  category: string;
  title: string;
  body: string;
  audio_asset_id: string | null;
  audio_url: string | null;
  publish_at: string;
  expires_at: string | null;
  status: string;
  tts_status: string;
  created_at: string;
  updated_at: string;
}

export interface NoticeListResponse {
  items: NoticeSummary[];
  server_time: string;
}

export interface NoticeExpireSweepResponse {
  expired_count: number;
  expired_ids: string[];
  swept_at: string;
}

export interface SchemeDocumentItem {
  id: string;
  title: string;
  source_url: string;
  publisher: string;
  published_at: string | null;
  verified_at: string | null;
  verified_by: string | null;
  language: string;
  sector: string;
  status: "pending" | "verified" | "retired" | "approved" | string;
  chunk_count?: number;
  updated_at: string;
}

export interface SchemeDocumentListResponse {
  items: SchemeDocumentItem[];
  server_time: string;
}

export interface SchemeChunkPreviewItem {
  chunk_index: number;
  passage_ref: string;
  heading: string | null;
  content_text: string;
  content_sha256: string;
}

export interface SchemeChunkListResponse {
  doc_id: string;
  items: SchemeChunkPreviewItem[];
}

export interface RagSyncStatusResponse {
  synced: boolean;
  indexed_documents: number;
  skipped_unverified_documents: number;
  indexed_chunks: number;
  embedding_model: string;
}
