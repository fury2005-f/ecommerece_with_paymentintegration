import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import { RootCauseBadge } from "../lib/badges";
import { api } from "../lib/api";
import { formatDateTime, formatMoney } from "../lib/format";
import type { FailureEvent, Payment } from "../lib/types";

export default function ReviewQueuePage() {
  const [queue, setQueue] = useState<FailureEvent[]>([]);
  const [payments, setPayments] = useState<Record<string, Payment>>({});
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [note, setNote] = useState<Record<string, string>>({});
  const navigate = useNavigate();

  async function load() {
    setLoading(true);
    const [queueRes, paymentsRes] = await Promise.all([
      api.get<FailureEvent[]>("/recovery/queue"),
      api.get<Payment[]>("/payments"),
    ]);
    setQueue(queueRes.data);
    setPayments(Object.fromEntries(paymentsRes.data.map((p) => [p.id, p])));
    setLoading(false);
  }

  useEffect(() => {
    load();
  }, []);

  async function decide(failureId: string, approve: boolean) {
    setBusyId(failureId);
    try {
      await api.post(`/recovery/${failureId}/override`, { approve, note: note[failureId] ?? "" });
      await load();
    } finally {
      setBusyId(null);
    }
  }

  return (
    <>
      <PageHeader title="Human review queue" subtitle="Risk-flagged or retries-exhausted cases, waiting on a human decision" />
      <div className="p-8">
        {!loading && queue.length === 0 && (
          <div className="rounded-2xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-400">
            Nothing waiting on human review right now.
          </div>
        )}

        <div className="space-y-4">
          {queue.map((event) => {
            const payment = payments[event.paymentId];
            return (
              <div key={event.id} className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <button
                      onClick={() => navigate(`/payments/${event.paymentId}`)}
                      className="font-medium text-slate-900 hover:text-indigo-600 hover:underline"
                    >
                      {payment?.customerName ?? event.paymentId}
                    </button>
                    <div className="text-xs text-slate-400">{payment?.customerEmail}</div>
                  </div>
                  <div className="flex items-center gap-2">
                    <RootCauseBadge value={event.rootCause} />
                    {payment && <span className="text-sm font-medium tabular-nums text-slate-700">{formatMoney(payment.amount, payment.currency)}</span>}
                  </div>
                </div>

                <p className="mt-3 rounded-lg bg-slate-50 px-3 py-2 text-xs text-slate-600">
                  <span className="font-medium text-slate-500">Escalation reason: </span>
                  {event.unrecoveredReason ?? event.reasoning}
                </p>
                <p className="mt-1 text-xs text-slate-400">Detected {formatDateTime(event.detectedAt)}</p>

                <div className="mt-4 flex flex-wrap items-center gap-2">
                  <input
                    value={note[event.id] ?? ""}
                    onChange={(e) => setNote((n) => ({ ...n, [event.id]: e.target.value }))}
                    placeholder="Note (e.g. confirmed offline payment, or reason for closing)"
                    className="min-w-[240px] flex-1 rounded-lg border border-slate-300 px-3 py-1.5 text-sm focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500"
                  />
                  <button
                    onClick={() => decide(event.id, true)}
                    disabled={busyId === event.id}
                    className="rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-medium text-white hover:bg-emerald-500 disabled:opacity-50"
                  >
                    Approve - mark recovered
                  </button>
                  <button
                    onClick={() => decide(event.id, false)}
                    disabled={busyId === event.id}
                    className="rounded-lg border border-red-200 bg-red-50 px-3 py-1.5 text-xs font-medium text-red-700 hover:bg-red-100 disabled:opacity-50"
                  >
                    Reject - close unrecoverable
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </>
  );
}
