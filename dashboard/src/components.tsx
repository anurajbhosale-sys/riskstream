import type { CaseStatus, Outcome, Recommendation } from "./types";

export function OutcomeBadge({ outcome }: { outcome: Outcome }) {
  return <span className={`badge badge-${outcome.toLowerCase()}`}>{outcome}</span>;
}

const statusLabel: Record<CaseStatus, string> = {
  OPEN: "Open",
  INVESTIGATING: "Investigating",
  AWAITING_REVIEW: "Awaiting review",
  APPROVED: "Approved",
  REJECTED: "Rejected",
};

export function StatusBadge({ status }: { status: CaseStatus }) {
  return <span className={`badge badge-status-${status.toLowerCase()}`}>{statusLabel[status]}</span>;
}

export function RecommendationBadge({ rec }: { rec: Recommendation | null }) {
  if (!rec) return <span className="muted">pending</span>;
  return <span className={`badge badge-rec-${rec.toLowerCase()}`}>{rec}</span>;
}

export function Reasons({ codes }: { codes: string[] }) {
  if (codes.length === 0) return <span className="muted">none</span>;
  return (
    <span className="reasons">
      {codes.map((c) => (
        <code key={c} className={c.startsWith("FEATURES_") || c.startsWith("DEGRADED") ? "reason reason-sys" : "reason"}>
          {c}
        </code>
      ))}
    </span>
  );
}

export function ConfidenceBar({ value }: { value: number }) {
  return (
    <span className="confidence" title={`confidence ${value.toFixed(2)}`}>
      <span className="confidence-track">
        <span className="confidence-fill" style={{ width: `${Math.round(value * 100)}%` }} />
      </span>
      <span className="confidence-label">{value.toFixed(2)}</span>
    </span>
  );
}

export function ErrorNote({ error }: { error: string | null }) {
  return error ? <div className="error">{error}</div> : null;
}
