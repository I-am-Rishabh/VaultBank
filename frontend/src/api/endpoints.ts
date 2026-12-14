import { api } from './client';
import type {
  Account, AccountStatus, AccountType, AdminAccount, AdminStats, AdminUser, AdminUserDetail, AuditEntry,
  AuthResponse, CreditScore, EmiJobResult, FdJobResult, FdQuote, FdRate, FdStatus, FixedDeposit, HistoryFilters,
  IsoDate, Loan, LoanApplicationRequest, LoanPreview, LoanProduct, LoanSchedule, LoanStatus, LoanType,
  OpenFdRequest, Page, PageParams, PrematureWithdrawalQuote, RegisterRequest, Role, StatementEntry,
  TransactionResult, User,
} from './types';

/** Header names shared with the backend's TransactionController. */
const IDEMPOTENCY_KEY = 'Idempotency-Key';

/** Drops undefined/empty values so they are not sent as "?type=" */
function params(values: object): Record<string, string | number | boolean> {
  return Object.fromEntries(
    Object.entries(values).filter(([, v]) => v !== undefined && v !== null && v !== ''),
  ) as Record<string, string | number | boolean>;
}

async function post<T>(url: string, body?: unknown, idempotencyKey?: string): Promise<T> {
  const headers = idempotencyKey ? { [IDEMPOTENCY_KEY]: idempotencyKey } : undefined;
  const { data } = await api.post<T>(url, body, { headers });
  return data;
}

async function get<T>(url: string, query: object = {}): Promise<T> {
  const { data } = await api.get<T>(url, { params: params(query) });
  return data;
}

// ---------- auth ----------

export const authApi = {
  login: (email: string, password: string) =>
    api.post<AuthResponse>('/auth/login', { email, password }, { skipAuthRefresh: true }).then((r) => r.data),
  register: (request: RegisterRequest) =>
    api.post<AuthResponse>('/auth/register', request, { skipAuthRefresh: true }).then((r) => r.data),
  logout: (refreshToken: string) =>
    api.post<void>('/auth/logout', { refreshToken }, { skipAuthRefresh: true }).then(() => undefined),
  me: () => get<User>('/users/me'),
  myActivity: (page: PageParams) => get<Page<AuditEntry>>('/users/me/activity', page),
};

// ---------- accounts & money ----------

export const accountsApi = {
  list: () => get<Page<Account>>('/accounts', { size: 50 }).then((p) => p.content),
  open: (type: Exclude<AccountType, 'INTERNAL'>) => post<Account>('/accounts', { type }),
};

export const transactionsApi = {
  deposit: (accountId: number, amount: number, description: string | undefined, key: string) =>
    post<TransactionResult>('/transactions/deposit', { accountId, amount, description }, key),
  withdraw: (accountId: number, amount: number, description: string | undefined, key: string) =>
    post<TransactionResult>('/transactions/withdraw', { accountId, amount, description }, key),
  transfer: (fromAccountId: number, toAccountNumber: string, amount: number, description: string | undefined,
             key: string) =>
    post<TransactionResult>('/transactions/transfer', { fromAccountId, toAccountNumber, amount, description }, key),
  history: (filters: HistoryFilters, page: PageParams) =>
    get<Page<StatementEntry>>('/transactions', { ...filters, ...page }),
};

export const creditApi = {
  score: () => get<CreditScore>('/credit/score'),
};

// ---------- fixed deposits ----------

export const fdApi = {
  rates: () => get<FdRate[]>('/fds/rates'),
  quote: (amount: number, tenureMonths: number) => get<FdQuote>('/fds/quote', { amount, tenureMonths }),
  open: (request: OpenFdRequest, key: string) => post<FixedDeposit>('/fds', request, key),
  list: (status: FdStatus | undefined, page: PageParams) => get<Page<FixedDeposit>>('/fds', { status, ...page }),
  withdrawalQuote: (id: number) => get<PrematureWithdrawalQuote>(`/fds/${id}/withdrawal-quote`),
  withdraw: (id: number, key: string) => post<FixedDeposit>(`/fds/${id}/withdraw`, undefined, key),
};

// ---------- loans ----------

export const loanApi = {
  products: () => get<LoanProduct[]>('/loans/products'),
  preview: (loanType: LoanType, amount: number, tenureMonths: number) =>
    get<LoanPreview>('/loans/preview', { loanType, amount, tenureMonths }),
  apply: (request: LoanApplicationRequest, key: string) => post<Loan>('/loans', request, key),
  list: (status: LoanStatus | undefined, page: PageParams) => get<Page<Loan>>('/loans', { status, ...page }),
  get: (id: number) => get<Loan>(`/loans/${id}`),
  schedule: (id: number) => get<LoanSchedule>(`/loans/${id}/schedule`),
  accept: (id: number, key: string) => post<Loan>(`/loans/${id}/accept`, undefined, key),
};

// ---------- admin ----------

const remarks = (text: string) => ({ remarks: text });

export const adminApi = {
  stats: () => get<AdminStats>('/admin/stats'),
  users: (q: string | undefined, role: Role | undefined, enabled: boolean | undefined, page: PageParams) =>
    get<Page<AdminUser>>('/admin/users', { q, role, enabled, ...page }),
  user: (id: number) => get<AdminUserDetail>(`/admin/users/${id}`),
  disableUser: (id: number, reason: string) => post<AdminUser>(`/admin/users/${id}/disable`, remarks(reason)),
  enableUser: (id: number, reason: string) => post<AdminUser>(`/admin/users/${id}/enable`, remarks(reason)),

  accounts: (q: string | undefined, status: AccountStatus | undefined, type: AccountType | undefined,
             page: PageParams) => get<Page<AdminAccount>>('/admin/accounts', { q, status, type, ...page }),
  freeze: (id: number, reason: string) => post<AdminAccount>(`/admin/accounts/${id}/freeze`, remarks(reason)),
  unfreeze: (id: number, reason: string) => post<AdminAccount>(`/admin/accounts/${id}/unfreeze`, remarks(reason)),

  pendingTransfers: (page: PageParams) => get<Page<TransactionResult>>('/admin/transfers/pending', page),
  approveTransfer: (ref: string, reason: string) =>
    post<TransactionResult>(`/admin/transfers/${ref}/approve`, remarks(reason)),
  rejectTransfer: (ref: string, reason: string) =>
    post<TransactionResult>(`/admin/transfers/${ref}/reject`, remarks(reason)),

  loans: (status: LoanStatus, page: PageParams) => get<Page<Loan>>('/admin/loans', { status, ...page }),
  approveLoan: (id: number, reason: string) => post<Loan>(`/admin/loans/${id}/approve`, remarks(reason)),
  rejectLoan: (id: number, reason: string) => post<Loan>(`/admin/loans/${id}/reject`, remarks(reason)),

  updateFdRate: (slabId: number, annualRate: number) =>
    api.put<FdRate>(`/admin/fds/rates/${slabId}`, { annualRate }).then((r) => r.data),
  updateLoanRate: (loanType: LoanType, baseRate: number) =>
    api.put<LoanProduct>(`/admin/loans/products/${loanType}`, { baseRate }).then((r) => r.data),

  runFdMaturity: (asOf?: IsoDate) =>
    api.post<FdJobResult>('/admin/fds/maturity-run', undefined, { params: params({ asOf }) }).then((r) => r.data),
  runEmis: (asOf?: IsoDate) =>
    api.post<EmiJobResult>('/admin/loans/emi-run', undefined, { params: params({ asOf }) }).then((r) => r.data),

  audit: (filters: { actorId?: number; action?: string; entityType?: string; entityId?: string; from?: IsoDate;
                     to?: IsoDate }, page: PageParams) => get<Page<AuditEntry>>('/admin/audit-logs', { ...filters, ...page }),
};
