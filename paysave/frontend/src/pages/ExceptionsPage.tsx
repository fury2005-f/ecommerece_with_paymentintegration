import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import { RootCauseBadge, StatusBadge } from "../lib/badges";
import { api } from "../lib/api";
import { formatDateTime, formatMoney } from "../lib/format";
import type { FailureResponse } from "../lib/types";

export default function ExceptionsPage() {
  const [exceptions, setExceptions] = useState<FailureResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();

  useEffect(() => {
    api
      .get<FailureResponse[]>("/failures/exceptions")
      .then((res) => setExceptions(res.data))
      .finally(() => setLoading(false));
  }, []);

  const totalUnrecovered = exceptions.reduce((sum, e) => sum + e.amount, 0);

  return (
    <>
      <PageHeader
        title="Exceptions"
        subtitle="The honest list: payments that were escalated or could not be recovered - and why"
      />
      <div className="p-8">
        {!loading && exceptions.length > 0 && (
          <div className="mb-4 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800">
            <strong>{exceptions.length}</strong> unrecovered payment{exceptions.length === 1 ? "" : "s"} totalling{" "}
            <strong>{formatMoney(totalUnrecovered)}</strong> - each one below hit a named stopping rule rather than
            being silently dropped.
          </div>
        )}

        <div className="space-y-3">
          {!loading && exceptions.length === 0 && (
            <div className="rounded-2xl border border-slate-200 bg-white p-8 text-center text-sm text-slate-400">
              No exceptions right now - nothing has been escalated or given up on.
            </div>
          )}
          {exceptions.map((e) => (
            <div
              key={e.failureEventId}
              onClick={() => navigate(`/payments/${e.paymentId}`)}
              className="cursor-pointer rounded-2xl border border-slate-200 bg-white p-4 shadow-sm hover:border-slate-300"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <div className="font-medium text-slate-900">{e.customerName ?? "Unknown customer"}</div>
                  <div className="text-xs text-slate-400">{e.customerEmail}</div>
                </div>
                <div className="flex items-center gap-2">
                  <RootCauseBadge value={e.rootCause} />
                  <StatusBadge value={e.status} />
                </div>
              </div>
              <div className="mt-3 flex items-center justify-between text-sm">
                <span className="font-medium tabular-nums text-slate-700">{formatMoney(e.amount, e.currency)}</span>
                <span className="text-xs text-slate-400">Detected {formatDateTime(e.detectedAt)}</span>
              </div>
              {e.unrecoveredReason && (
                <p className="mt-2 rounded-lg bg-slate-50 px-3 py-2 text-xs text-slate-600">
                  <span className="font-medium text-slate-500">Why: </span>
                  {e.unrecoveredReason}
                </p>
              )}
            </div>
          ))}
        </div>
      </div>
    </>
  );
}
