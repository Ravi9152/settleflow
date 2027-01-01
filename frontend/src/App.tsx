import { useCallback, useEffect, useState } from 'react';
import {
  ArrowRightLeft,
  Bell,
  CheckCircle2,
  FlaskConical,
  LayoutDashboard,
  LogOut,
  Plus,
  RefreshCw,
  ShieldCheck,
  Users,
  Wallet as WalletIcon,
} from 'lucide-react';
import { api, ApiError, getToken, setToken } from './api';
import { AddExpenseModal } from './components/AddExpenseModal';
import { AuthScreen } from './components/AuthScreen';
import { ConcurrencyLab } from './components/ConcurrencyLab';
import { DebtGraph } from './components/DebtGraph';
import {
  formatINR,
  type AuthResponse,
  type Expense,
  type GroupDebts,
  type GroupSummary,
  type LedgerEntry,
  type NotificationItem,
  type SystemInvariant,
  type User,
  type Wallet,
  type WalletTransaction,
} from './types';

type Tab = 'overview' | 'groups' | 'wallet' | 'lab';

interface DoubleClickOutcome {
  label: string;
  status: number;
  replayed: boolean;
  txId: string;
  balanceAfter: number;
  version: number;
}

export default function App() {
  const [user, setUser] = useState<User | null>(null);
  const [allUsers, setAllUsers] = useState<User[]>([]);
  const [booting, setBooting] = useState(true);
  const [tab, setTab] = useState<Tab>('overview');

  const [wallet, setWallet] = useState<Wallet | null>(null);
  const [ledger, setLedger] = useState<LedgerEntry[]>([]);
  const [invariant, setInvariant] = useState<SystemInvariant | null>(null);
  const [groups, setGroups] = useState<GroupSummary[]>([]);
  const [selectedGroupId, setSelectedGroupId] = useState<string | null>(null);
  const [groupDebts, setGroupDebts] = useState<GroupDebts | null>(null);
  const [cacheHeader, setCacheHeader] = useState<string>('MISS');
  const [expenses, setExpenses] = useState<Expense[]>([]);
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [unreadCount, setUnreadCount] = useState(0);

  const [showExpenseModal, setShowExpenseModal] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  // Wallet form states
  const [topUpRupees, setTopUpRupees] = useState('2500');
  const [transferTo, setTransferTo] = useState('');
  const [transferRupees, setTransferRupees] = useState('250');
  const [transferDesc, setTransferDesc] = useState('Coffee & snacks');
  const [idemKey, setIdemKey] = useState(() => `tx-${crypto.randomUUID().slice(0, 10)}`);
  const [doubleClickResults, setDoubleClickResults] = useState<DoubleClickOutcome[] | null>(null);
  const [walletBusy, setWalletBusy] = useState(false);

  const notify = useCallback((msg: string) => {
    setToast(msg);
    setTimeout(() => setToast((cur) => (cur === msg ? null : cur)), 3400);
  }, []);

  const refreshCore = useCallback(async () => {
    const [w, l, inv, gs, us, ns, uc] = await Promise.all([
      api.wallet(),
      api.ledger(40),
      api.invariant(),
      api.groups(),
      api.users(),
      api.notifications(),
      api.unreadCount(),
    ]);
    setWallet(w);
    setLedger(l);
    setInvariant(inv);
    setGroups(gs);
    setAllUsers(us);
    setNotifications(ns);
    setUnreadCount(uc);
    setSelectedGroupId((prev) => prev && gs.some((g) => g.id === prev) ? prev : gs[0]?.id ?? null);
  }, []);

  const refreshGroupDetails = useCallback(async (groupId: string) => {
    const [debtsRes, expRes] = await Promise.all([
      api.debts(groupId),
      api.expenses(groupId),
    ]);
    setGroupDebts(debtsRes.data);
    setCacheHeader(debtsRes.headers.get('X-Cache') || (debtsRes.data.cacheHit ? 'HIT' : 'MISS'));
    setExpenses(expRes);
  }, []);

  useEffect(() => {
    const token = getToken();
    if (!token) {
      setBooting(false);
      return;
    }
    api.me()
      .then(async (u) => {
        setUser(u);
        await refreshCore();
      })
      .catch(() => setToken(null))
      .finally(() => setBooting(false));
  }, [refreshCore]);

  useEffect(() => {
    if (user && selectedGroupId) {
      refreshGroupDetails(selectedGroupId).catch(() => {});
    }
  }, [user, selectedGroupId, refreshGroupDetails]);

  useEffect(() => {
    if (user && allUsers.length > 0 && !transferTo) {
      const peer = allUsers.find((u) => u.id !== user.id);
      if (peer) setTransferTo(peer.id);
    }
  }, [user, allUsers, transferTo]);

  async function handleAuth(auth: AuthResponse) {
    setToken(auth.token);
    setUser(auth.user);
    setTransferTo('');
    setDoubleClickResults(null);
    await refreshCore();
    notify(`Signed in as ${auth.user.name}`);
  }

  async function quickSwitchUser(email: string) {
    try {
      const auth = await api.login(email, 'password123');
      await handleAuth(auth);
    } catch (err) {
      notify(err instanceof ApiError ? err.message : 'Switch failed');
    }
  }

  function logout() {
    setToken(null);
    setUser(null);
    setWallet(null);
    setGroups([]);
    setSelectedGroupId(null);
    setGroupDebts(null);
  }

  async function handleTopUp(e: React.FormEvent) {
    e.preventDefault();
    const paise = Math.round(Number(topUpRupees) * 100);
    if (!Number.isFinite(paise) || paise < 100) {
      notify('Minimum top-up is ₹1.00');
      return;
    }
    setWalletBusy(true);
    try {
      const key = `topup-${crypto.randomUUID().slice(0, 12)}`;
      const res = await api.topUp(paise, 'UPI Wallet Top-Up', key);
      await refreshCore();
      notify(`Added ${formatINR(res.data.amountPaise)} (Wallet v${res.data.callerWalletVersion})`);
    } catch (err) {
      notify(err instanceof ApiError ? `${err.code}: ${err.message}` : 'Top-up failed');
    } finally {
      setWalletBusy(false);
    }
  }

  async function handleTransfer(e: React.FormEvent) {
    e.preventDefault();
    const paise = Math.round(Number(transferRupees) * 100);
    if (!transferTo || !Number.isFinite(paise) || paise <= 0) return;
    setWalletBusy(true);
    setDoubleClickResults(null);
    try {
      const res = await api.transfer(transferTo, paise, transferDesc, idemKey);
      await refreshCore();
      const tag = res.data.replayed ? 'Replayed (no double debit)' : 'Completed';
      notify(`${tag}: ${formatINR(paise)}`);
    } catch (err) {
      notify(err instanceof ApiError ? `${err.code}: ${err.message}` : 'Transfer failed');
    } finally {
      setWalletBusy(false);
    }
  }

  async function handleSimulateDoubleClick() {
    const paise = Math.round(Number(transferRupees) * 100);
    if (!transferTo || !Number.isFinite(paise) || paise <= 0) return;
    setWalletBusy(true);
    setDoubleClickResults(null);
    const key = idemKey.trim() || `dbl-${crypto.randomUUID().slice(0, 10)}`;
    setIdemKey(key);
    try {
      const [r1, r2] = await Promise.all([
        api.transfer(transferTo, paise, transferDesc, key),
        api.transfer(transferTo, paise, transferDesc, key),
      ]);
      const toOutcome = (label: string, r: { data: WalletTransaction; status: number }): DoubleClickOutcome => ({
        label,
        status: r.status,
        replayed: r.data.replayed,
        txId: r.data.transactionId,
        balanceAfter: r.data.callerBalanceAfterPaise,
        version: r.data.callerWalletVersion,
      });
      setDoubleClickResults([toOutcome('Request #1', r1), toOutcome('Request #2', r2)]);
      await refreshCore();
      notify('2 simultaneous requests sent with identical Idempotency-Key — debited once!');
    } catch (err) {
      notify(err instanceof ApiError ? `${err.code}: ${err.message}` : 'Double-click simulation failed');
    } finally {
      setWalletBusy(false);
    }
  }

  async function handleSettle(toUserId: string, amountPaise: number, toName: string) {
    if (!selectedGroupId) return;
    try {
      const key = `settle-${crypto.randomUUID().slice(0, 12)}`;
      await api.settle(selectedGroupId, toUserId, amountPaise, key);
      await Promise.all([refreshCore(), refreshGroupDetails(selectedGroupId)]);
      notify(`Settled ${formatINR(amountPaise)} with ${toName} via Wallet`);
    } catch (err) {
      notify(err instanceof ApiError ? `${err.code}: ${err.message}` : 'Settlement failed');
    }
  }

  async function handleMarkAllRead() {
    await api.markAllRead();
    await refreshCore();
    notify('All notifications marked read');
  }

  if (booting) {
    return (
      <div className="auth-page">
        <div className="text-muted">Loading SettleFlow...</div>
      </div>
    );
  }

  if (!user) {
    return <AuthScreen onAuth={handleAuth} />;
  }

  const activeGroup = groups.find((g) => g.id === selectedGroupId) ?? null;
  const totalGroupNet = groups.reduce((s, g) => s + g.yourNetBalancePaise, 0);
  const peers = allUsers.filter((u) => u.id !== user.id);

  const pageTitles: Record<Tab, string> = {
    overview: 'Overview',
    groups: 'Groups & Min-Cash-Flow Graph',
    wallet: 'Transactional Wallet & Ledger',
    lab: 'Concurrency Lab & Notifications',
  };

  return (
    <div className="app-layout">
      <aside className="sidebar">
        <div className="sidebar-brand">
          <div className="brand-mark">
            <ArrowRightLeft size={16} />
          </div>
          SettleFlow
        </div>

        <nav className="nav-list">
          <button
            className={`nav-item ${tab === 'overview' ? 'active' : ''}`}
            onClick={() => setTab('overview')}
          >
            <LayoutDashboard size={16} /> Overview
          </button>
          <button
            className={`nav-item ${tab === 'groups' ? 'active' : ''}`}
            onClick={() => setTab('groups')}
          >
            <Users size={16} /> Groups & Debts
          </button>
          <button
            className={`nav-item ${tab === 'wallet' ? 'active' : ''}`}
            onClick={() => setTab('wallet')}
          >
            <WalletIcon size={16} /> Wallet & Ledger
          </button>
          <button
            className={`nav-item ${tab === 'lab' ? 'active' : ''}`}
            onClick={() => setTab('lab')}
          >
            <FlaskConical size={16} /> Concurrency Lab
            {unreadCount > 0 && <span className="nav-badge">{unreadCount}</span>}
          </button>
        </nav>

        <div className="sidebar-footer">
          <div className="user-switcher">
            <div className="avatar">{user.avatarInitials}</div>
            <div className="user-switcher-info">
              <div className="user-switcher-name">{user.name}</div>
              <div className="user-switcher-email">{user.email}</div>
            </div>
          </div>

          <select
            className="select"
            style={{ fontSize: 12, padding: '6px 8px' }}
            value={user.email}
            onChange={(e) => quickSwitchUser(e.target.value)}
            aria-label="Switch demo user"
          >
            {allUsers.map((u) => (
              <option key={u.id} value={u.email}>
                Switch to: {u.name}
              </option>
            ))}
          </select>

          <button className="btn btn-ghost btn-sm" onClick={logout} style={{ justifyContent: 'flex-start' }}>
            <LogOut size={14} /> Sign out
          </button>
        </div>
      </aside>

      <div className="main-area">
        <header className="topbar">
          <h1 className="topbar-title">{pageTitles[tab]}</h1>
          <div className="topbar-actions">
            {wallet && (
              <span className="badge badge-neutral mono">
                Wallet v{wallet.version} · {formatINR(wallet.balancePaise)}
              </span>
            )}
            <button
              className="btn btn-secondary btn-sm"
              onClick={() => {
                refreshCore();
                if (selectedGroupId) refreshGroupDetails(selectedGroupId);
              }}
            >
              <RefreshCw size={13} /> Refresh
            </button>
            {activeGroup && (
              <button className="btn btn-primary btn-sm" onClick={() => setShowExpenseModal(true)}>
                <Plus size={14} /> Add Expense
              </button>
            )}
          </div>
        </header>

        <main className="content">
          {/* ==================== OVERVIEW ==================== */}
          {tab === 'overview' && (
            <>
              <div className="kpi-grid">
                <div className="card">
                  <div className="kpi-label">Wallet Balance</div>
                  <div className="kpi-value">{wallet ? formatINR(wallet.balancePaise) : '—'}</div>
                  <div className="kpi-meta">
                    Optimistic lock <span className="mono">@Version {wallet?.version ?? 0}</span>
                  </div>
                </div>
                <div className="card">
                  <div className="kpi-label">Your Net Group Position</div>
                  <div
                    className="kpi-value"
                    style={{
                      color: totalGroupNet >= 0 ? 'var(--credit)' : 'var(--debit)',
                    }}
                  >
                    {totalGroupNet > 0 ? '+' : ''}
                    {formatINR(totalGroupNet)}
                  </div>
                  <div className="kpi-meta">
                    {totalGroupNet >= 0 ? 'Net owed to you' : 'Net you owe across groups'}
                  </div>
                </div>
                <div className="card">
                  <div className="kpi-label">Active Groups</div>
                  <div className="kpi-value">{groups.length}</div>
                  <div className="kpi-meta">
                    {groups.reduce((s, g) => s + g.expenseCount, 0)} tracked expenses
                  </div>
                </div>
                <div className="card">
                  <div className="kpi-label">System Conservation</div>
                  <div className="kpi-value" style={{ fontSize: 19, color: 'var(--credit)' }}>
                    {invariant && !invariant.anyNegativeBalance ? 'VERIFIED' : 'CHECK'}
                  </div>
                  <div className="kpi-meta mono">
                    {invariant ? `${formatINR(invariant.totalWalletBalancesPaise)} across ${invariant.totalWallets}` : '—'}
                  </div>
                </div>
              </div>

              <div className="grid-main-side">
                <div className="card">
                  <div className="card-header">
                    <div>
                      <h3 className="card-title">Recent Ledger Entries</h3>
                      <p className="card-subtitle">Immutable double-entry audit trail (BIGINT paise)</p>
                    </div>
                    <button className="btn btn-ghost btn-sm" onClick={() => setTab('wallet')}>
                      Open wallet →
                    </button>
                  </div>
                  <div className="table-wrap">
                    <table>
                      <thead>
                        <tr>
                          <th>Type</th>
                          <th>Counterparty</th>
                          <th className="text-right">Amount</th>
                          <th className="text-right">Balance After</th>
                        </tr>
                      </thead>
                      <tbody>
                        {ledger.slice(0, 7).map((row) => (
                          <tr key={row.id}>
                            <td>
                              <span
                                className={`badge ${
                                  row.entryType === 'CREDIT' ? 'badge-credit' : 'badge-debit'
                                }`}
                              >
                                {row.entryType}
                              </span>
                            </td>
                            <td>
                              <div style={{ fontWeight: 500 }}>{row.counterpartyName}</div>
                              <div className="text-muted" style={{ fontSize: 11.5 }}>
                                {row.description}
                              </div>
                            </td>
                            <td
                              className={`text-right mono ${
                                row.entryType === 'CREDIT' ? 'text-credit' : 'text-debit'
                              }`}
                            >
                              {row.entryType === 'CREDIT' ? '+' : '-'}
                              {formatINR(row.amountPaise)}
                            </td>
                            <td className="text-right mono">{formatINR(row.balanceAfterPaise)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>

                <div className="card">
                  <div className="card-header">
                    <div>
                      <h3 className="card-title">Your Groups</h3>
                      <p className="card-subtitle">Select to inspect Min-Cash-Flow graph</p>
                    </div>
                  </div>
                  <div style={{ display: 'grid', gap: 10 }}>
                    {groups.map((g) => (
                      <div
                        key={g.id}
                        style={{
                          padding: 14,
                          border: '1px solid var(--border)',
                          borderRadius: 'var(--radius-sm)',
                          cursor: 'pointer',
                        }}
                        onClick={() => {
                          setSelectedGroupId(g.id);
                          setTab('groups');
                        }}
                      >
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                          <strong style={{ fontSize: 14 }}>{g.name}</strong>
                          <span
                            className={`mono ${
                              g.yourNetBalancePaise >= 0 ? 'text-credit' : 'text-debit'
                            }`}
                            style={{ fontSize: 13 }}
                          >
                            {g.yourNetBalancePaise > 0 ? '+' : ''}
                            {formatINR(g.yourNetBalancePaise)}
                          </span>
                        </div>
                        <div className="text-muted" style={{ fontSize: 12, marginTop: 4 }}>
                          {g.memberCount} members · {g.expenseCount} expenses
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            </>
          )}

          {/* ==================== GROUPS & DEBT GRAPH ==================== */}
          {tab === 'groups' && (
            <>
              <div className="group-strip">
                {groups.map((g) => (
                  <button
                    key={g.id}
                    className={`group-pill ${selectedGroupId === g.id ? 'active' : ''}`}
                    onClick={() => setSelectedGroupId(g.id)}
                  >
                    <Users size={14} /> {g.name}
                  </button>
                ))}
              </div>

              {groupDebts && (
                <>
                  <div className="card" style={{ marginBottom: 18 }}>
                    <div className="card-header">
                      <div>
                        <h3 className="card-title">
                          Graph-Based Debt Simplification — {groupDebts.groupName}
                        </h3>
                        <p className="card-subtitle">
                          Dual Max-Heap Min-Cash-Flow (<span className="mono">O(N log N)</span>):{' '}
                          <strong>{groupDebts.rawTransactionCount}</strong> raw debts →{' '}
                          <strong>{groupDebts.simplifiedTransactionCount}</strong> simplified transfers
                          {groupDebts.transactionsSaved > 0 && (
                            <> ({groupDebts.reductionPercent}% fewer payments)</>
                          )}
                        </p>
                      </div>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                        <span
                          className={`badge mono ${
                            cacheHeader === 'HIT' ? 'badge-credit' : 'badge-warn'
                          }`}
                        >
                          Redis X-Cache: {cacheHeader}
                        </span>
                        <button
                          className="btn btn-secondary btn-sm"
                          onClick={() => refreshGroupDetails(groupDebts.groupId)}
                        >
                          <RefreshCw size={12} /> Test Cache
                        </button>
                      </div>
                    </div>

                    <div className="grid-2">
                      <div className="graph-box">
                        <div className="graph-box-header">
                          <span style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--text-secondary)' }}>
                            Before: Pairwise Debts
                          </span>
                          <span className="badge badge-neutral mono">
                            {groupDebts.rawTransactionCount} edges
                          </span>
                        </div>
                        <DebtGraph
                          members={groupDebts.memberBalances}
                          edges={groupDebts.rawEdges}
                          variant="raw"
                        />
                      </div>

                      <div className="graph-box" style={{ borderColor: 'var(--accent-border)' }}>
                        <div className="graph-box-header">
                          <span style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--accent)' }}>
                            After: Min-Cash-Flow Simplified
                          </span>
                          <span className="badge badge-accent mono">
                            {groupDebts.simplifiedTransactionCount} edges
                          </span>
                        </div>
                        <DebtGraph
                          members={groupDebts.memberBalances}
                          edges={groupDebts.simplifiedEdges}
                          variant="simplified"
                        />
                      </div>
                    </div>

                    <div style={{ marginTop: 16 }}>
                      <h4 style={{ margin: '0 0 10px', fontSize: 13.5, fontWeight: 600 }}>
                        Recommended Settlements (Settle Atomically via Wallet)
                      </h4>
                      {groupDebts.simplifiedEdges.length === 0 ? (
                        <div className="text-muted" style={{ fontSize: 13 }}>
                          <CheckCircle2 size={14} style={{ verticalAlign: -2, marginRight: 6, color: 'var(--credit)' }} />
                          Everyone in {groupDebts.groupName} is fully settled.
                        </div>
                      ) : (
                        <div style={{ display: 'grid', gap: 8 }}>
                          {groupDebts.simplifiedEdges.map((edge, idx) => {
                            const canPay = edge.fromUserId === user.id;
                            return (
                              <div
                                key={idx}
                                style={{
                                  display: 'flex',
                                  alignItems: 'center',
                                  justifyContent: 'space-between',
                                  padding: '10px 14px',
                                  border: '1px solid var(--border)',
                                  borderRadius: 'var(--radius-sm)',
                                }}
                              >
                                <div style={{ fontSize: 13.5 }}>
                                  <strong>{edge.fromUserName}</strong> pays{' '}
                                  <strong>{edge.toUserName}</strong>
                                </div>
                                <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                                  <span className="mono" style={{ fontWeight: 600 }}>
                                    {formatINR(edge.amountPaise)}
                                  </span>
                                  {canPay ? (
                                    <button
                                      className="btn btn-primary btn-sm"
                                      onClick={() =>
                                        handleSettle(edge.toUserId, edge.amountPaise, edge.toUserName)
                                      }
                                    >
                                      Settle Now
                                    </button>
                                  ) : (
                                    <span className="badge badge-neutral">
                                      Switch to {edge.fromUserName.split(' ')[0]} to pay
                                    </span>
                                  )}
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      )}
                    </div>
                  </div>

                  <div className="card">
                    <div className="card-header">
                      <div>
                        <h3 className="card-title">Group Expenses</h3>
                        <p className="card-subtitle">
                          Calculated via Strategy Pattern (EQUAL / EXACT / PERCENTAGE)
                        </p>
                      </div>
                      <button className="btn btn-primary btn-sm" onClick={() => setShowExpenseModal(true)}>
                        <Plus size={14} /> Add Expense
                      </button>
                    </div>
                    <div className="table-wrap">
                      <table>
                        <thead>
                          <tr>
                            <th>Description</th>
                            <th>Strategy</th>
                            <th>Paid By</th>
                            <th>Split Breakdown</th>
                            <th className="text-right">Total</th>
                          </tr>
                        </thead>
                        <tbody>
                          {expenses.map((exp) => (
                            <tr key={exp.id}>
                              <td style={{ fontWeight: 500 }}>{exp.description}</td>
                              <td>
                                <span className="badge badge-accent mono">{exp.splitType}</span>
                              </td>
                              <td>{exp.paidByName}</td>
                              <td style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
                                {exp.splits
                                  .map((s) => `${s.userName.split(' ')[0]} ${formatINR(s.owedAmountPaise)}`)
                                  .join(' · ')}
                              </td>
                              <td className="text-right mono" style={{ fontWeight: 600 }}>
                                {formatINR(exp.totalAmountPaise)}
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </div>
                </>
              )}
            </>
          )}

          {/* ==================== WALLET & LEDGER ==================== */}
          {tab === 'wallet' && (
            <>
              <div className="grid-2" style={{ marginBottom: 18 }}>
                <div className="card">
                  <div className="card-header">
                    <div>
                      <h3 className="card-title">Wallet Account & Top-Up</h3>
                      <p className="card-subtitle">
                        Optimistic Locking (<span className="mono">@Version</span>) with bounded retries
                      </p>
                    </div>
                    <span className="badge badge-accent mono">v{wallet?.version ?? 0}</span>
                  </div>
                  <div style={{ marginBottom: 18 }}>
                    <div className="kpi-label">Available Balance</div>
                    <div className="kpi-value" style={{ fontSize: 30 }}>
                      {wallet ? formatINR(wallet.balancePaise) : '—'}
                    </div>
                  </div>
                  <form onSubmit={handleTopUp} style={{ display: 'flex', gap: 10 }}>
                    <input
                      className="input mono"
                      type="number"
                      min="0.01"
                      step="0.01"
                      value={topUpRupees}
                      onChange={(e) => setTopUpRupees(e.target.value)}
                      placeholder="Amount in ₹"
                    />
                    <button type="submit" className="btn btn-primary" disabled={walletBusy}>
                      Add Funds
                    </button>
                  </form>
                </div>

                <div className="card">
                  <div className="card-header">
                    <div>
                      <h3 className="card-title">P2P Transfer (Idempotency Demo)</h3>
                      <p className="card-subtitle">
                        Sorted-UUID <span className="mono">SELECT FOR UPDATE</span> + durable{' '}
                        <span className="mono">Idempotency-Key</span>
                      </p>
                    </div>
                  </div>

                  <form onSubmit={handleTransfer}>
                    <div className="grid-2" style={{ gap: 10 }}>
                      <div className="field">
                        <label>Recipient</label>
                        <select
                          className="select"
                          value={transferTo}
                          onChange={(e) => setTransferTo(e.target.value)}
                        >
                          {peers.map((p) => (
                            <option key={p.id} value={p.id}>
                              {p.name}
                            </option>
                          ))}
                        </select>
                      </div>
                      <div className="field">
                        <label>Amount (₹)</label>
                        <input
                          className="input mono"
                          type="number"
                          min="0.01"
                          step="0.01"
                          value={transferRupees}
                          onChange={(e) => setTransferRupees(e.target.value)}
                        />
                      </div>
                    </div>

                    <div className="field">
                      <label>Description</label>
                      <input
                        className="input"
                        value={transferDesc}
                        onChange={(e) => setTransferDesc(e.target.value)}
                      />
                    </div>

                    <div className="field">
                      <label style={{ display: 'flex', justifyContent: 'space-between' }}>
                        <span>Idempotency-Key Header</span>
                        <button
                          type="button"
                          style={{
                            border: 'none',
                            background: 'none',
                            color: 'var(--accent)',
                            fontSize: 11.5,
                            fontWeight: 600,
                            cursor: 'pointer',
                          }}
                          onClick={() => setIdemKey(`tx-${crypto.randomUUID().slice(0, 10)}`)}
                        >
                          Generate new key
                        </button>
                      </label>
                      <input
                        className="input mono"
                        style={{ fontSize: 12.5 }}
                        value={idemKey}
                        onChange={(e) => setIdemKey(e.target.value)}
                      />
                    </div>

                    <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
                      <button type="submit" className="btn btn-primary" disabled={walletBusy}>
                        Send Transfer
                      </button>
                      <button
                        type="button"
                        className="btn btn-secondary"
                        disabled={walletBusy}
                        onClick={handleSimulateDoubleClick}
                      >
                        Simulate Double-Click (2× Parallel)
                      </button>
                    </div>
                  </form>

                  {doubleClickResults && (
                    <div style={{ marginTop: 14, display: 'grid', gap: 8 }}>
                      {doubleClickResults.map((r) => (
                        <div
                          key={r.label}
                          style={{
                            padding: '8px 12px',
                            border: '1px solid var(--border)',
                            borderRadius: 'var(--radius-sm)',
                            fontSize: 12,
                            display: 'flex',
                            justifyContent: 'space-between',
                            alignItems: 'center',
                          }}
                        >
                          <span>
                            <strong>{r.label}</strong> · HTTP {r.status} ·{' '}
                            <span className="mono">{r.txId.slice(0, 8)}</span>
                          </span>
                          <span className={`badge ${r.replayed ? 'badge-warn' : 'badge-credit'}`}>
                            {r.replayed ? 'Idempotent Replay' : 'Fresh Debit'}
                          </span>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>

              <div className="card">
                <div className="card-header">
                  <div>
                    <h3 className="card-title">Immutable Double-Entry Ledger</h3>
                    <p className="card-subtitle">
                      Append-only journal — every transfer writes paired DEBIT & CREDIT entries
                    </p>
                  </div>
                </div>
                <div className="table-wrap">
                  <table>
                    <thead>
                      <tr>
                        <th>Entry</th>
                        <th>Tx Type</th>
                        <th>Counterparty</th>
                        <th>Description</th>
                        <th>Tx ID</th>
                        <th className="text-right">Amount</th>
                        <th className="text-right">Balance After</th>
                      </tr>
                    </thead>
                    <tbody>
                      {ledger.map((row) => (
                        <tr key={row.id}>
                          <td>
                            <span
                              className={`badge ${
                                row.entryType === 'CREDIT' ? 'badge-credit' : 'badge-debit'
                              }`}
                            >
                              {row.entryType}
                            </span>
                          </td>
                          <td className="mono" style={{ fontSize: 11.5 }}>{row.txType}</td>
                          <td>{row.counterpartyName}</td>
                          <td className="text-muted">{row.description}</td>
                          <td className="mono text-muted" style={{ fontSize: 11.5 }}>
                            {row.transactionId.slice(0, 8)}
                          </td>
                          <td
                            className={`text-right mono ${
                              row.entryType === 'CREDIT' ? 'text-credit' : 'text-debit'
                            }`}
                          >
                            {row.entryType === 'CREDIT' ? '+' : '-'}
                            {formatINR(row.amountPaise)}
                          </td>
                          <td className="text-right mono">{formatINR(row.balanceAfterPaise)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </>
          )}

          {/* ==================== CONCURRENCY LAB & NOTIFICATIONS ==================== */}
          {tab === 'lab' && (
            <div style={{ display: 'grid', gap: 18 }}>
              <ConcurrencyLab
                currentUserId={user.id}
                users={allUsers}
                onCompleted={refreshCore}
              />

              <div className="card">
                <div className="card-header">
                  <div>
                    <h3 className="card-title">
                      <Bell size={15} style={{ verticalAlign: -2, marginRight: 6 }} />
                      Observer Pattern Notification Feed
                    </h3>
                    <p className="card-subtitle">
                      Emitted asynchronously by <span className="mono">DomainEventPublisher</span> →{' '}
                      <span className="mono">NotificationPersistenceObserver</span>
                    </p>
                  </div>
                  {unreadCount > 0 && (
                    <button className="btn btn-secondary btn-sm" onClick={handleMarkAllRead}>
                      Mark all read ({unreadCount})
                    </button>
                  )}
                </div>

                {notifications.length === 0 ? (
                  <div className="text-muted" style={{ fontSize: 13 }}>No notifications yet.</div>
                ) : (
                  <div style={{ display: 'grid', gap: 8 }}>
                    {notifications.map((n) => (
                      <div
                        key={n.id}
                        style={{
                          padding: '11px 14px',
                          border: '1px solid var(--border)',
                          borderRadius: 'var(--radius-sm)',
                          background: n.read ? 'var(--surface)' : 'var(--accent-soft)',
                        }}
                      >
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                          <strong style={{ fontSize: 13 }}>{n.title}</strong>
                          <span className="badge badge-neutral mono">{n.eventType}</span>
                        </div>
                        <div style={{ fontSize: 12.5, color: 'var(--text-secondary)', marginTop: 3 }}>
                          {n.message}
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div className="card" style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                  <ShieldCheck size={18} color="var(--credit)" />
                  <div>
                    <div style={{ fontWeight: 600, fontSize: 13.5 }}>Swagger / OpenAPI Explorer</div>
                    <div className="text-muted" style={{ fontSize: 12 }}>
                      Inspect and execute all REST endpoints including Idempotency-Key & X-Cache headers.
                    </div>
                  </div>
                </div>
                <a className="btn btn-secondary btn-sm" href="/swagger-ui/index.html" target="_blank" rel="noreferrer">
                  Open Swagger UI
                </a>
              </div>
            </div>
          )}
        </main>
      </div>

      {showExpenseModal && activeGroup && (
        <AddExpenseModal
          groupId={activeGroup.id}
          groupName={activeGroup.name}
          members={activeGroup.members}
          currentUserId={user.id}
          onClose={() => setShowExpenseModal(false)}
          onCreated={async () => {
            setShowExpenseModal(false);
            await Promise.all([refreshCore(), refreshGroupDetails(activeGroup.id)]);
            notify('Expense saved — Redis cache invalidated & observers notified!');
          }}
        />
      )}

      {toast && <div className="toast">{toast}</div>}
    </div>
  );
}
