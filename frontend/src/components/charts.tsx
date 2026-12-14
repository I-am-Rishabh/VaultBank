import {
  Area, AreaChart, Bar, BarChart, CartesianGrid, Cell, Legend, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis,
} from 'recharts';
import type { Installment } from '../api/types';
import { formatDate, formatINR, formatINRCompact } from '../lib/format';

const PALETTE = ['#4f46e5', '#10b981', '#f59e0b', '#0ea5e9', '#ec4899', '#64748b'];
const money = (value: unknown) => formatINR(Number(value));

export function BalanceTrendChart({ points }: { points: Array<{ at: string; balance: number }> }) {
  return (
    <ResponsiveContainer width="100%" height={240}>
      <AreaChart data={points} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
        <defs>
          <linearGradient id="balanceFill" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#4f46e5" stopOpacity={0.3} />
            <stop offset="100%" stopColor="#4f46e5" stopOpacity={0} />
          </linearGradient>
        </defs>
        <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e2e8f0" />
        <XAxis dataKey="at" tickFormatter={(v: string) => formatDate(v)} tick={{ fontSize: 11 }} minTickGap={30} />
        <YAxis tickFormatter={(v: number) => formatINRCompact(v)} tick={{ fontSize: 11 }} width={64} />
        <Tooltip formatter={money} labelFormatter={(v) => formatDate(String(v))} />
        <Area type="stepAfter" dataKey="balance" name="Balance" stroke="#4f46e5" strokeWidth={2} fill="url(#balanceFill)" />
      </AreaChart>
    </ResponsiveContainer>
  );
}

export function DonutChart({ slices, currency = true }: { slices: Array<{ name: string; value: number }>; currency?: boolean }) {
  const data = slices.filter((s) => s.value > 0);
  return (
    <ResponsiveContainer width="100%" height={240}>
      <PieChart>
        <Pie data={data} dataKey="value" nameKey="name" innerRadius={55} outerRadius={85} paddingAngle={2}>
          {data.map((slice, i) => <Cell key={slice.name} fill={PALETTE[i % PALETTE.length]} />)}
        </Pie>
        <Tooltip formatter={(v) => (currency ? money(v) : String(v))} />
        <Legend iconType="circle" wrapperStyle={{ fontSize: 12 }} />
      </PieChart>
    </ResponsiveContainer>
  );
}

/** Each EMI split into principal and interest: interest shrinks as the balance falls. */
export function AmortizationChart({ schedule }: { schedule: Installment[] }) {
  return (
    <ResponsiveContainer width="100%" height={260}>
      <BarChart data={schedule} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
        <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e2e8f0" />
        <XAxis dataKey="number" tick={{ fontSize: 11 }} label={{ value: 'EMI #', position: 'insideBottomRight', offset: -2, fontSize: 11 }} />
        <YAxis tickFormatter={(v: number) => formatINRCompact(v)} tick={{ fontSize: 11 }} width={64} />
        <Tooltip formatter={money} labelFormatter={(v) => `EMI ${String(v)}`} />
        <Legend wrapperStyle={{ fontSize: 12 }} />
        <Bar dataKey="principal" name="Principal" stackId="emi" fill="#4f46e5" />
        <Bar dataKey="interest" name="Interest" stackId="emi" fill="#f59e0b" />
      </BarChart>
    </ResponsiveContainer>
  );
}

export function SimpleBarChart({ data, currency = true }: { data: Array<{ name: string; value: number }>; currency?: boolean }) {
  return (
    <ResponsiveContainer width="100%" height={220}>
      <BarChart data={data} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
        <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#e2e8f0" />
        <XAxis dataKey="name" tick={{ fontSize: 11 }} />
        <YAxis tickFormatter={(v: number) => (currency ? formatINRCompact(v) : String(v))} tick={{ fontSize: 11 }}
               width={64} allowDecimals={!currency ? false : undefined} />
        <Tooltip formatter={(v) => (currency ? money(v) : String(v))} />
        <Bar dataKey="value" radius={[4, 4, 0, 0]}>
          {data.map((d, i) => <Cell key={d.name} fill={PALETTE[i % PALETTE.length]} />)}
        </Bar>
      </BarChart>
    </ResponsiveContainer>
  );
}
