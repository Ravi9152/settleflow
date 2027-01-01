import type {
  AuthResponse,
  Expense,
  GroupDebts,
  GroupSummary,
  LedgerEntry,
  NotificationItem,
  SplitType,
  SystemInvariant,
  User,
  Wallet,
  WalletTransaction,
} from './types';

export class ApiError extends Error {
  status: number;
  code: string;
  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

const TOKEN_KEY = 'settleflow_jwt';

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token);
  else localStorage.removeItem(TOKEN_KEY);
}

async function request<T>(
  path: string,
  options: RequestInit = {}
): Promise<{ data: T; headers: Headers; status: number }> {
  const headers = new Headers(options.headers || {});
  if (!headers.has('Content-Type') && options.body) {
    headers.set('Content-Type', 'application/json');
  }
  const token = getToken();
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  const res = await fetch(path, { ...options, headers });
  if (!res.ok) {
    let code = `HTTP_${res.status}`;
    let message = res.statusText || 'Request failed';
    try {
      const err = await res.json();
      code = err.code || code;
      message = err.message || message;
    } catch {
      // ignore json parse failure
    }
    throw new ApiError(res.status, code, message);
  }
  const data = (await res.json()) as T;
  return { data, headers: res.headers, status: res.status };
}

export const api = {
  async demoUsers(): Promise<User[]> {
    return (await request<User[]>('/api/auth/demo-users')).data;
  },
  async login(email: string, password: string): Promise<AuthResponse> {
    return (
      await request<AuthResponse>('/api/auth/login', {
        method: 'POST',
        body: JSON.stringify({ email, password }),
      })
    ).data;
  },
  async register(name: string, email: string, password: string): Promise<AuthResponse> {
    return (
      await request<AuthResponse>('/api/auth/register', {
        method: 'POST',
        body: JSON.stringify({ name, email, password }),
      })
    ).data;
  },
  async me(): Promise<User> {
    return (await request<User>('/api/users/me')).data;
  },
  async users(): Promise<User[]> {
    return (await request<User[]>('/api/users')).data;
  },
  async wallet(): Promise<Wallet> {
    return (await request<Wallet>('/api/wallets/me')).data;
  },
  async ledger(limit = 40): Promise<LedgerEntry[]> {
    return (await request<LedgerEntry[]>(`/api/wallets/me/ledger?limit=${limit}`)).data;
  },
  async invariant(): Promise<SystemInvariant> {
    return (await request<SystemInvariant>('/api/wallets/system/invariant')).data;
  },
  async topUp(amountPaise: number, description: string, idempotencyKey: string) {
    return request<WalletTransaction>('/api/wallets/top-up', {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify({ amountPaise, description }),
    });
  },
  async transfer(toUserId: string, amountPaise: number, description: string, idempotencyKey: string) {
    return request<WalletTransaction>('/api/wallets/transfer', {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify({ toUserId, amountPaise, description }),
    });
  },
  async groups(): Promise<GroupSummary[]> {
    return (await request<GroupSummary[]>('/api/groups')).data;
  },
  async createGroup(name: string, description: string, memberIds: string[]): Promise<GroupSummary> {
    return (
      await request<GroupSummary>('/api/groups', {
        method: 'POST',
        body: JSON.stringify({ name, description, memberIds }),
      })
    ).data;
  },
  async expenses(groupId: string): Promise<Expense[]> {
    return (await request<Expense[]>(`/api/groups/${groupId}/expenses`)).data;
  },
  async createExpense(
    groupId: string,
    payload: {
      paidByUserId: string;
      description: string;
      totalAmountPaise: number;
      splitType: SplitType;
      participants: Array<{ userId: string; exactAmountPaise?: number; percentage?: number }>;
    }
  ): Promise<Expense> {
    return (
      await request<Expense>(`/api/groups/${groupId}/expenses`, {
        method: 'POST',
        body: JSON.stringify(payload),
      })
    ).data;
  },
  async debts(groupId: string) {
    return request<GroupDebts>(`/api/groups/${groupId}/debts`);
  },
  async settle(groupId: string, toUserId: string, amountPaise: number, idempotencyKey: string) {
    return request(`/api/groups/${groupId}/settle`, {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify({ toUserId, amountPaise }),
    });
  },
  async notifications(): Promise<NotificationItem[]> {
    return (await request<NotificationItem[]>('/api/notifications')).data;
  },
  async unreadCount(): Promise<number> {
    return (await request<{ count: number }>('/api/notifications/unread-count')).data.count;
  },
  async markAllRead(): Promise<void> {
    await request('/api/notifications/mark-all-read', { method: 'POST' });
  },
};
