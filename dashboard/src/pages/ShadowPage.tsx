import { api } from "../api";
import { ErrorNote, OutcomeBadge, Reasons } from "../components";
import { money, percent, shortId, time } from "../format";
import type { Outcome, ShadowReport, StoredRuleset } from "../types";
import { usePolling } from "../usePolling";

const OUTCOMES: Outcome[] = ["APPROVE", "REVIEW", "DECLINE"];

export default function ShadowPage({ token }: { token: string }) {
  const report = usePolling(() => api<ShadowReport | undefined>("/api/shadow/report", token), 5000);
  const rulesets = usePolling(() => api<StoredRuleset[]>("/api/rulesets", token), 15000);
  const r = report.data;

  return (
    <section>
      <div className="page-head">
        <h2>Shadow mode</h2>
        {r && <span className="muted">candidate v{r.candidateVersion} beside live v{r.liveVersion}</span>}
      </div>
      <ErrorNote error={report.error ?? rulesets.error} />

      <div className="card">
        <h3>Rulesets</h3>
        <table className="compact">
          <thead><tr><th>Version</th><th>Name</th><th>Status</th><th className="num">Review at</th><th className="num">Decline at</th><th className="num">Rules</th><th>Notes</th></tr></thead>
          <tbody>
            {(rulesets.data ?? []).map((s) => (
              <tr key={s.ruleset.version}>
                <td>v{s.ruleset.version}</td>
                <td>{s.ruleset.name}</td>
                <td><span className={`tag tag-rs-${s.status.toLowerCase()}`}>{s.status}</span></td>
                <td className="num">{s.ruleset.reviewThreshold}</td>
                <td className="num">{s.ruleset.declineThreshold}</td>
                <td className="num">{s.ruleset.rules.length}</td>
                <td className="muted">{s.notes}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {!r && !report.error && <p className="muted">No shadow ruleset is running.</p>}
      {r && (
        <>
          <div className="stats">
            <div className="card stat"><div className="stat-value">{r.compared}</div><div className="stat-label">Transactions compared</div></div>
            <div className="card stat"><div className="stat-value">{percent(r.agreementRate)}</div><div className="stat-label">Same outcome</div></div>
            <div className="card stat stat-review"><div className="stat-value">{r.escalated}</div><div className="stat-label">Stricter in shadow</div></div>
            <div className="card stat stat-approve"><div className="stat-value">{r.relaxed}</div><div className="stat-label">More lenient in shadow</div></div>
          </div>

          <div className="grid-2">
            <div className="card">
              <h3>Outcome matrix</h3>
              <table className="matrix">
                <thead>
                  <tr><th>live \ shadow</th>{OUTCOMES.map((o) => <th key={o}><OutcomeBadge outcome={o} /></th>)}</tr>
                </thead>
                <tbody>
                  {OUTCOMES.map((live) => (
                    <tr key={live}>
                      <th><OutcomeBadge outcome={live} /></th>
                      {OUTCOMES.map((sh) => (
                        <td key={sh} className={live === sh ? "diag num" : "num"}>{r.matrix[live]?.[sh] ?? 0}</td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
              <p className="muted small">Shadow results are stored, never published, and never change the live decision.</p>
            </div>
            <div className="card">
              <h3>Rule activity</h3>
              <table className="compact">
                <thead><tr><th>Reason</th><th className="num">Live</th><th className="num">Shadow</th></tr></thead>
                <tbody>
                  {Object.entries(r.reasonCounts).map(([code, [live, shadow]]) => (
                    <tr key={code}>
                      <td><code>{code}</code></td>
                      <td className="num">{live}</td>
                      <td className={shadow !== live ? "num changed" : "num"}>{shadow}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          <div className="card table-wrap">
            <h3>Recent differences</h3>
            <table>
              <thead><tr><th>When</th><th>Transaction</th><th>Account</th><th className="num">Amount</th><th>Live</th><th>Shadow</th><th>Shadow reasons</th></tr></thead>
              <tbody>
                {r.recentDifferences.map((x) => (
                  <tr key={x.transactionId}>
                    <td>{time(x.decidedAt)}</td>
                    <td><code>{shortId(x.transactionId)}</code></td>
                    <td>{x.accountId}</td>
                    <td className="num">{money(x.amountMinor, "USD")}</td>
                    <td><OutcomeBadge outcome={x.liveOutcome} /> <span className="muted">{x.liveScore}</span></td>
                    <td><OutcomeBadge outcome={x.shadowOutcome} /> <span className="muted">{x.shadowScore}</span></td>
                    <td><Reasons codes={x.shadowReasons} /></td>
                  </tr>
                ))}
                {r.recentDifferences.length === 0 && <tr><td colSpan={7} className="empty">No differences yet.</td></tr>}
              </tbody>
            </table>
          </div>
        </>
      )}
    </section>
  );
}
