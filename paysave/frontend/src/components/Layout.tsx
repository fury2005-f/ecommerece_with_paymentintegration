import type React from "react";
import { useState } from "react";
import { NavLink, Outlet } from "react-router-dom";
import { useAuth } from "../context/AuthContext";
import { api } from "../lib/api";

const NAV_ITEMS = [
  { to: "/", label: "Overview", icon: OverviewIcon, end: true },
  { to: "/failures", label: "Failures", icon: FailuresIcon, end: false },
  { to: "/exceptions", label: "Exceptions", icon: ExceptionsIcon, end: false },
  { to: "/review-queue", label: "Review queue", icon: QueueIcon, end: false },
];

export default function Layout() {
  const { username, logout } = useAuth();
  const [seeding, setSeeding] = useState(false);
  const [seedMsg, setSeedMsg] = useState<string | null>(null);

  async function reseed() {
    if (!confirm("This wipes all payments/failures/actions/audit log and reloads a fresh synthetic batch. Continue?")) {
      return;
    }
    setSeeding(true);
    setSeedMsg(null);
    try {
      const res = await api.post("/seed");
      const s = res.data;
      setSeedMsg(`Seeded ${s.totalPayments} payments (${s.failedPayments} failed -> ${s.recovered} recovered, ${s.escalated} escalated).`);
    } catch {
      setSeedMsg("Seeding failed - is the backend running?");
    } finally {
      setSeeding(false);
      setTimeout(() => setSeedMsg(null), 6000);
    }
  }

  return (
    <div className="flex min-h-screen bg-slate-50">
      <aside className="flex w-60 shrink-0 flex-col border-r border-slate-200 bg-white">
        <div className="flex items-center gap-2 px-5 py-5">
          <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-indigo-600 text-sm font-bold text-white">
            P
          </div>
          <div>
            <div className="text-sm font-semibold text-slate-900">PaySave</div>
            <div className="text-[11px] text-slate-400">AI Revenue Recovery</div>
          </div>
        </div>

        <nav className="flex-1 space-y-0.5 px-3 py-2">
          {NAV_ITEMS.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              className={({ isActive }) =>
                `flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors ${
                  isActive
                    ? "bg-indigo-50 text-indigo-700"
                    : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
                }`
              }
            >
              <item.icon className="h-4 w-4 shrink-0" />
              {item.label}
            </NavLink>
          ))}
        </nav>

        <div className="space-y-2 border-t border-slate-200 p-3">
          <button
            onClick={reseed}
            disabled={seeding}
            className="w-full rounded-lg border border-slate-200 px-3 py-2 text-xs font-medium text-slate-600 hover:bg-slate-50 disabled:opacity-50"
          >
            {seeding ? "Seeding..." : "Reseed demo data"}
          </button>
          {seedMsg && <p className="text-[11px] leading-snug text-slate-500">{seedMsg}</p>}
          <div className="flex items-center justify-between px-1 pt-1">
            <span className="text-xs text-slate-400">{username}</span>
            <button onClick={logout} className="text-xs font-medium text-slate-500 hover:text-slate-800">
              Sign out
            </button>
          </div>
        </div>
      </aside>

      <main className="flex-1 overflow-x-hidden">
        <Outlet />
      </main>
    </div>
  );
}

function OverviewIcon(props: React.SVGProps<SVGSVGElement>) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.75} {...props}>
      <path d="M3 13.5 9 7l4 4 8-8" strokeLinecap="round" strokeLinejoin="round" />
      <path d="M14 3h7v7" strokeLinecap="round" strokeLinejoin="round" />
      <path d="M3 21h18" strokeLinecap="round" />
    </svg>
  );
}
function FailuresIcon(props: React.SVGProps<SVGSVGElement>) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.75} {...props}>
      <path d="M12 9v4" strokeLinecap="round" />
      <path d="M12 17h.01" strokeLinecap="round" />
      <path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0Z" />
    </svg>
  );
}
function ExceptionsIcon(props: React.SVGProps<SVGSVGElement>) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.75} {...props}>
      <circle cx="12" cy="12" r="9" />
      <path d="m15 9-6 6M9 9l6 6" strokeLinecap="round" />
    </svg>
  );
}
function QueueIcon(props: React.SVGProps<SVGSVGElement>) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.75} {...props}>
      <rect x="3" y="4" width="18" height="4" rx="1" />
      <rect x="3" y="10" width="18" height="4" rx="1" />
      <rect x="3" y="16" width="18" height="4" rx="1" />
    </svg>
  );
}
