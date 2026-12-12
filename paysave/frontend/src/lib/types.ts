export type RootCause =
  | "INSUFFICIENT_FUNDS"
  | "BANK_DECLINED"
  | "GATEWAY_TIMEOUT"
  | "BAD_REQUEST"
  | "RISK_BLOCK"
  | "UNKNOWN";

export type FailureEventStatus =
  | "DETECTED"
  | "IN_PROGRESS"
  | "RECOVERED"
  | "ESCALATED"
  | "UNRECOVERABLE";

export type ActionType =
  | "AUTO_RETRY"
  | "PAYMENT_LINK_RESEND"
  | "ALT_METHOD_NUDGE"
  | "ESCALATE_HUMAN";

export type ActionOutcome = "SCHEDULED" | "SUCCESS" | "FAILED" | "SKIPPED";
export type PaymentStatus = "SUCCESS" | "FAILED" | "PENDING";
export type Actor = "AGENT" | "HUMAN";
export type AuditPhase = "INTENT" | "OUTCOME";

export interface Payment {
  id: string;
  orderId: string;
  razorpayPaymentId: string | null;
  customerId: string;
  customerName: string | null;
  customerEmail: string | null;
  customerPhone: string | null;
  amount: number;
  currency: string;
  status: PaymentStatus;
  razorpayErrorCode: string | null;
  razorpayErrorReason: string | null;
  razorpayErrorDescription: string | null;
  source: string | null;
  createdAt: string;
  updatedAt: string;
  recovered: boolean;
  recoveredAmount: number | null;
  recoveredAt: string | null;
}

export interface FailureEvent {
  id: string;
  paymentId: string;
  detectedAt: string;
  rootCause: RootCause;
  confidence: number;
  reasoning: string;
  status: FailureEventStatus;
  retryCount: number;
  linkResendCount: number;
  altMethodNudgeSent: boolean;
  lastLinkResendAt: string | null;
  lastActionAt: string | null;
  escalationDeadline: string | null;
  recoveredAt: string | null;
  amountRecovered: number | null;
  unrecoveredReason: string | null;
}

export interface RecoveryAction {
  id: string;
  failureEventId: string;
  paymentId: string;
  actionType: ActionType;
  attemptNumber: number;
  scheduledAt: string;
  executedAt: string | null;
  outcome: ActionOutcome;
  stoppingRuleTriggered: string | null;
  paymentLinkUrl: string | null;
  paymentLinkId: string | null;
  razorpayOrderId: string | null;
  notes: string | null;
}

export interface AuditLog {
  id: string;
  entityType: string;
  entityId: string;
  paymentId: string;
  correlationId: string | null;
  phase: AuditPhase;
  actor: Actor;
  intent: string;
  decisionReasoning: string;
  timestamp: string;
  result: string | null;
}

export interface FailureResponse {
  failureEventId: string;
  paymentId: string;
  customerName: string | null;
  customerEmail: string | null;
  amount: number;
  currency: string;
  rootCause: RootCause;
  confidence: number;
  reasoning: string;
  status: FailureEventStatus;
  retryCount: number;
  linkResendCount: number;
  detectedAt: string;
  recoveredAt: string | null;
  amountRecovered: number | null;
  unrecoveredReason: string | null;
}

export interface RootCauseBreakdown {
  rootCause: RootCause;
  count: number;
  amountAtRiskPaise: number;
  amountRecoveredPaise: number;
  recoveryRatePercent: number;
}

export interface DailyTrendPoint {
  date: string;
  amountAtRiskPaise: number;
  amountRecoveredPaise: number;
}

export interface MetricsSummary {
  totalRevenueAtRiskPaise: number;
  totalRecoveredPaise: number;
  recoveryRatePercent: number;
  totalFailures: number;
  recoveredCount: number;
  escalatedCount: number;
  inProgressCount: number;
  avgTimeToRecoveryMinutes: number;
  byRootCause: RootCauseBreakdown[];
  trend: DailyTrendPoint[];
}

export interface PaymentTimelineResponse {
  payment: Payment;
  failureEvent: FailureEvent | null;
  recoveryActions: RecoveryAction[];
  auditLog: AuditLog[];
}

export interface SeedSummary {
  totalPayments: number;
  failedPayments: number;
  successPayments: number;
  pendingPayments: number;
  recovered: number;
  escalated: number;
  stillInProgress: number;
}
