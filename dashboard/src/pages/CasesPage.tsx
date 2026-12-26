import { useState } from "react";
import { api } from "../api";
import { ConfidenceBar, ErrorNote, OutcomeBadge, Reasons, RecommendationBadge, StatusBadge } from "../components";
import { dateTime, money } from "../format";
import type { CaseSummary } from "../types";
import { usePolling } from "../usePolling";

const VIEWS = {
  queue: { label: "Queue", status: "OPEN,INVESTIGATING,AWAITING_REVIEW" },
  decided: { label: "Decided", status: "APPROVED,REJECTED" },
} as const;

export default function CasesPage({ token }: { token: string }) {
  const [view, setView] = useState<keyof typeof VIEWS>("queue");
  const cases = usePolling(
    () => api<CaseSummary[]>(`/api/cases?status=${VIEWS[view].status}&limit=200`, token),
    3000,
    [view],
  );

  return (
    <section>
      <div className="page-head">
        <h2>Cases</h2>
        <div className="tabs">
          {(Object.keys(VIEWS) as (keyof typeof VIEWS)[]).map((k) => (
            <button key={k} className={k === view ? "tab active" : "tab"} onClick={() => setView(k)}>
              {VIEWS[k].label}
            </button>
          ))}
        </div>
      </div>
      <ErrorNote error={cases.error} />
      <div className="card table-wrap">
        <table>
          <thead>
            <tr>
              <th>Opened</th>
              <th>Account</th>
              <th className="num">Amount</th>
              <th>Risk</th>
              <th>Reasons</th>
              <th>AI recommendation</th>
              <th>Status</th>
            </tr>
          </thead>
          <tbody>
            {(cases.data ?? []).map((c) => (
              <tr key={c.caseRecord.id} className="clickable"
                  onClick={() => (window.location.hash = `/cases/${c.caseRecord.id}`)}>
                <td>{dateTime(c.caseRecord.openedAt)}</td>
                <td>{c.caseRecord.accountId}</td>
                <td className="num">{money(c.caseRecord.amountMinor, c.caseRecord.currency)}</td>
                <td><OutcomeBadge outcome={c.caseRecord.outcome} /> <span className="muted">{c.caseRecord.score}</span></td>
                <td><Reasons codes={c.caseRecord.reasonCodes} /></td>
                <td>
                  <span className="ai-cell">
                    <RecommendationBadge rec={c.aiRecommendation} />
                    {c.aiConfidence !== null && <ConfidenceBar value={c.aiConfidence} />}
                    {c.aiStatus === "FALLBACK" && <span className="tag tag-warn">fallback</span>}
                    {c.injectionSuspected && <span className="tag tag-danger" title="Untrusted text looks like a prompt-injection attempt">injection?</span>}
                  </span>
                </td>
                <td><StatusBadge status={c.caseRecord.status} /></td>
              </tr>
            ))}
            {cases.data?.length === 0 && (
              <tr><td colSpan={7} className="empty">No cases in this view.</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  );
}
