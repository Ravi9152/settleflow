import { formatINR, type MemberBalance, type NamedDebtEdge } from '../types';

interface Props {
  members: MemberBalance[];
  edges: NamedDebtEdge[];
  variant: 'raw' | 'simplified';
}

function quadPoint(
  sx: number,
  sy: number,
  cx: number,
  cy: number,
  ex: number,
  ey: number,
  t: number
) {
  const mt = 1 - t;
  return {
    x: mt * mt * sx + 2 * mt * t * cx + t * t * ex,
    y: mt * mt * sy + 2 * mt * t * cy + t * t * ey,
  };
}

export function DebtGraph({ members, edges, variant }: Props) {
  const width = 460;
  const height = 320;
  const cx = width / 2;
  const cy = height / 2;
  const r = Math.min(width, height) * 0.34;
  const nodeR = 23;

  const indexMap = new Map<string, number>();
  const positions = new Map<string, { x: number; y: number; angle: number }>();
  members.forEach((m, i) => {
    const angle = (2 * Math.PI * i) / Math.max(members.length, 1) - Math.PI / 2;
    indexMap.set(m.userId, i);
    positions.set(m.userId, {
      x: cx + r * Math.cos(angle),
      y: cy + r * Math.sin(angle),
      angle,
    });
  });

  const strokeColor = variant === 'simplified' ? '#0f766e' : '#94a3b8';
  const labelBg = variant === 'simplified' ? '#ecfdf5' : '#f8fafc';
  const labelColor = variant === 'simplified' ? '#0f766e' : '#334155';
  const markerId = `arrow-${variant}`;

  const placedLabels: Array<{ x: number; y: number }> = [];

  return (
    <svg viewBox={`0 0 ${width} ${height}`} style={{ width: '100%', height: 'auto', display: 'block' }}>
      <defs>
        <marker
          id={markerId}
          viewBox="0 0 10 10"
          refX="8.5"
          refY="5"
          markerWidth="6.5"
          markerHeight="6.5"
          orient="auto-start-reverse"
        >
          <path d="M 0 1.5 L 9.5 5 L 0 8.5 z" fill={strokeColor} />
        </marker>
      </defs>

      {edges.length === 0 && (
        <g>
          <rect
            x={cx - 56}
            y={cy - 20}
            width="112"
            height="40"
            rx="10"
            fill="#f8fafc"
            stroke="#e2e8f0"
            strokeWidth="1"
          />
          <text x={cx} y={cy - 3} textAnchor="middle" fill="#0f766e" fontSize="12" fontWeight="700">
            All settled
          </text>
          <text x={cx} y={cy + 12} textAnchor="middle" fill="#64748b" fontSize="10.5" fontWeight="500">
            0 transfers
          </text>
        </g>
      )}

      {/* Draw edges first so amount pills sit cleanly above every line */}
      {edges.map((edge, idx) => {
        const from = positions.get(edge.fromUserId);
        const to = positions.get(edge.toUserId);
        if (!from || !to) return null;

        const dx = to.x - from.x;
        const dy = to.y - from.y;
        const dist = Math.hypot(dx, dy) || 1;
        const ux = dx / dist;
        const uy = dy / dist;

        const sx = from.x + ux * (nodeR + 3);
        const sy = from.y + uy * (nodeR + 3);
        const ex = to.x - ux * (nodeR + 6);
        const ey = to.y - uy * (nodeR + 6);

        const i1 = indexMap.get(edge.fromUserId) ?? 0;
        const i2 = indexMap.get(edge.toUserId) ?? 0;
        const ringDiff = Math.abs(i1 - i2);
        const isDiagonal = members.length >= 4 && ringDiff > 1 && ringDiff < members.length - 1;

        // Curve diagonals outward slightly differently so crossing lines separate cleanly
        const curveOffset = isDiagonal ? (idx % 2 === 0 ? 22 : -22) : variant === 'raw' ? 16 : 0;
        const mx = (sx + ex) / 2 - uy * curveOffset;
        const my = (sy + ey) / 2 + ux * curveOffset;

        return (
          <path
            key={`edge-${edge.fromUserId}-${edge.toUserId}-${idx}`}
            d={`M ${sx} ${sy} Q ${mx} ${my} ${ex} ${ey}`}
            fill="none"
            stroke={strokeColor}
            strokeWidth={variant === 'simplified' ? 2.2 : 1.5}
            strokeDasharray={variant === 'raw' ? '4 3' : undefined}
            markerEnd={`url(#${markerId})`}
          />
        );
      })}

      {/* Draw non-overlapping amount pills on a dedicated layer above edges */}
      {edges.map((edge, idx) => {
        const from = positions.get(edge.fromUserId);
        const to = positions.get(edge.toUserId);
        if (!from || !to) return null;

        const dx = to.x - from.x;
        const dy = to.y - from.y;
        const dist = Math.hypot(dx, dy) || 1;
        const ux = dx / dist;
        const uy = dy / dist;

        const sx = from.x + ux * (nodeR + 3);
        const sy = from.y + uy * (nodeR + 3);
        const ex = to.x - ux * (nodeR + 6);
        const ey = to.y - uy * (nodeR + 6);

        const i1 = indexMap.get(edge.fromUserId) ?? 0;
        const i2 = indexMap.get(edge.toUserId) ?? 0;
        const ringDiff = Math.abs(i1 - i2);
        const isDiagonal = members.length >= 4 && ringDiff > 1 && ringDiff < members.length - 1;

        const curveOffset = isDiagonal ? (idx % 2 === 0 ? 22 : -22) : variant === 'raw' ? 16 : 0;
        const mx = (sx + ex) / 2 - uy * curveOffset;
        const my = (sy + ey) / 2 + ux * curveOffset;

        // Place crossing diagonal pills away from center so no corners touch
        let t = isDiagonal ? (idx % 2 === 0 ? 0.24 : 0.76) : 0.5;
        let pt = quadPoint(sx, sy, mx, my, ex, ey, t);
        if (placedLabels.some((p) => Math.hypot(p.x - pt.x, p.y - pt.y) < 54)) {
          const candidates = [0.22, 0.78, 0.34, 0.66];
          for (const ct of candidates) {
            const testPt = quadPoint(sx, sy, mx, my, ex, ey, ct);
            if (!placedLabels.some((p) => Math.hypot(p.x - testPt.x, p.y - testPt.y) < 52)) {
              pt = testPt;
              break;
            }
          }
        }
        placedLabels.push(pt);

        const hasPaise = edge.amountPaise % 100 !== 0;
        const label = hasPaise
          ? `₹${(edge.amountPaise / 100).toFixed(2)}`
          : `₹${Math.round(edge.amountPaise / 100)}`;
        const pillW = Math.max(46, label.length * 7 + 12);

        return (
          <g key={`pill-${edge.fromUserId}-${edge.toUserId}-${idx}`}>
            <rect
              x={pt.x - pillW / 2}
              y={pt.y - 9.5}
              width={pillW}
              height="19"
              rx="9.5"
              fill={labelBg}
              stroke={strokeColor}
              strokeWidth="0.9"
            />
            <text
              x={pt.x}
              y={pt.y + 3.5}
              textAnchor="middle"
              fontSize="10"
              fontWeight="600"
              fontFamily="JetBrains Mono, monospace"
              fill={labelColor}
            >
              {label}
            </text>
          </g>
        );
      })}

      {/* Place member name radially outside the ring so interior edges/arrows never cross labels */}
      {members.map((m) => {
        const pos = positions.get(m.userId);
        if (!pos) return null;
        const ring = m.netBalancePaise > 0 ? '#059669' : m.netBalancePaise < 0 ? '#dc2626' : '#cbd5e1';

        const cosA = Math.cos(pos.angle);
        const sinA = Math.sin(pos.angle);
        const labelOffset = Math.abs(sinA) > 0.65 ? nodeR + 14 : nodeR + 10;
        const lx = cosA * labelOffset;
        const ly = sinA * labelOffset + (sinA > 0.65 ? 2 : sinA < -0.65 ? -2 : 4);
        const anchor = Math.abs(cosA) < 0.35 ? 'middle' : cosA > 0 ? 'start' : 'end';

        return (
          <g key={m.userId} transform={`translate(${pos.x}, ${pos.y})`}>
            <circle r={nodeR} fill="#ffffff" stroke={ring} strokeWidth="2.5" />
            <text textAnchor="middle" y="4" fontSize="11.5" fontWeight="700" fill="#0f172a">
              {m.avatarInitials}
            </text>
            <text x={lx} y={ly} textAnchor={anchor} fontSize="10.5" fontWeight="600" fill="#334155">
              {m.name.split(' ')[0]}
            </text>
            <title>
              {m.name}: {formatINR(m.netBalancePaise)}
            </title>
          </g>
        );
      })}
    </svg>
  );
}
