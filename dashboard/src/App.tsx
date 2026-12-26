import { useEffect, useState } from "react";
import { loadSession, saveSession, setUnauthorizedHandler } from "./api";
import type { Session } from "./types";
import LoginPage from "./pages/LoginPage";
import FeedPage from "./pages/FeedPage";
import CasesPage from "./pages/CasesPage";
import CaseDetailPage from "./pages/CaseDetailPage";
import ShadowPage from "./pages/ShadowPage";

function useHashRoute(): string {
  const [route, setRoute] = useState(() => window.location.hash.slice(1) || "/feed");
  useEffect(() => {
    const on = () => setRoute(window.location.hash.slice(1) || "/feed");
    window.addEventListener("hashchange", on);
    return () => window.removeEventListener("hashchange", on);
  }, []);
  return route;
}

const NAV = [
  { href: "/feed", label: "Live feed" },
  { href: "/cases", label: "Cases" },
  { href: "/shadow", label: "Shadow mode" },
];

export default function App() {
  const [session, setSession] = useState<Session | null>(loadSession);
  const route = useHashRoute();

  useEffect(() => {
    setUnauthorizedHandler(() => {
      saveSession(null);
      setSession(null);
    });
  }, []);

  if (!session) {
    return (
      <LoginPage
        onLogin={(s) => {
          saveSession(s);
          setSession(s);
        }}
      />
    );
  }

  const token = session.accessToken;
  let page;
  const caseMatch = route.match(/^\/cases\/([0-9a-f-]{36})$/);
  if (caseMatch) page = <CaseDetailPage token={token} caseId={caseMatch[1]} />;
  else if (route.startsWith("/cases")) page = <CasesPage token={token} />;
  else if (route.startsWith("/shadow")) page = <ShadowPage token={token} />;
  else page = <FeedPage token={token} />;

  return (
    <div className="shell">
      <header className="topbar">
        <a className="brand" href="#/feed">
          <img src="/favicon.svg" alt="" width={22} height={22} />
          RiskStream
        </a>
        <nav>
          {NAV.map((n) => (
            <a key={n.href} href={`#${n.href}`} className={route.startsWith(n.href) ? "active" : ""}>
              {n.label}
            </a>
          ))}
        </nav>
        <div className="user">
          <span>
            {session.username} <span className="muted">({session.roles.join(", ")})</span>
          </span>
          <button
            className="link"
            onClick={() => {
              saveSession(null);
              setSession(null);
            }}
          >
            Sign out
          </button>
        </div>
      </header>
      <main>{page}</main>
    </div>
  );
}
