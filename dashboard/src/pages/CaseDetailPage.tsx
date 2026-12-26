import { useState } from "react";
import { api } from "../api";
import { ConfidenceBar, ErrorNote, OutcomeBadge, Reasons, RecommendationBadge, StatusBadge } from "../components";
import { dateTime, evidenceKind, money, shortId } from "../format";
import type { CaseDetail, EvidenceItem } from "../types";
import { usePolling } from "../usePolling";

export default function CaseDetailPage({ token, caseId }: { token: string; caseId: string }) {
  const detail = usePolling(() => api<CaseDetail>(`/api/cases/${caseId}`, token), 4000, [caseId]);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const d = detail.data;
  if (!d) return <section><ErrorNote error={detail.error} /><p className="muted">Loading case...</p></section>;
  const c = d.caseRecord;
  const inv = d.investigation;
  const decided = c.status === "APPROVED" || c.status === "REJECTED";
  const cited = new Set(inv?.evidenceIds ?? []);

  async function decide(decision: "APPROVE" | "REJECT") {
    setBusy(true);
    setActionError(null);
    try {
      await api(`/api/cases/${caseId}/decision`, token, {
        method: "POST",
        body: JSON.stringify({ decision, note: note || null }),
      });
      detail.setData(await api<CaseDetail>(`/api/cases/${caseId}`, token));
    } catch (e) {
      setActionError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section>
      <div className="page-head">
        <h2>
          <a href="#/cases" className="back">Cases</a> / Case <code>{shortId(c.id)}</code>
        </h2>
        <StatusBadge status={c.status} />
      </div>

      <div className="grid-2">
        <div className="card">
          <h3>Transaction</h3>
          <dl className="facts">
            <dt>Amount</dt><dd className="big">{money(c.amountMinor, c.currency)}</dd>
            <dt>Account</dt><dd>{c.accountId}</dd>
            <dt>Merchant</dt><dd>{c.merchantName ?? "?"} <span className="muted">MCC {c.merchantCategory} · {c.country}</span></dd>
            <dt>Device</dt><dd><code>{c.deviceId}</code></dd>
            <dt>Occurred</dt><dd>{dateTime(c.occurredAt)}</dd>
            <dt>Risk decision</dt><dd><OutcomeBadge outcome={c.outcome} /> score {c.score}, ruleset v{c.rulesetVersion}{c.degraded && <span className="tag tag-warn">degraded</span>}</dd>
            <dt>Rules fired</dt><dd><Reasons codes={c.reasonCodes} /></dd>
            {c.description && (
              <>
                <dt>Memo</dt>
                <dd><span className="untrusted" title="Supplied by the payer. Untrusted.">{c.description}</span></dd>
              </>
            )}
          </dl>
        </div>

        <div className="card ai-panel">
          <h3>
            AI investigation
            {inv && <span className={`tag ${inv.provider === "stub" ? "tag-info" : ""}`}>{inv.provider === "stub" ? "STUB agent" : inv.provider} · {inv.model}</span>}
          </h3>
          {!inv && <p className="muted">Investigation pending...</p>}
          {inv && (
            <>
              <div className="ai-rec">
                <RecommendationBadge rec={inv.recommendation} />
                <ConfidenceBar value={inv.confidence} />
                {inv.status === "FALLBACK" && <span className="tag tag-warn">fallback</span>}
              </div>
              {inv.injectionSuspected && (
                <div className="warn-box">
                  Untrusted text on this case looks like a prompt-injection attempt. Confidence was capped at 0.5.
                </div>
              )}
              {inv.fallbackReason && <div className="warn-box">Fallback: {inv.fallbackReason}</div>}
              <p className="summary">{inv.summary}</p>
              <p className="muted small">
                Advisory only. Cites {inv.evidenceIds.length} evidence items · {inv.latencyMs} ms · {dateTime(inv.createdAt)}
              </p>
            </>
          )}

          <div className="decide">
            <h4>Analyst decision</h4>
            {decided ? (
              <p>
                <StatusBadge status={c.status} /> by <strong>{c.decidedBy}</strong> at {dateTime(c.decidedAt!)}
                {c.decisionNote && <span className="muted"> · {c.decisionNote}</span>}
              </p>
            ) : (
              <>
                <textarea placeholder="Note (optional)" value={note} onChange={(e) => setNote(e.target.value)} maxLength={1000} />
                <div className="buttons">
                  <button className="approve" disabled={busy} onClick={() => decide("APPROVE")}>Approve transaction</button>
                  <button className="reject" disabled={busy} onClick={() => decide("REJECT")}>Reject as fraud</button>
                </div>
              </>
            )}
            <ErrorNote error={actionError} />
          </div>
        </div>
      </div>

      {inv && (
        <div className="card">
          <h3>Evidence <span className="muted small">(highlighted items are cited by the AI)</span></h3>
          <ul className="evidence">
            {inv.evidencePack.map((e) => <Evidence key={e.id} item={e} cited={cited.has(e.id)} />)}
          </ul>
        </div>
      )}

      <div className="card">
        <h3>Audit trail</h3>
        <table className="compact">
          <thead><tr><th>#</th><th>When</th><th>Actor</th><th>Action</th><th>Details</th><th>Hash</th></tr></thead>
          <tbody>
            {d.audit.map((a) => (
              <tr key={a.id}>
                <td>{a.id}</td>
                <td>{dateTime(a.at)}</td>
                <td>{a.actor}</td>
                <td><code>{a.action}</code></td>
                <td className="details">{a.details}</td>
                <td><code className="muted">{a.hash.slice(0, 10)}</code></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function Evidence({ item, cited }: { item: EvidenceItem; cited: boolean }) {
  const { kind } = evidenceKind(item.id);
  const facts = Object.entries(item.facts);
  return (
    <li className={cited ? "cited" : ""}>
      <div className="ev-head">
        <span className={`kind kind-${kind}`}>{kind}</span>
        <strong>{item.title}</strong>
        <code className="muted">{item.id.length > 20 ? `${item.id.slice(0, 13)}...` : item.id}</code>
        {cited && <span className="tag tag-info">cited</span>}
      </div>
      <div className="ev-facts">
        {facts.map(([k, v]) => (
          <span key={k}><span className="muted">{k}</span> {Array.isArray(v) ? v.join(", ") : String(v)}</span>
        ))}
      </div>
      {item.untrustedText && <div className="untrusted" title="Untrusted, caller-supplied text">{item.untrustedText}</div>}
    </li>
  );
}
