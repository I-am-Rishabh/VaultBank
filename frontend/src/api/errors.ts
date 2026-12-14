import { isAxiosError } from 'axios';
import type { ApiErrorBody, FieldViolation } from './types';

export interface ApiProblem {
  status: number | null;
  message: string;
  fieldErrors: FieldViolation[];
}

/** Turns anything thrown by an API call into a message a customer can read. */
export function toProblem(error: unknown): ApiProblem {
  if (isAxiosError<ApiErrorBody>(error)) {
    const body = error.response?.data;
    if (body && typeof body === 'object' && 'message' in body) {
      return { status: body.status, message: body.message, fieldErrors: body.fieldErrors ?? [] };
    }
    if (!error.response) {
      return { status: null, message: 'Cannot reach VaultBank. Check your connection and try again.', fieldErrors: [] };
    }
    return { status: error.response.status, message: `Request failed (${error.response.status})`, fieldErrors: [] };
  }
  return { status: null, message: error instanceof Error ? error.message : 'Something went wrong', fieldErrors: [] };
}

export function fieldError(problem: ApiProblem | null, field: string): string | undefined {
  return problem?.fieldErrors.find((f) => f.field === field)?.message;
}
