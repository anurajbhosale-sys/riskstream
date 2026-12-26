import { useState } from "react";
import { login } from "../api";
import type { Session } from "../types";
import { ErrorNote } from "../components";

export default function LoginPage({ onLogin }: { onLogin: (s: Session) => void }) {
  const [username, setUsername] = useState("analyst");
  const [password, setPassword] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      onLogin(await login(username, password));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Login failed");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="login">
      <form className="card login-card" onSubmit={submit}>
        <h1>
          <img src="/favicon.svg" alt="" width={28} height={28} /> RiskStream
        </h1>
        <p className="muted">Fraud analyst console</p>
        <label>
          Username
          <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" />
        </label>
        <label>
          Password
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)}
                 autoComplete="current-password" />
        </label>
        <ErrorNote error={error} />
        <button className="primary" disabled={busy || !password}>
          {busy ? "Signing in..." : "Sign in"}
        </button>
        <p className="hint">Demo users: analyst / analyst-demo, admin / admin-demo</p>
      </form>
    </div>
  );
}
