import { useEffect, useState } from 'react';
import { ArrowRightLeft } from 'lucide-react';
import { api, ApiError } from '../api';
import type { AuthResponse, User } from '../types';

interface Props {
  onAuth: (auth: AuthResponse) => void;
}

export function AuthScreen({ onAuth }: Props) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [name, setName] = useState('');
  const [email, setEmail] = useState('aarav@settleflow.dev');
  const [password, setPassword] = useState('password123');
  const [demoUsers, setDemoUsers] = useState<User[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    api.demoUsers().then(setDemoUsers).catch(() => {});
  }, []);

  async function submitForm(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setLoading(true);
    try {
      const auth =
        mode === 'login'
          ? await api.login(email, password)
          : await api.register(name, email, password);
      onAuth(auth);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Authentication failed');
    } finally {
      setLoading(false);
    }
  }

  async function quickLogin(userEmail: string) {
    setError(null);
    setLoading(true);
    try {
      const auth = await api.login(userEmail, 'password123');
      onAuth(auth);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Demo login failed');
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="auth-page">
      <div className="auth-shell">
        <div className="auth-info">
          <div>
            <div className="auth-brand">
              <div className="brand-mark">
                <ArrowRightLeft size={17} />
              </div>
              SettleFlow
            </div>
            <h1>Expense splitting backed by an ACID wallet engine.</h1>
            <p>
              Built to demonstrate real-world backend engineering: deterministic debt
              simplification, clean LLD patterns, PostgreSQL row locking, durable idempotency,
              and double-entry accounting.
            </p>
            <ul className="arch-list">
              <li>
                <span className="arch-dot" />
                <span>
                  <strong>Concurrency & Safety:</strong> Sorted-UUID pessimistic locking (
                  <code className="mono">SELECT FOR UPDATE</code>), optimistic{' '}
                  <code className="mono">@Version</code> retries, and SHA-256 idempotency keys.
                </span>
              </li>
              <li>
                <span className="arch-dot" />
                <span>
                  <strong>DSA in Production:</strong> Dual max-heap Min-Cash-Flow algorithm in{' '}
                  <code className="mono">O(N log N)</code> reducing group transfers.
                </span>
              </li>
              <li>
                <span className="arch-dot" />
                <span>
                  <strong>Clean LLD:</strong> Strategy Pattern splits (Equal / Exact / Percentage)
                  and Observer Pattern events for Redis invalidation & notifications.
                </span>
              </li>
              <li>
                <span className="arch-dot" />
                <span>
                  <strong>Zero Float Drift:</strong> Every balance, split, and ledger entry is
                  stored in integer <code className="mono">BIGINT</code> paise.
                </span>
              </li>
            </ul>
          </div>
          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginTop: 28 }}>
            Spring Boot 3.4 · PostgreSQL 16 · Redis 7 · React 19 · Docker
          </div>
        </div>

        <div className="auth-form-pane">
          <h2>{mode === 'login' ? 'Sign in to SettleFlow' : 'Create your account'}</h2>
          <p className="auth-subtitle">
            {mode === 'login'
              ? 'Use a seeded demo account below or enter your credentials.'
              : 'Every new account gets a zero-balance INR wallet automatically.'}
          </p>

          {error && <div className="alert alert-error">{error}</div>}

          <form onSubmit={submitForm}>
            {mode === 'register' && (
              <div className="field">
                <label htmlFor="auth-name">Full Name</label>
                <input
                  id="auth-name"
                  className="input"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  required
                />
              </div>
            )}
            <div className="field">
              <label htmlFor="auth-email">Email</label>
              <input
                id="auth-email"
                className="input"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </div>
            <div className="field">
              <label htmlFor="auth-pass">Password</label>
              <input
                id="auth-pass"
                className="input"
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
              />
            </div>

            <button
              type="submit"
              className="btn btn-primary"
              style={{ width: '100%', padding: '10px 14px' }}
              disabled={loading}
            >
              {loading ? 'Please wait...' : mode === 'login' ? 'Sign In' : 'Create Account'}
            </button>
          </form>

          <button
            type="button"
            className="btn btn-ghost btn-sm"
            style={{ marginTop: 10, alignSelf: 'center' }}
            onClick={() => {
              setMode(mode === 'login' ? 'register' : 'login');
              setError(null);
            }}
          >
            {mode === 'login' ? 'Need an account? Register' : 'Already have an account? Sign in'}
          </button>

          {demoUsers.length > 0 && (
            <div className="demo-grid">
              {demoUsers.slice(0, 4).map((u) => (
                <button
                  key={u.id}
                  type="button"
                  className="demo-user-btn"
                  disabled={loading}
                  onClick={() => quickLogin(u.email)}
                >
                  <div className="avatar avatar-sm">{u.avatarInitials}</div>
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: 12.5, fontWeight: 600, color: 'var(--text)' }}>
                      {u.name.split(' ')[0]}
                    </div>
                    <div style={{ fontSize: 10.5, color: 'var(--text-muted)' }}>Quick sign-in</div>
                  </div>
                </button>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
