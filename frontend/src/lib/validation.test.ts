import { describe, expect, it } from 'vitest';
import { ageOn, isValidAccountNumber, passwordProblems, PATTERNS } from './validation';

describe('isValidAccountNumber (Luhn)', () => {
  it('accepts account numbers the backend generates', () => {
    expect(isValidAccountNumber('10000000017')).toBe(true);
    expect(isValidAccountNumber('10000000033')).toBe(true);
  });

  it('catches a single mistyped digit and a swap of adjacent digits', () => {
    expect(isValidAccountNumber('10000000018')).toBe(false);
    expect(isValidAccountNumber('10000000071')).toBe(false);
  });

  it('requires exactly 11 digits', () => {
    expect(isValidAccountNumber('1000000017')).toBe(false);
    expect(isValidAccountNumber('1000000001a')).toBe(false);
  });
});

describe('passwordProblems', () => {
  it('passes a strong password', () => {
    expect(passwordProblems('Str0ng@Pass')).toEqual([]);
  });

  it('lists everything that is missing', () => {
    expect(passwordProblems('weak')).toEqual(['8 to 72 characters', 'an upper-case letter', 'a digit', 'a symbol']);
  });
});

describe('patterns and age', () => {
  it('validates PAN and Indian mobile numbers', () => {
    expect(PATTERNS.pan.test('ABCDE1234F')).toBe(true);
    expect(PATTERNS.pan.test('ABCD1234F')).toBe(false);
    expect(PATTERNS.phone.test('9876543210')).toBe(true);
    expect(PATTERNS.phone.test('5876543210')).toBe(false);
  });

  it('computes age with the birthday not yet reached', () => {
    expect(ageOn('1960-12-15', new Date(2026, 11, 14))).toBe(65);
    expect(ageOn('1960-12-14', new Date(2026, 11, 14))).toBe(66);
  });
});
