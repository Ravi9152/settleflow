import { useMemo, useState } from 'react';
import { X } from 'lucide-react';
import { api, ApiError } from '../api';
import { formatINR, type SplitType, type User } from '../types';

interface Props {
  groupId: string;
  groupName: string;
  members: User[];
  currentUserId: string;
  onClose: () => void;
  onCreated: () => void;
}

export function AddExpenseModal({
  groupId,
  groupName,
  members,
  currentUserId,
  onClose,
  onCreated,
}: Props) {
  const [description, setDescription] = useState('');
  const [amountRupees, setAmountRupees] = useState('1200');
  const [paidByUserId, setPaidByUserId] = useState(currentUserId);
  const [splitType, setSplitType] = useState<SplitType>('EQUAL');
  const [selectedIds, setSelectedIds] = useState<string[]>(() => members.map((m) => m.id));
  const [exactMap, setExactMap] = useState<Record<string, string>>({});
  const [pctMap, setPctMap] = useState<Record<string, string>>(() => {
    const map: Record<string, string> = {};
    const base = Math.floor((10000 / Math.max(members.length, 1))) / 100;
    members.forEach((m, idx) => {
      const val =
        idx === members.length - 1
          ? (100 - base * (members.length - 1)).toFixed(2)
          : base.toFixed(2);
      map[m.id] = val;
    });
    return map;
  });
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const totalPaise = useMemo(() => {
    const n = Number(amountRupees);
    return Number.isFinite(n) && n > 0 ? Math.round(n * 100) : 0;
  }, [amountRupees]);

  const previewSplits = useMemo(() => {
    const participants = members.filter((m) => selectedIds.includes(m.id));
    if (participants.length === 0 || totalPaise <= 0) return [];

    if (splitType === 'EQUAL') {
      const base = Math.floor(totalPaise / participants.length);
      const rem = totalPaise % participants.length;
      return participants.map((m, i) => ({
        userId: m.id,
        name: m.name,
        paise: base + (i < rem ? 1 : 0),
        extra: i < rem ? '+1p rem' : '',
      }));
    }

    if (splitType === 'EXACT') {
      return participants.map((m) => {
        const val = Number(exactMap[m.id] || 0);
        return {
          userId: m.id,
          name: m.name,
          paise: Number.isFinite(val) ? Math.round(val * 100) : 0,
          extra: '',
        };
      });
    }

    // PERCENTAGE preview matching backend floor + remainder distribution (valid non-negative 100% only)
    let allocated = 0;
    let pctBasis = 0;
    let hasNeg = false;
    const raw = participants.map((m) => {
      const pct = Number(pctMap[m.id] || 0);
      if (!Number.isFinite(pct) || pct < 0) {
        hasNeg = true;
        return { m, pct, floored: 0 };
      }
      const basis = Math.round(pct * 100);
      pctBasis += basis;
      const floored = Math.floor((totalPaise * basis) / 10000);
      allocated += floored;
      return { m, pct, floored };
    });
    let rem = !hasNeg && pctBasis === 10000 ? totalPaise - allocated : 0;
    return raw.map((item) => {
      const add = rem > 0 ? 1 : 0;
      if (rem > 0) rem -= 1;
      return {
        userId: item.m.id,
        name: item.m.name,
        paise: item.floored + add,
        extra: `${item.pct}%`,
      };
    });
  }, [members, selectedIds, totalPaise, splitType, exactMap, pctMap]);

  const previewSum = previewSplits.reduce((s, x) => s + x.paise, 0);
  const pctSum = members
    .filter((m) => selectedIds.includes(m.id))
    .reduce((s, m) => s + (Number(pctMap[m.id]) || 0), 0);

  function toggleMember(id: string) {
    setSelectedIds((prev) =>
      prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]
    );
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    if (!description.trim()) {
      setError('Enter a short description for this expense.');
      return;
    }
    if (totalPaise <= 0) {
      setError('Enter a positive amount.');
      return;
    }
    if (selectedIds.length === 0) {
      setError('Select at least one participant.');
      return;
    }

    setSubmitting(true);
    try {
      const participants = selectedIds.map((uid) => {
        if (splitType === 'EXACT') {
          return { userId: uid, exactAmountPaise: Math.round((Number(exactMap[uid] || 0)) * 100) };
        }
        if (splitType === 'PERCENTAGE') {
          return { userId: uid, percentage: Number(pctMap[uid] || 0) };
        }
        return { userId: uid };
      });

      await api.createExpense(groupId, {
        paidByUserId,
        description: description.trim(),
        totalAmountPaise: totalPaise,
        splitType,
        participants,
      });
      onCreated();
    } catch (err) {
      setError(err instanceof ApiError ? `${err.code}: ${err.message}` : 'Failed to create expense');
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal" onClick={(e) => e.stopPropagation()}>
        <div className="card-header" style={{ marginBottom: 18 }}>
          <div>
            <h3 className="card-title">Add Expense</h3>
            <p className="card-subtitle">
              {groupName} · Strategy Pattern (<span className="mono">{splitType}</span>)
            </p>
          </div>
          <button className="btn btn-ghost btn-sm" onClick={onClose} aria-label="Close modal">
            <X size={16} />
          </button>
        </div>

        {error && <div className="alert alert-error">{error}</div>}

        <form onSubmit={handleSubmit}>
          <div className="field">
            <label htmlFor="exp-desc">Description</label>
            <input
              id="exp-desc"
              className="input"
              placeholder="e.g., Dinner at Toit Indiranagar"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </div>

          <div className="grid-2" style={{ gap: 12 }}>
            <div className="field">
              <label htmlFor="exp-amt">Total Amount (₹)</label>
              <input
                id="exp-amt"
                className="input mono"
                type="number"
                step="0.01"
                min="0.01"
                value={amountRupees}
                onChange={(e) => setAmountRupees(e.target.value)}
              />
            </div>
            <div className="field">
              <label htmlFor="exp-payer">Paid By</label>
              <select
                id="exp-payer"
                className="select"
                value={paidByUserId}
                onChange={(e) => setPaidByUserId(e.target.value)}
              >
                {members.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="field">
            <label>Split Strategy</label>
            <div className="segmented" style={{ width: '100%' }}>
              {(['EQUAL', 'EXACT', 'PERCENTAGE'] as SplitType[]).map((st) => (
                <button
                  key={st}
                  type="button"
                  className={`seg-btn ${splitType === st ? 'active' : ''}`}
                  style={{ flex: 1 }}
                  onClick={() => setSplitType(st)}
                >
                  {st}
                </button>
              ))}
            </div>
          </div>

          <div className="field">
            <label>Participants & Live Share Preview (Integer Paise)</label>
            <div
              style={{
                border: '1px solid var(--border)',
                borderRadius: 'var(--radius-sm)',
                padding: '6px 12px',
              }}
            >
              {members.map((m) => {
                const checked = selectedIds.includes(m.id);
                const prev = previewSplits.find((p) => p.userId === m.id);
                return (
                  <div
                    key={m.id}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 10,
                      padding: '8px 0',
                      borderBottom: '1px solid var(--border)',
                    }}
                  >
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() => toggleMember(m.id)}
                    />
                    <span style={{ flex: 1, fontWeight: 500, fontSize: 13 }}>{m.name}</span>

                    {checked && splitType === 'EXACT' && (
                      <input
                        className="input mono"
                        style={{ width: 100, padding: '4px 8px', fontSize: 12.5 }}
                        type="number"
                        step="0.01"
                        min="0"
                        placeholder="₹0.00"
                        value={exactMap[m.id] ?? ''}
                        onChange={(e) =>
                          setExactMap((p) => ({ ...p, [m.id]: e.target.value }))
                        }
                      />
                    )}

                    {checked && splitType === 'PERCENTAGE' && (
                      <input
                        className="input mono"
                        style={{ width: 84, padding: '4px 8px', fontSize: 12.5 }}
                        type="number"
                        step="0.01"
                        min="0"
                        max="100"
                        placeholder="%"
                        value={pctMap[m.id] ?? ''}
                        onChange={(e) =>
                          setPctMap((p) => ({ ...p, [m.id]: e.target.value }))
                        }
                      />
                    )}

                    <span className="mono" style={{ minWidth: 88, textAlign: 'right', fontSize: 12.5 }}>
                      {checked && prev ? formatINR(prev.paise) : '—'}
                    </span>
                  </div>
                );
              })}

              <div
                style={{
                  display: 'flex',
                  justifyContent: 'space-between',
                  padding: '8px 0 2px',
                  fontSize: 12,
                  color: 'var(--text-muted)',
                }}
              >
                <span>
                  {splitType === 'PERCENTAGE'
                    ? `Percentage sum: ${pctSum.toFixed(2)}%`
                    : splitType === 'EXACT'
                      ? `Allocated: ${formatINR(previewSum)} / ${formatINR(totalPaise)}`
                      : 'Remainder distributed deterministically (+1p)'}
                </span>
                <span className="mono" style={{ fontWeight: 600, color: 'var(--text)' }}>
                  Sum: {formatINR(previewSum)}
                </span>
              </div>
            </div>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 18 }}>
            <button type="button" className="btn btn-secondary" onClick={onClose}>
              Cancel
            </button>
            <button type="submit" className="btn btn-primary" disabled={submitting}>
              {submitting ? 'Saving...' : 'Save Expense'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
