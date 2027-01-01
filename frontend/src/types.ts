export type SplitType = 'EQUAL' | 'EXACT' | 'PERCENTAGE';

export interface User {
  id: string;
  name: string;
  email: string;
  avatarInitials: string;
}

export interface AuthResponse {
  token: string;
  user: User;
}

export interface Wallet {
  walletId: string;
  userId: string;
  userName: string;
  balancePaise: number;
  currency: string;
  version: number;
  updatedAt: string;
}

export interface WalletTransaction {
  transactionId: string;
  txType: 'TOP_UP' | 'TRANSFER' | 'SETTLEMENT';
  status: 'COMPLETED' | 'FAILED';
  idempotencyKey: string;
  amountPaise: number;
  fromUserId: string | null;
  fromUserName: string | null;
  toUserId: string | null;
  toUserName: string | null;
  callerBalanceAfterPaise: number;
  callerWalletVersion: number;
  description: string;
  replayed: boolean;
  createdAt: string;
}

export interface LedgerEntry {
  id: string;
  transactionId: string;
  entryType: 'DEBIT' | 'CREDIT';
  txType: 'TOP_UP' | 'TRANSFER' | 'SETTLEMENT';
  amountPaise: number;
  balanceAfterPaise: number;
  counterpartyName: string;
  description: string;
  createdAt: string;
}

export interface SystemInvariant {
  totalWalletBalancesPaise: number;
  totalWallets: number;
  anyNegativeBalance: boolean;
}

export interface GroupSummary {
  id: string;
  name: string;
  description: string | null;
  memberCount: number;
  expenseCount: number;
  yourNetBalancePaise: number;
  members: User[];
  createdAt: string;
}

export interface ExpenseSplit {
  userId: string;
  userName: string;
  owedAmountPaise: number;
  percentage: number | null;
}

export interface Expense {
  id: string;
  groupId: string;
  paidByUserId: string;
  paidByName: string;
  description: string;
  totalAmountPaise: number;
  splitType: SplitType;
  splits: ExpenseSplit[];
  createdAt: string;
}

export interface MemberBalance {
  userId: string;
  name: string;
  avatarInitials: string;
  netBalancePaise: number;
}

export interface NamedDebtEdge {
  fromUserId: string;
  fromUserName: string;
  toUserId: string;
  toUserName: string;
  amountPaise: number;
}

export interface GroupDebts {
  groupId: string;
  groupName: string;
  memberBalances: MemberBalance[];
  rawEdges: NamedDebtEdge[];
  simplifiedEdges: NamedDebtEdge[];
  rawTransactionCount: number;
  simplifiedTransactionCount: number;
  transactionsSaved: number;
  reductionPercent: number;
  cacheHit: boolean;
  computedAt: string;
}

export interface NotificationItem {
  id: string;
  eventType: string;
  title: string;
  message: string;
  read: boolean;
  createdAt: string;
}

export function formatINR(paise: number): string {
  const abs = Math.abs(paise) / 100;
  const formatted = new Intl.NumberFormat('en-IN', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(abs);
  return `${paise < 0 ? '-' : ''}₹${formatted}`;
}
