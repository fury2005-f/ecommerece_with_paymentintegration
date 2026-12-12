import type React from "react";
import { useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import { RootCauseBadge, StatusBadge } from "../lib/badges";
import { api } from "../lib/api";
import { formatDateTime, formatMoney } from "../lib/format";
import type { PaymentTimelineResponse } from "../lib/types";

export default function PaymentTimelinePage() {
  const { paymentId } = useParams<{ paymentId: string }>();
  const [data, setData] = useState<PaymentTimelineResponse | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (!paymentId) return;
    setLoading(true);
    api
      .get<PaymentTimelineResponse>(`/payments/${paymentId}/timeline`)
      .then((res) => setData(res.data))
      .finally(() => setLoading(false));
  }, [paymentId]);

  if (loading) {
    return (
      <>
        <PageHeader title="Payment timeline" />
        <div className="p-8 text-sm text-slate-400">Loading...</div>
      </>
    );
  }
  if (!data) {
    return (
      <>
        <PageHeader title="Payment timeline" />
        <div className="p-8 text-sm text-slate-400">Payment not found.</div>
      </>
    );
  }

  const { payment, failureEvent, recoveryActions, auditLog } = data;

  return (
    <>
      <PageHeader
        title={payment.customerName ?? "Payment"}
        subtitle={`${payment.customerEmail ?? ""} ${payment.customerPhone ?? ""}`.trim()}
      />
      <div className="grid grid-cols-1 gap-6 p-8 lg:grid-cols-3">
        {/* Left: summary cards */}
        <div className="space-y-4 lg:col-span-1">
          <Card title="Payment">
            <Row label="Amount" value={formatMoney(payment.amount, payment.currency)} />
            <Row label="Status" value={payment.status} />
            <Row label="Order ID" value={payment.orderId} mono />
            <Row label="Error code" value={payment.razorpayErrorCode ?? "-"} mono />
            <Row label="Error reason" value={payment.razorpayErrorReason ?? "-"} mono />
            <Row label="Source" value={payment.source ?? "-"} />
            <Row label="Created" value={formatDateTime(payment.createdAt)} />
            {payment.recovered && <Row label="Recovered amount" value={formatMoney(payment.recoveredAmount ?? 0)} />}
          </Card>

          {failureEvent && (
            <Card title="Diagnosis">
              <div className="mb-2 flex items-center gap-2">
                <RootCauseBadge value={failureEvent.rootCause} />
                <StatusBadge value={failureEvent.status} />
              </div>
              <p className="text-xs leading-relaxed text-slate-600">{failureEvent.reasoning}</p>
              <Row label="Confidence" value={`${Math.round(failureEvent.confidence * 100)}%`} />
              <Row label="Retries used" value={`${failureEvent.retryCount} / stopping rule caps at 2`} />
              <Row label="Link resends" value={`${failureEvent.linkResendCount} / stopping rule caps at 1 per 24h`} />
              <Row label="Detected" value={formatDateTime(failureEvent.detectedAt)} />
              {failureEvent.recoveredAt && <Row label="Recovered" value={formatDateTime(failureEvent.recoveredAt)} />}
              {failureEvent.unrecoveredReason && (
                <p className="mt-2 rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800">{failureEvent.unrecoveredReason}</p>
              )}
            </Card>
          )}

          {recoveryActions.length > 0 && (
            <Card title="Recovery actions">
              <div className="space-y-2">
                {recoveryActions.map((a) => (
                  <div key={a.id} className="rounded-lg border border-slate-100 bg-slate-50 px-3 py-2 text-xs">
                    <div className="flex items-center justify-between">
                      <span className="font-medium text-slate-800">{a.actionType.replaceAll("_", " ")}</span>
                      <OutcomeTag outcome={a.outcome} />
                    </div>
                    <div className="mt-0.5 text-slate-400">
                      attempt {a.attemptNumber} - {formatDateTime(a.executedAt ?? a.scheduledAt)}
                    </div>
                    {a.paymentLinkUrl && (
                      <a href={a.paymentLinkUrl} target="_blank" rel="noreferrer" className="mt-1 block truncate text-indigo-600 hover:underline">
                        {a.paymentLinkUrl}
                      </a>
                    )}
                    {a.stoppingRuleTriggered && (
                      <div className="mt-1 text-red-600">stopping rule: {a.stoppingRuleTriggered}</div>
                    )}
                  </div>
                ))}
              </div>
            </Card>
          )}
        </div>

        {/* Right: audit trail timeline - the best demo screen */}
        <div className="lg:col-span-2">
          <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
            <h2 className="text-sm font-semibold text-slate-900">Audit trail</h2>
            <p className="mt-0.5 text-xs text-slate-500">
              Detection → diagnosis → each recovery attempt → outcome. Every action is logged BEFORE it executes
              (intent) and AFTER (result).
            </p>
            <ol className="mt-5 space-y-0">
              {auditLog.map((entry, i) => (
                <li key={entry.id} className="relative flex gap-4 pb-6 last:pb-0">
                  {i !== auditLog.length - 1 && (
                    <span className="absolute left-[7px] top-4 h-full w-px bg-slate-200" aria-hidden />
                  )}
                  <span
                    className={`relative z-10 mt-1 h-3.5 w-3.5 shrink-0 rounded-full ring-4 ring-white ${
                      entry.phase === "INTENT" ? "bg-slate-300" : entry.result?.toLowerCase().includes("fail") ? "bg-red-500" : "bg-emerald-500"
                    }`}
                  />
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span
                        className={`rounded px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wide ${
                          entry.phase === "INTENT" ? "bg-slate-100 text-slate-500" : "bg-indigo-50 text-indigo-600"
                        }`}
                      >
                        {entry.phase}
                      </span>
                      <span className="text-[10px] font-medium uppercase tracking-wide text-slate-400">{entry.actor}</span>
                      <span className="text-xs text-slate-400">{formatDateTime(entry.timestamp)}</span>
                    </div>
                    <p className="mt-1 text-sm font-medium text-slate-800">{entry.intent}</p>
                    <p className="mt-0.5 text-xs leading-relaxed text-slate-500">{entry.decisionReasoning}</p>
                    {entry.result && <p className="mt-1 text-xs font-medium text-slate-700">{entry.result}</p>}
                  </div>
                </li>
              ))}
              {auditLog.length === 0 && <p className="text-sm text-slate-400">No audit entries yet.</p>}
            </ol>
          </div>
        </div>
      </div>
    </>
  );
}

function Card({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
      <h2 className="mb-3 text-sm font-semibold text-slate-900">{title}</h2>
      <div className="space-y-1.5">{children}</div>
    </div>
  );
}

function Row({ label, value, mono }: { label: string; value: string; mono?: boolean }) {
  return (
    <div className="flex items-center justify-between gap-3 text-xs">
      <span className="text-slate-400">{label}</span>
      <span className={`truncate text-right text-slate-700 ${mono ? "font-mono" : ""}`}>{value}</span>
    </div>
  );
}

function OutcomeTag({ outcome }: { outcome: string }) {
  const color =
    outcome === "SUCCESS"
      ? "text-emerald-600"
      : outcome === "FAILED"
        ? "text-red-600"
        : outcome === "SKIPPED"
          ? "text-slate-400"
          : "text-blue-600";
  return <span className={`text-[10px] font-semibold uppercase ${color}`}>{outcome}</span>;
}
