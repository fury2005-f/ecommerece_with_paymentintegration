import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import PageHeader from "../components/PageHeader";
import { RootCauseBadge, StatusBadge } from "../lib/badges";
import { api } from "../lib/api";
import { formatDateTime, formatMoney } from "../lib/format";
import type { FailureEventStatus, FailureResponse, RootCause } from "../lib/types";

const ROOT_CAUSES: RootCause[] = ["INSUFFICIENT_FUNDS", "BANK_DECLINED", "GATEWAY_TIMEOUT", "BAD_REQUEST", "RISK_BLOCK", "UNKNOWN"];
const STATUSES: FailureEventStatus[] = ["DETECTED", "IN_PROGRESS", "RECOVERED", "ESCALATED", "UNRECOVERABLE"];

export default function FailuresPage() {
  const [failures, setFailures] = useState<FailureResponse[]>([]);
  const [rootCause, setRootCause] = useState<string>("");
  const [status, setStatus] = useState<string>("");
  const [loading, setLoading] = useState(true);
  const navigate = useNavigate();

  useEffect(() => {
    setLoading(true);
    const params: Record<string, string> = {};
    if (rootCause) params.rootCause = rootCause;
    if (status) params.status = status;
    api
      .get<FailureResponse[]>("/failures", { params })
      .then((res) => setFailures(res.data))
      .finally(() => setLoading(false));
  }, [rootCause, status]);

  return (
    <>
      <PageHeader title="Failures" subtitle="Every detected revenue-at-risk event, with the classifier's verdict" />
      <div className="p-8">
        <div className="mb-4 flex flex-wrap gap-3">
          <Select value={rootCause} onChange={setRootCause} label="All root causes" options={ROOT_CAUSES} />
          <Select value={status} onChange={setStatus} label="All statuses" options={STATUSES} />
        </div>

        <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
          <table className="w-full text-sm">
            <thead className="border-b border-slate-200 bg-slate-50 text-left text-xs font-medium uppercase tracking-wide text-slate-500">
              <tr>
                <th className="px-4 py-3">Customer</th>
                <th className="px-4 py-3">Amount</th>
                <th className="px-4 py-3">Root cause</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">Retries</th>
                <th className="px-4 py-3">Detected</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {!loading && failures.length === 0 && (
                <tr>
                  <td colSpan={6} className="px-4 py-8 text-center text-sm text-slate-400">
                    No failures match these filters.
                  </td>
                </tr>
              )}
              {failures.map((f) => (
                <tr
                  key={f.failureEventId}
                  onClick={() => navigate(`/payments/${f.paymentId}`)}
                  className="cursor-pointer hover:bg-slate-50"
                >
                  <td className="px-4 py-3">
                    <div className="font-medium text-slate-900">{f.customerName ?? "-"}</div>
                    <div className="text-xs text-slate-400">{f.customerEmail}</div>
                  </td>
                  <td className="px-4 py-3 tabular-nums text-slate-700">{formatMoney(f.amount, f.currency)}</td>
                  <td className="px-4 py-3">
                    <RootCauseBadge value={f.rootCause} />
                  </td>
                  <td className="px-4 py-3">
                    <StatusBadge value={f.status} />
                  </td>
                  <td className="px-4 py-3 tabular-nums text-slate-500">
                    {f.retryCount}r / {f.linkResendCount}l
                  </td>
                  <td className="px-4 py-3 text-slate-500">{formatDateTime(f.detectedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </>
  );
}

function Select({
  value,
  onChange,
  label,
  options,
}: {
  value: string;
  onChange: (v: string) => void;
  label: string;
  options: string[];
}) {
  return (
    <select
      value={value}
      onChange={(e) => onChange(e.target.value)}
      className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm text-slate-700 focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500"
    >
      <option value="">{label}</option>
      {options.map((o) => (
        <option key={o} value={o}>
          {o.replaceAll("_", " ")}
        </option>
      ))}
    </select>
  );
}
