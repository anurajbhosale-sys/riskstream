import { api } from "../api";
import { ErrorNote, OutcomeBadge, Reasons } from "../components";
import { money, shortId, time } from "../format";
import type { Decision } from "../types";
import { usePolling } from "../usePolling";

export default function FeedPage({ token }: { token: string }) {
  const feed = usePolling(() => api<Decision[]>("/api/decisions?limit=60", token), 2000);
  const stats = usePolling(() => api<Record<string, number>>("/api/decisions/stats?window=PT1H", token), 5000);
  const s = stats.data ?? {};
  const total = (s.APPROVE ?? 0) + (s.REVIEW ?? 0) + (s.DECLINE ?? 0);

  return (
    <section>
      <div className="page-head">
        <h2>Live decision feed</h2>
        <span className="live-dot">refreshing every 2 s</span>
      </div>
      <div className="stats">
        <Stat label="Decisions (1 h)" value={total} />
        <Stat label="Approved" value={s.APPROVE ?? 0} tone="approve" />
        <Stat label="Review" value={s.REVIEW ?? 0} tone="review" />
        <Stat label="Declined" value={s.DECLINE ?? 0} tone="decline" />
      </div>
      <ErrorNote error={feed.error} />
      <div className="card table-wrap">
        <table>
          <thead>
            <tr>
              <th>Decided</th>
              <th>Transaction</th>
              <th>Account</th>
              <th className="num">Amount</th>
              <th>Merchant</th>
              <th>Outcome</th>
              <th className="num">Score</th>
              <th>Reasons</th>
              <th className="num">Latency</th>
            </tr>
          </thead>
          <tbody>
            {(feed.data ?? []).map((d) => (
              <tr key={d.transactionId}>
                <td>{time(d.decidedAt)}</td>
                <td><code>{shortId(d.transactionId)}</code></td>
                <td>{d.accountId}</td>
                <td className="num">{money(d.amountMinor, d.currency)}</td>
                <td>
                  {d.merchantName} <span className="muted">{d.merchantCategory} · {d.country}</span>
                </td>
                <td><OutcomeBadge outcome={d.outcome} /></td>
                <td className="num">{d.score}</td>
                <td><Reasons codes={d.reasonCodes} /></td>
                <td className="num">{d.latencyMillis} ms</td>
              </tr>
            ))}
            {feed.data?.length === 0 && (
              <tr><td colSpan={9} className="empty">No decisions yet. Submit transactions or run the seeder.</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function Stat({ label, value, tone }: { label: string; value: number; tone?: string }) {
  return (
    <div className={`card stat ${tone ? `stat-${tone}` : ""}`}>
      <div className="stat-value">{value}</div>
      <div className="stat-label">{label}</div>
    </div>
  );
}
