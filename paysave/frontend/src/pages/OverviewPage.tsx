import { useEffect, useState } from "react";
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import PageHeader from "../components/PageHeader";
import StatCard from "../components/StatCard";
import { ROOT_CAUSE_LABEL } from "../lib/badges";
import { api } from "../lib/api";
import { formatDuration, formatMoney } from "../lib/format";
import type { MetricsSummary } from "../lib/types";

const AT_RISK_COLOR = "#f59e0b";
const RECOVERED_COLOR = "#10b981";
const ESCALATED_COLOR = "#ef4444";
const IN_PROGRESS_COLOR = "#3b82f6";

export default function OverviewPage() {
  const [metrics, setMetrics] = useState<MetricsSummary | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    api
      .get<MetricsSummary>("/metrics/summary")
      .then((res) => setMetrics(res.data))
      .finally(() => setLoading(false));
  }, []);

  if (loading) {
    return <CenteredMessage text="Loading metrics..." />;
  }
  if (!metrics || metrics.totalFailures === 0) {
    return (
      <>
        <PageHeader title="Overview" subtitle="Revenue at risk vs. recovered, across the current batch" />
        <CenteredMessage text='No data yet - click "Reseed demo data" in the sidebar to load the synthetic batch.' />
      </>
    );
  }

  const funnelTotal = metrics.totalFailures || 1;

  return (
    <>
      <PageHeader title="Overview" subtitle="Revenue at risk vs. recovered, across the current batch" />
      <div className="space-y-6 p-8">
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <StatCard label="Revenue at risk" value={formatMoney(metrics.totalRevenueAtRiskPaise)} sublabel={`${metrics.totalFailures} failed payments`} />
          <StatCard
            label="Recovered"
            value={formatMoney(metrics.totalRecoveredPaise)}
            sublabel={`${metrics.recoveredCount} payments won back`}
            tone="positive"
          />
          <StatCard label="Recovery rate" value={`${metrics.recoveryRatePercent.toFixed(1)}%`} tone="positive" />
          <StatCard
            label="Avg. time to recovery"
            value={metrics.recoveredCount > 0 ? formatDuration(metrics.avgTimeToRecoveryMinutes) : "-"}
            sublabel={`${metrics.escalatedCount} escalated to human review`}
            tone={metrics.escalatedCount > 0 ? "warning" : "default"}
          />
        </div>

        {/* Recovery funnel */}
        <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          <h2 className="text-sm font-semibold text-slate-900">Recovery funnel</h2>
          <p className="mt-0.5 text-xs text-slate-500">Every detected failure ends up in exactly one bucket below.</p>
          <div className="mt-4 flex h-8 overflow-hidden rounded-lg">
            <FunnelSegment width={(metrics.recoveredCount / funnelTotal) * 100} color={RECOVERED_COLOR} />
            <FunnelSegment width={(metrics.inProgressCount / funnelTotal) * 100} color={IN_PROGRESS_COLOR} />
            <FunnelSegment width={(metrics.escalatedCount / funnelTotal) * 100} color={ESCALATED_COLOR} />
          </div>
          <div className="mt-3 flex flex-wrap gap-x-6 gap-y-2 text-xs">
            <Legend color={RECOVERED_COLOR} label={`Recovered (${metrics.recoveredCount})`} />
            <Legend color={IN_PROGRESS_COLOR} label={`In progress (${metrics.inProgressCount})`} />
            <Legend color={ESCALATED_COLOR} label={`Escalated / unrecovered (${metrics.escalatedCount})`} />
          </div>
        </div>

        <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
          {/* Trend */}
          <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">At risk vs. recovered, by day</h2>
            <div className="mt-4 h-64">
              <ResponsiveContainer width="100%" height="100%">
                <AreaChart data={metrics.trend} margin={{ left: -12, right: 8, top: 8 }}>
                  <defs>
                    <linearGradient id="atRisk" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0%" stopColor={AT_RISK_COLOR} stopOpacity={0.35} />
                      <stop offset="100%" stopColor={AT_RISK_COLOR} stopOpacity={0.02} />
                    </linearGradient>
                    <linearGradient id="recovered" x1="0" y1="0" x2="0" y2="1">
                      <stop offset="0%" stopColor={RECOVERED_COLOR} stopOpacity={0.4} />
                      <stop offset="100%" stopColor={RECOVERED_COLOR} stopOpacity={0.02} />
                    </linearGradient>
                  </defs>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" vertical={false} />
                  <XAxis dataKey="date" tick={{ fontSize: 11, fill: "#64748b" }} tickFormatter={(d) => d.slice(5)} axisLine={false} tickLine={false} />
                  <YAxis
                    tick={{ fontSize: 11, fill: "#64748b" }}
                    tickFormatter={(v) => `₹${Math.round(v / 100)}`}
                    axisLine={false}
                    tickLine={false}
                    width={56}
                  />
                  <Tooltip
                    formatter={(value) => formatMoney(Number(value))}
                    labelStyle={{ fontSize: 12 }}
                    contentStyle={{ fontSize: 12, borderRadius: 8, border: "1px solid #e2e8f0" }}
                  />
                  <Area type="monotone" dataKey="amountAtRiskPaise" name="At risk" stroke={AT_RISK_COLOR} fill="url(#atRisk)" strokeWidth={2} />
                  <Area type="monotone" dataKey="amountRecoveredPaise" name="Recovered" stroke={RECOVERED_COLOR} fill="url(#recovered)" strokeWidth={2} />
                </AreaChart>
              </ResponsiveContainer>
            </div>
          </div>

          {/* Root cause breakdown */}
          <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">Breakdown by root cause</h2>
            <div className="mt-4 h-64">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart
                  data={metrics.byRootCause.map((b) => ({ ...b, label: ROOT_CAUSE_LABEL[b.rootCause] }))}
                  margin={{ left: -12, right: 8, top: 8 }}
                >
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" vertical={false} />
                  <XAxis dataKey="label" tick={{ fontSize: 10, fill: "#64748b" }} axisLine={false} tickLine={false} interval={0} angle={-15} textAnchor="end" height={50} />
                  <YAxis tick={{ fontSize: 11, fill: "#64748b" }} tickFormatter={(v) => `₹${Math.round(v / 100)}`} axisLine={false} tickLine={false} width={56} />
                  <Tooltip
                    formatter={(value) => formatMoney(Number(value))}
                    contentStyle={{ fontSize: 12, borderRadius: 8, border: "1px solid #e2e8f0" }}
                  />
                  <Bar dataKey="amountAtRiskPaise" name="At risk" fill={AT_RISK_COLOR} radius={[4, 4, 0, 0]} />
                  <Bar dataKey="amountRecoveredPaise" name="Recovered" fill={RECOVERED_COLOR} radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </div>
        </div>
      </div>
    </>
  );
}

function FunnelSegment({ width, color }: { width: number; color: string }) {
  if (width <= 0) return null;
  return <div style={{ width: `${width}%`, backgroundColor: color }} className="h-full transition-all" />;
}

function Legend({ color, label }: { color: string; label: string }) {
  return (
    <div className="flex items-center gap-1.5">
      <span className="h-2 w-2 rounded-full" style={{ backgroundColor: color }} />
      <span className="text-slate-600">{label}</span>
    </div>
  );
}

function CenteredMessage({ text }: { text: string }) {
  return (
    <div className="flex h-[calc(100vh-4rem)] items-center justify-center px-8">
      <p className="text-sm text-slate-500">{text}</p>
    </div>
  );
}
