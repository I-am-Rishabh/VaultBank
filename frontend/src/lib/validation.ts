// Mirrors the backend's Bean Validation rules so most mistakes are caught before a round trip.
// The server remains the authority: its field errors are shown too.

export const PATTERNS = {
  name: /^[A-Za-z][A-Za-z .'-]*$/,
  phone: /^[6-9]\d{9}$/,
  pan: /^[A-Za-z]{5}\d{4}[A-Za-z]$/,
  email: /^[^\s@]+@[^\s@]+\.[^\s@]+$/,
  accountNumber: /^\d{11}$/,
};

export function passwordProblems(password: string): string[] {
  const problems: string[] = [];
  if (password.length < 8 || password.length > 72) problems.push('8 to 72 characters');
  if (!/[a-z]/.test(password)) problems.push('a lower-case letter');
  if (!/[A-Z]/.test(password)) problems.push('an upper-case letter');
  if (!/\d/.test(password)) problems.push('a digit');
  if (!/[^A-Za-z0-9]/.test(password)) problems.push('a symbol');
  if (/[^\x20-\x7E]/.test(password)) problems.push('only standard keyboard characters');
  return problems;
}

/** Luhn check, the same algorithm the backend uses for VaultBank account numbers. */
export function isValidAccountNumber(value: string): boolean {
  if (!PATTERNS.accountNumber.test(value)) return false;
  let sum = 0;
  for (let i = 0; i < value.length; i++) {
    let digit = Number(value[value.length - 1 - i]);
    if (i % 2 === 1) {
      digit *= 2;
      if (digit > 9) digit -= 9;
    }
    sum += digit;
  }
  return sum % 10 === 0;
}

export function ageOn(dateOfBirth: string, today = new Date()): number {
  const dob = new Date(`${dateOfBirth}T00:00:00`);
  let age = today.getFullYear() - dob.getFullYear();
  const beforeBirthday = today.getMonth() < dob.getMonth()
    || (today.getMonth() === dob.getMonth() && today.getDate() < dob.getDate());
  if (beforeBirthday) age--;
  return age;
}
