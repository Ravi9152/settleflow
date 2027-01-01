import { useState } from 'react';
import { ShieldCheck, Zap } from 'lucide-react';
import { api, ApiError } from '../api';
import { formatINR, type User } from '../types';

interface Props {
  currentUserId: string;
  users: User[];
  onCompleted: () => void;
}

interface LabResult {
  mode: 'idempotency-storm' | 'parallel-unique';
  totalRequests: number;
  freshCount: number;
  replayedCount: number;
  failedCount: number;
  uniqueTxIds: number;
  balanceBefore: number;
  balanceAfter: number;
  expectedDelta: number;
  actualDelta: number;
  invariantBefore: number;
  invariantAfter: number;
  p50Ms: number;
  p95Ms: number;
  maxMs: number;
  keyUsed: string;
}

function percentile(sorted: number[], p: number): number {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length));
  return Math.round(sorted[idx]);
}

export function ConcurrencyLab({ currentUserId, users, onCompleted }: Props) {
  const peers = users.filter((u) => u.id !== currentUserId);
  const [recipientId, setRecipientId] = useState(peers[0]?.id || '');
  const [count, setCount] = useState(20);
  const [amountRupees, setAmountRupees] = useState('10');
  const [mode, setMode] = useState<'idempotency-storm' | 'parallel-unique'>('idempotency-storm');
  const [running, setRunning] = useState(false);
  const [result, setResult] = useState<LabResult | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function runStressTest() {
    const targetId = recipientId || peers[0]?.id;
    if (!targetId) return;
    const amountPaise = Math.round(Number(amountRupees) * 100);
    if (!Number.isFinite(amountPaise) || amountPaise <= 0) {
      setError('Enter a positive transfer amount.');
      return;
    }

    setError(null);
    setRunning(true);
    setResult(null);

    try {
      const [wBefore, invBefore] = await Promise.all([api.wallet(), api.invariant()]);
      const sharedKey = `lab-${crypto.randomUUID().slice(0, 12)}`;
      const latencies: number[] = [];
      let freshCount = 0;
      let replayedCount = 0;
      let failedCount = 0;
      const txIds = new Set<string>();

      const tasks = Array.from({ length: count }, async (_, i) => {
        const key = mode === 'idempotency-storm' ? sharedKey : `${sharedKey}-${i}`;
        const t0 = performance.now();
        try {
          const res = await api.transfer(
            targetId,
            amountPaise,
            mode === 'idempotency-storm' ? 'Concurrency Lab: Idempotency Storm' : `Concurrency Lab #${i + 1}`,
            key
          );
          latencies.push(performance.now() - t0);
          txIds.add(res.data.transactionId);
          if (res.data.replayed || res.headers.get('X-Idempotency-Replay') === 'true') {
            replayedCount++;
          } else {
            freshCount++;
          }
        } catch (err) {
          latencies.push(performance.now() - t0);
          if (err instanceof ApiError) failedCount++;
          else failedCount++;
        }
      });

      await Promise.all(tasks);

      const [wAfter, invAfter] = await Promise.all([api.wallet(), api.invariant()]);
      latencies.sort((a, b) => a - b);

      const expectedDelta =
        mode === 'idempotency-storm'
          ? freshCount > 0 ? -amountPaise : 0
          : -(freshCount * amountPaise);

      setResult({
        mode,
        totalRequests: count,
        freshCount,
        replayedCount,
        failedCount,
        uniqueTxIds: txIds.size,
        balanceBefore: wBefore.balancePaise,
        balanceAfter: wAfter.balancePaise,
        expectedDelta,
        actualDelta: wAfter.balancePaise - wBefore.balancePaise,
        invariantBefore: invBefore.totalWalletBalancesPaise,
        invariantAfter: invAfter.totalWalletBalancesPaise,
        p50Ms: percentile(latencies, 50),
        p95Ms: percentile(latencies, 95),
        maxMs: Math.round(latencies[latencies.length - 1] || 0),
        keyUsed: sharedKey,
      });
      onCompleted();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Stress test failed');
    } finally {
      setRunning(false);
    }
  }

  return (
    <div className="card">
      <div className="card-header">
        <div>
          <h3 className="card-title">Live Concurrency & Idempotency Lab</h3>
          <p className="card-subtitle">
            Fire simultaneous requests directly against PostgreSQL row locks and verify zero race conditions.
          </p>
        </div>
        <span className="badge badge-accent">Live Backend</span>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      <div className="grid-2" style={{ gap: 12, marginBottom: 12 }}>
        <div className="field" style={{ marginBottom: 0 }}>
          <label>Scenario</label>
          <select
            className="select"
            value={mode}
            onChange={(e) => setMode(e.target.value as 'idempotency-storm' | 'parallel-unique')}
          >
            <option value="idempotency-storm">Idempotency Storm (Same Key × N)</option>
            <option value="parallel-unique">Parallel Unique Transfers (Unique Key × N)</option>
          </select>
        </div>
        <div className="field" style={{ marginBottom: 0 }}>
          <label>Recipient</label>
          <select
            className="select"
            value={recipientId || peers[0]?.id || ''}
            onChange={(e) => setRecipientId(e.target.value)}
          >
            {peers.map((u) => (
              <option key={u.id} value={u.id}>
                {u.name}
              </option>
            ))}
          </select>
        </div>
      </div>

      <div className="grid-2" style={{ gap: 12, marginBottom: 16 }}>
        <div className="field" style={{ marginBottom: 0 }}>
          <label>Concurrent Requests</label>
          <select
            className="select mono"
            value={count}
            onChange={(e) => setCount(Number(e.target.value))}
          >
            <option value={10}>10 simultaneous requests</option>
            <option value={20}>20 simultaneous requests</option>
            <option value={50}>50 simultaneous requests</option>
            <option value={100}>100 simultaneous requests</option>
          </select>
        </div>
        <div className="field" style={{ marginBottom: 0 }}>
          <label>Amount per Request (₹)</label>
          <input
            className="input mono"
            type="number"
            min="0.01"
            step="0.01"
            value={amountRupees}
            onChange={(e) => setAmountRupees(e.target.value)}
          />
        </div>
      </div>

      <button className="btn btn-primary" onClick={runStressTest} disabled={running || peers.length === 0}>
        <Zap size={15} />
        {running ? `Firing ${count} Concurrent Requests...` : `Run ${count}× Concurrent Test`}
      </button>

      {result && (
        <div style={{ marginTop: 18 }}>
          <div
            className={`alert ${
              result.actualDelta === result.expectedDelta &&
              result.invariantBefore === result.invariantAfter
                ? 'alert-success'
                : 'alert-error'
            }`}
          >
            <span style={{ display: 'flex', alignItems: 'center', gap: 7, fontWeight: 600 }}>
              <ShieldCheck size={16} />
              {result.actualDelta === result.expectedDelta &&
              result.invariantBefore === result.invariantAfter
                ? 'Zero Race Conditions Verified — Exact Money Conservation'
                : 'Invariant Mismatch Detected'}
            </span>
            <span className="mono" style={{ fontSize: 12 }}>
              key: {result.keyUsed}
            </span>
          </div>

          <div className="kpi-grid" style={{ marginBottom: 12 }}>
            <div style={{ padding: 12, border: '1px solid var(--border)', borderRadius: 'var(--radius-sm)' }}>
              <div className="kpi-label">Fresh Debits</div>
              <div className="kpi-value" style={{ fontSize: 20, color: 'var(--accent)' }}>
                {result.freshCount}
              </div>
              <div className="kpi-meta">{result.uniqueTxIds} unique tx ID(s)</div>
            </div>
            <div style={{ padding: 12, border: '1px solid var(--border)', borderRadius: 'var(--radius-sm)' }}>
              <div className="kpi-label">Idempotent Replays</div>
              <div className="kpi-value" style={{ fontSize: 20 }}>{result.replayedCount}</div>
              <div className="kpi-meta">Failed: {result.failedCount}</div>
            </div>
            <div style={{ padding: 12, border: '1px solid var(--border)', borderRadius: 'var(--radius-sm)' }}>
              <div className="kpi-label">Balance Change</div>
              <div className="kpi-value" style={{ fontSize: 18 }}>
                {formatINR(result.actualDelta)}
              </div>
              <div className="kpi-meta">Expected: {formatINR(result.expectedDelta)}</div>
            </div>
            <div style={{ padding: 12, border: '1px solid var(--border)', borderRadius: 'var(--radius-sm)' }}>
              <div className="kpi-label">Latency (p50 / p95)</div>
              <div className="kpi-value" style={{ fontSize: 18 }}>
                {result.p50Ms} / {result.p95Ms} ms
              </div>
              <div className="kpi-meta">Max: {result.maxMs} ms</div>
            </div>
          </div>

          <div style={{ fontSize: 12, color: 'var(--text-secondary)' }}>
            System wallet sum before:{' '}
            <span className="mono">{formatINR(result.invariantBefore)}</span> → after:{' '}
            <span className="mono">{formatINR(result.invariantAfter)}</span>{' '}
            (delta: <span className="mono">{formatINR(result.invariantAfter - result.invariantBefore)}</span>)
          </div>
        </div>
      )}
    </div>
  );
}
