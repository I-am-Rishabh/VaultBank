import { useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { toProblem } from '../../api/errors';
import { useAuth } from '../../auth/AuthContext';
import { Alert, Button, TextField } from '../../components/ui';
import { AuthShell } from './AuthShell';

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [pending, setPending] = useState(false);

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setPending(true);
    setError(null);
    try {
      const user = await login(email.trim(), password);
      const from = (location.state as { from?: string } | null)?.from;
      navigate(from ?? (user.role === 'ADMIN' ? '/admin' : '/'), { replace: true });
    } catch (e) {
      setError(toProblem(e).message);
    } finally {
      setPending(false);
    }
  }

  return (
    <AuthShell title="Sign in" subtitle={<>New to VaultBank? <Link to="/register" className="font-medium text-indigo-600 hover:underline">Open an account</Link></>}>
      <form onSubmit={onSubmit} className="space-y-4" noValidate>
        <TextField label="Email" type="email" autoComplete="email" required value={email}
                   onChange={(e) => setEmail(e.target.value)} />
        <TextField label="Password" type="password" autoComplete="current-password" required value={password}
                   onChange={(e) => setPassword(e.target.value)} />
        {error && <Alert tone="error">{error}</Alert>}
        <Button type="submit" loading={pending} disabled={!email || !password} className="w-full">Sign in</Button>
      </form>
      <div className="mt-6 rounded-lg bg-slate-100 p-3 text-xs text-slate-600">
        <p className="font-semibold">Demo admin</p>
        <p>admin@vaultbank.com / Admin@123</p>
      </div>
    </AuthShell>
  );
}
