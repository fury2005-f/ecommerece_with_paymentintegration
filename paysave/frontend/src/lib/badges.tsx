import type React from "react";
import type { FailureEventStatus, RootCause } from "./types";

export const ROOT_CAUSE_LABEL: Record<RootCause, string> = {
  INSUFFICIENT_FUNDS: "Insufficient funds",
  BANK_DECLINED: "Bank declined",
  GATEWAY_TIMEOUT: "Gateway timeout",
  BAD_REQUEST: "Invalid details",
  RISK_BLOCK: "Risk block",
  UNKNOWN: "Unclassified",
};

export const ROOT_CAUSE_COLOR: Record<RootCause, string> = {
  INSUFFICIENT_FUNDS: "bg-amber-50 text-amber-700 ring-amber-600/20",
  BANK_DECLINED: "bg-orange-50 text-orange-700 ring-orange-600/20",
  GATEWAY_TIMEOUT: "bg-sky-50 text-sky-700 ring-sky-600/20",
  BAD_REQUEST: "bg-violet-50 text-violet-700 ring-violet-600/20",
  RISK_BLOCK: "bg-rose-50 text-rose-700 ring-rose-600/20",
  UNKNOWN: "bg-slate-100 text-slate-600 ring-slate-500/20",
};

export const STATUS_LABEL: Record<FailureEventStatus, string> = {
  DETECTED: "Detected",
  IN_PROGRESS: "In progress",
  RECOVERED: "Recovered",
  ESCALATED: "Escalated",
  UNRECOVERABLE: "Unrecoverable",
};

export const STATUS_COLOR: Record<FailureEventStatus, string> = {
  DETECTED: "bg-slate-100 text-slate-600 ring-slate-500/20",
  IN_PROGRESS: "bg-blue-50 text-blue-700 ring-blue-600/20",
  RECOVERED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  ESCALATED: "bg-red-50 text-red-700 ring-red-600/20",
  UNRECOVERABLE: "bg-red-100 text-red-800 ring-red-600/30",
};

function Badge({ className, children }: { className: string; children: React.ReactNode }) {
  return (
    <span
      className={`inline-flex items-center gap-1 whitespace-nowrap rounded-full px-2.5 py-0.5 text-xs font-medium ring-1 ring-inset ${className}`}
    >
      {children}
    </span>
  );
}

export function RootCauseBadge({ value }: { value: RootCause }) {
  return <Badge className={ROOT_CAUSE_COLOR[value]}>{ROOT_CAUSE_LABEL[value]}</Badge>;
}

export function StatusBadge({ value }: { value: FailureEventStatus }) {
  return <Badge className={STATUS_COLOR[value]}>{STATUS_LABEL[value]}</Badge>;
}
