// TypeScript mirrors of the backend DTOs. Money arrives as JSON numbers (BigDecimal, scale 2),
// is only ever displayed or sent back, and never used for arithmetic beyond simple sums for charts.

export type Role = 'CUSTOMER' | 'ADMIN';
export type AccountType = 'SAVINGS' | 'CURRENT' | 'INTERNAL';
export type AccountStatus = 'ACTIVE' | 'FROZEN' | 'CLOSED';
export type TransactionType =
  | 'DEPOSIT' | 'WITHDRAWAL' | 'TRANSFER'
  | 'FD_OPEN' | 'FD_MATURITY_PAYOUT' | 'FD_PREMATURE_CLOSURE' | 'FD_RENEWAL'
  | 'LOAN_DISBURSAL' | 'LOAN_EMI';
export type TransactionStatus = 'COMPLETED' | 'PENDING_REVIEW' | 'REJECTED';
export type EntryDirection = 'DEBIT' | 'CREDIT';
export type PayoutMode = 'PAYOUT' | 'AUTO_RENEW';
export type FdStatus = 'ACTIVE' | 'MATURED' | 'RENEWED' | 'PREMATURELY_CLOSED';
export type LoanType = 'PERSONAL' | 'CAR' | 'HOME';
export type LoanStatus = 'APPLIED' | 'UNDER_REVIEW' | 'APPROVED' | 'REJECTED' | 'DISBURSED' | 'OVERDUE' | 'CLOSED';
export type RiskBand = 'EXCELLENT' | 'GOOD' | 'FAIR' | 'POOR';
export type EligibilityOutcome = 'AUTO_APPROVE' | 'MANUAL_REVIEW' | 'REJECT';
export type InstallmentStatus = 'PENDING' | 'PAID' | 'OVERDUE';

/** ISO-8601 instant, e.g. 2026-12-14T11:27:39Z */
export type Instant = string;
/** ISO-8601 date, e.g. 2026-12-14 */
export type IsoDate = string;

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface PageParams {
  page?: number;
  size?: number;
  sort?: string;
}

export interface FieldViolation {
  field: string;
  message: string;
}

export interface ApiErrorBody {
  timestamp: Instant;
  status: number;
  error: string;
  message: string;
  path: string;
  fieldErrors?: FieldViolation[];
}

// ---------- auth & user ----------

export interface User {
  id: number;
  fullName: string;
  email: string;
  phone: string;
  maskedPan: string;
  dateOfBirth: IsoDate;
  age: number;
  seniorCitizen: boolean;
  monthlyIncome: number;
  role: Role;
  memberSince: Instant;
}

export interface AuthResponse {
  tokenType: string;
  accessToken: string;
  accessTokenExpiresAt: Instant;
  refreshToken: string;
  refreshTokenExpiresAt: Instant;
  user: User;
}

export interface RegisterRequest {
  fullName: string;
  email: string;
  phone: string;
  pan: string;
  dateOfBirth: IsoDate;
  monthlyIncome: number;
  password: string;
}

// ---------- accounts & transactions ----------

export interface Account {
  id: number;
  accountNumber: string;
  type: AccountType;
  status: AccountStatus;
  balance: number;
  currency: string;
  openedAt: Instant;
}

export interface TransactionResult {
  reference: string;
  type: TransactionType;
  status: TransactionStatus;
  amount: number;
  currency: string;
  sourceAccountNumber: string | null;
  destinationAccountNumber: string | null;
  description: string | null;
  flaggedForReview: boolean;
  accountBalanceAfter: number | null;
  createdAt: Instant;
}

export interface StatementEntry {
  entryId: number;
  transactionReference: string;
  type: TransactionType;
  status: TransactionStatus;
  direction: EntryDirection;
  amount: number;
  balanceAfter: number;
  accountNumber: string;
  counterpartyAccountNumber: string | null;
  description: string | null;
  createdAt: Instant;
}

export interface HistoryFilters {
  accountId?: number;
  type?: TransactionType;
  from?: IsoDate;
  to?: IsoDate;
}

// ---------- credit ----------

export interface CreditScore {
  score: number;
  band: RiskBand;
  missedPayments: number;
  bureau: string;
  asOf: Instant;
}

// ---------- fixed deposits ----------

export interface FdRate {
  id: number;
  minTenureMonths: number;
  maxTenureMonths: number;
  annualRate: number;
  seniorCitizenRate: number;
}

export interface FdQuote {
  principal: number;
  tenureMonths: number;
  baseRate: number;
  seniorCitizenBonus: number;
  annualRate: number;
  startDate: IsoDate;
  maturityDate: IsoDate;
  maturityAmount: number;
  interestEarned: number;
}

export interface FixedDeposit {
  id: number;
  fdNumber: string;
  linkedAccountNumber: string;
  principal: number;
  annualRate: number;
  seniorCitizenBonus: boolean;
  tenureMonths: number;
  payoutMode: PayoutMode;
  startDate: IsoDate;
  maturityDate: IsoDate;
  maturityAmount: number;
  interestAtMaturity: number;
  status: FdStatus;
  closedOn: IsoDate | null;
  interestPaid: number | null;
  amountPaid: number | null;
  renewedFromFdNumber: string | null;
}

export interface OpenFdRequest {
  sourceAccountId: number;
  amount: number;
  tenureMonths: number;
  payoutMode: PayoutMode;
}

export interface PrematureWithdrawalQuote {
  fdNumber: string;
  principal: number;
  bookedRate: number;
  effectiveRate: number;
  startDate: IsoDate;
  withdrawalDate: IsoDate;
  daysHeld: number;
  interest: number;
  payoutAmount: number;
  interestAtMaturity: number;
}

// ---------- loans ----------

export interface LoanProduct {
  loanType: LoanType;
  baseRate: number;
  minAmount: number;
  maxAmount: number;
  minTenureMonths: number;
  maxTenureMonths: number;
}

export interface Installment {
  number: number;
  dueDate: IsoDate;
  emi: number;
  principal: number;
  interest: number;
  closingBalance: number;
  status: InstallmentStatus | null;
  lateFee: number | null;
  paidOn: IsoDate | null;
}

export interface LoanPreview {
  loanType: LoanType;
  amount: number;
  tenureMonths: number;
  creditScore: number;
  riskBand: RiskBand;
  expectedOutcome: EligibilityOutcome;
  reasons: string[];
  baseRate: number;
  annualRate: number | null;
  emi: number | null;
  existingEmis: number;
  foir: number | null;
  maxEligibleAmount: number;
  totalInterest: number | null;
  totalPayable: number | null;
  schedule: Installment[];
}

export interface LoanApplicationRequest {
  loanType: LoanType;
  amount: number;
  tenureMonths: number;
  disbursementAccountId: number;
}

export interface Loan {
  id: number;
  loanNumber: string;
  loanType: LoanType;
  principal: number;
  tenureMonths: number;
  annualRate: number | null;
  emi: number | null;
  creditScore: number;
  riskBand: RiskBand;
  foir: number | null;
  status: LoanStatus;
  decisionReason: string | null;
  reviewRemarks: string | null;
  disbursementAccountNumber: string;
  outstandingPrincipal: number;
  appliedAt: Instant;
  decidedAt: Instant | null;
  disbursedOn: IsoDate | null;
  closedOn: IsoDate | null;
}

export interface LoanSchedule {
  loanNumber: string;
  status: LoanStatus;
  projected: boolean;
  principal: number;
  annualRate: number;
  emi: number;
  totalInterest: number;
  totalPayable: number;
  installments: Installment[];
}

// ---------- audit & admin ----------

export interface AuditEntry {
  id: number;
  occurredAt: Instant;
  actorId: number | null;
  actorEmail: string | null;
  action: string;
  entityType: string;
  entityId: string | null;
  amount: number | null;
  ipAddress: string | null;
  userAgent: string | null;
  details: string | null;
}

export interface AdminUser {
  id: number;
  fullName: string;
  email: string;
  phone: string;
  maskedPan: string;
  role: Role;
  enabled: boolean;
  seniorCitizen: boolean;
  monthlyIncome: number;
  memberSince: Instant;
}

export interface AdminAccount {
  id: number;
  accountNumber: string;
  type: AccountType;
  status: AccountStatus;
  balance: number;
  currency: string;
  openedAt: Instant;
  ownerId: number | null;
  ownerName: string | null;
  ownerEmail: string | null;
}

export interface AdminUserDetail {
  user: AdminUser;
  accounts: AdminAccount[];
  activeFixedDeposits: number;
  runningLoans: number;
}

export interface AdminStats {
  generatedAt: Instant;
  businessDate: IsoDate;
  customers: { total: number; disabled: number; seniorCitizens: number; registeredToday: number };
  accounts: { total: number; active: number; frozen: number; closed: number; totalCustomerBalance: number };
  today: { transactions: number; deposits: number; withdrawals: number; transfers: number };
  pendingReviews: { transfers: number; transferAmount: number; loans: number };
  fixedDeposits: { active: number; principal: number; interestPaidToDate: number };
  loans: {
    countByStatus: Partial<Record<LoanStatus, number>>;
    outstandingPrincipal: number;
    interestEarned: number;
    feesEarned: number;
  };
}

export interface FdJobResult {
  businessDate: IsoDate;
  paidOut: number;
  renewed: number;
  failed: number;
}

export interface EmiJobResult {
  businessDate: IsoDate;
  loansProcessed: number;
  installmentsPaid: number;
  installmentsMissed: number;
  loansClosed: number;
  failed: number;
}
