import { useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useNavigate } from 'react-router';
import { fieldError, toProblem } from '../../api/errors';
import type { ApiProblem } from '../../api/errors';
import { useAuth } from '../../auth/AuthContext';
import { Alert, Button, TextField } from '../../components/ui';
import { parseAmount } from '../../lib/money';
import { PATTERNS, ageOn, passwordProblems } from '../../lib/validation';
import { AuthShell } from './AuthShell';

interface Form {
  fullName: string;
  email: string;
  phone: string;
  pan: string;
  dateOfBirth: string;
  monthlyIncome: string;
  password: string;
}

const EMPTY: Form = { fullName: '', email: '', phone: '', pan: '', dateOfBirth: '', monthlyIncome: '', password: '' };

/** Client-side checks mirror the server's, field by field; the server stays the authority. */
function validate(form: Form): Partial<Record<keyof Form, string>> {
  const errors: Partial<Record<keyof Form, string>> = {};
  if (form.fullName.trim().length < 2 || !PATTERNS.name.test(form.fullName.trim())) {
    errors.fullName = 'Letters, spaces, dots, apostrophes and hyphens only';
  }
  if (!PATTERNS.email.test(form.email.trim())) errors.email = 'Enter a valid email';
  if (!PATTERNS.phone.test(form.phone.trim())) errors.phone = '10-digit Indian mobile number';
  if (!PATTERNS.pan.test(form.pan.trim())) errors.pan = 'Format ABCDE1234F';
  if (!form.dateOfBirth) errors.dateOfBirth = 'Required';
  else if (ageOn(form.dateOfBirth) < 18) errors.dateOfBirth = 'You must be at least 18';
  const income = parseAmount(form.monthlyIncome, { min: 0, max: 100_000_000 });
  if (!income.ok) errors.monthlyIncome = income.error;
  const pw = passwordProblems(form.password);
  if (pw.length) errors.password = `Needs ${pw.join(', ')}`;
  return errors;
}

export function RegisterPage() {
  const { register } = useAuth();
  const navigate = useNavigate();
  const [form, setForm] = useState<Form>(EMPTY);
  const [touched, setTouched] = useState(false);
  const [problem, setProblem] = useState<ApiProblem | null>(null);
  const [pending, setPending] = useState(false);
  const errors = validate(form);
  const show = (field: keyof Form) => (touched ? errors[field] : undefined) ?? fieldError(problem, field);

  const set = (field: keyof Form) => (e: { target: { value: string } }) =>
    setForm((f) => ({ ...f, [field]: e.target.value }));

  async function onSubmit(event: FormEvent) {
    event.preventDefault();
    setTouched(true);
    if (Object.keys(errors).length) return;
    setPending(true);
    setProblem(null);
    try {
      await register({
        fullName: form.fullName.trim(),
        email: form.email.trim(),
        phone: form.phone.trim(),
        pan: form.pan.trim().toUpperCase(),
        dateOfBirth: form.dateOfBirth,
        monthlyIncome: Number(form.monthlyIncome.replaceAll(',', '')),
        password: form.password,
      });
      navigate('/accounts', { replace: true, state: { welcome: true } });
    } catch (e) {
      setProblem(toProblem(e));
    } finally {
      setPending(false);
    }
  }

  return (
    <AuthShell title="Open your VaultBank account"
               subtitle={<>Already a customer? <Link to="/login" className="font-medium text-indigo-600 hover:underline">Sign in</Link></>}>
      <form onSubmit={onSubmit} className="grid grid-cols-1 gap-4 sm:grid-cols-2" noValidate>
        <div className="sm:col-span-2">
          <TextField label="Full name" autoComplete="name" value={form.fullName} onChange={set('fullName')} error={show('fullName')} />
        </div>
        <div className="sm:col-span-2">
          <TextField label="Email" type="email" autoComplete="email" value={form.email} onChange={set('email')} error={show('email')} />
        </div>
        <TextField label="Mobile number" inputMode="numeric" autoComplete="tel-national" maxLength={10}
                   value={form.phone} onChange={set('phone')} error={show('phone')} />
        <TextField label="PAN" value={form.pan} maxLength={10} onChange={set('pan')} error={show('pan')} className="uppercase"
                   hint="Demo bureau: digits 0300–0900 set your credit score (ABCDE0780F → 780)" />
        <TextField label="Date of birth" type="date" value={form.dateOfBirth} onChange={set('dateOfBirth')} error={show('dateOfBirth')} />
        <TextField label="Monthly income (₹)" inputMode="decimal" value={form.monthlyIncome} onChange={set('monthlyIncome')}
                   error={show('monthlyIncome')} />
        <div className="sm:col-span-2">
          <TextField label="Password" type="password" autoComplete="new-password" value={form.password}
                     onChange={set('password')} error={show('password')}
                     hint="At least 8 characters with upper- and lower-case letters, a digit and a symbol" />
        </div>
        {problem && !problem.fieldErrors.length && <div className="sm:col-span-2"><Alert tone="error">{problem.message}</Alert></div>}
        <div className="sm:col-span-2">
          <Button type="submit" loading={pending} className="w-full">Create account</Button>
        </div>
      </form>
    </AuthShell>
  );
}
