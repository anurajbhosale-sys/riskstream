export type Outcome = "APPROVE" | "REVIEW" | "DECLINE";
export type CaseStatus = "OPEN" | "INVESTIGATING" | "AWAITING_REVIEW" | "APPROVED" | "REJECTED";
export type Recommendation = "APPROVE" | "REJECT" | "ESCALATE";

export interface TriggeredRule { code: string; weight: number; detail: string }

export interface Decision {
  transactionId: string;
  accountId: string;
  outcome: Outcome;
  score: number;
  reasonCodes: string[];
  triggeredRules: TriggeredRule[];
  rulesetVersion: number;
  features: Record<string, number>;
  degraded: boolean;
  amountMinor: number;
  currency: string;
  merchantName: string | null;
  merchantCategory: string;
  country: string;
  occurredAt: string;
  receivedAt: string;
  decidedAt: string;
  latencyMillis: number;
}

export interface CaseRecord {
  id: string;
  transactionId: string;
  accountId: string;
  outcome: Outcome;
  score: number;
  reasonCodes: string[];
  triggeredRules: TriggeredRule[];
  features: Record<string, number>;
  rulesetVersion: number;
  degraded: boolean;
  amountMinor: number;
  currency: string;
  merchantName: string | null;
  merchantCategory: string;
  country: string;
  deviceId: string;
  description: string | null;
  occurredAt: string;
  openedAt: string;
  status: CaseStatus;
  decidedBy: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
}

export interface CaseSummary {
  caseRecord: CaseRecord;
  aiRecommendation: Recommendation | null;
  aiConfidence: number | null;
  aiStatus: "COMPLETED" | "FALLBACK" | null;
  injectionSuspected: boolean | null;
}

export interface EvidenceItem {
  id: string;
  type: "TRANSACTION" | "RULE" | "SIMILAR_CASE";
  title: string;
  facts: Record<string, unknown>;
  untrustedText: string | null;
}

export interface Investigation {
  id: string;
  provider: string;
  model: string;
  status: "COMPLETED" | "FALLBACK";
  summary: string;
  recommendation: Recommendation;
  confidence: number;
  evidenceIds: string[];
  evidencePack: EvidenceItem[];
  fallbackReason: string | null;
  injectionSuspected: boolean;
  latencyMs: number;
  createdAt: string;
}

export interface AuditEntry { id: number; at: string; actor: string; action: string; details: string; hash: string }

export interface CaseDetail { caseRecord: CaseRecord; investigation: Investigation | null; audit: AuditEntry[] }

export interface ShadowDifference {
  transactionId: string;
  accountId: string;
  amountMinor: number;
  liveOutcome: Outcome;
  liveScore: number;
  shadowOutcome: Outcome;
  shadowScore: number;
  liveReasons: string[];
  shadowReasons: string[];
  decidedAt: string;
}

export interface ShadowReport {
  candidateVersion: number;
  liveVersion: number;
  compared: number;
  agreed: number;
  agreementRate: number;
  escalated: number;
  relaxed: number;
  matrix: Record<Outcome, Record<Outcome, number>>;
  reasonCounts: Record<string, [number, number]>;
  recentDifferences: ShadowDifference[];
}

export interface StoredRuleset {
  ruleset: { version: number; name: string; reviewThreshold: number; declineThreshold: number; rules: { code: string }[] };
  status: "DRAFT" | "ACTIVE" | "SHADOW" | "RETIRED";
  createdBy: string;
  notes: string | null;
}

export interface Session { accessToken: string; username: string; roles: string[] }
