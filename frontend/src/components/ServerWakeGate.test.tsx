import { act, render, screen } from '@testing-library/react';
import { AxiosError } from 'axios';
import type { AxiosResponse } from 'axios';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api } from '../api/client';
import { ServerWakeGate } from './ServerWakeGate';

function httpError(status: number) {
  return new AxiosError('failed', String(status), undefined, undefined, { status } as AxiosResponse);
}

describe('ServerWakeGate', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('renders the app straight away when the API answers', async () => {
    vi.spyOn(api, 'get').mockResolvedValue({ data: {} });
    render(<ServerWakeGate><p>the app</p></ServerWakeGate>);

    await act(async () => { await vi.advanceTimersByTimeAsync(0); });

    expect(screen.getByText('the app')).toBeInTheDocument();
    expect(screen.queryByText(/waking up/i)).not.toBeInTheDocument();
  });

  it('shows the wake-up screen while the server is down, then opens the app', async () => {
    const get = vi.spyOn(api, 'get')
      .mockRejectedValueOnce(new AxiosError('Network Error'))   // nothing listening yet
      .mockRejectedValueOnce(httpError(503))                    // the host says "starting"
      .mockResolvedValue({ data: {} });
    render(<ServerWakeGate><p>the app</p></ServerWakeGate>);

    await act(async () => { await vi.advanceTimersByTimeAsync(3_000); });
    expect(screen.getByText(/waking up the vaultbank server/i)).toBeInTheDocument();
    expect(screen.queryByText('the app')).not.toBeInTheDocument();

    await act(async () => { await vi.advanceTimersByTimeAsync(10_000); });
    expect(screen.getByText('the app')).toBeInTheDocument();
    expect(get).toHaveBeenCalledTimes(3);
  });

  it('treats a 4xx as "up": the server is running, it just refused this request', async () => {
    vi.spyOn(api, 'get').mockRejectedValue(httpError(401));
    render(<ServerWakeGate><p>the app</p></ServerWakeGate>);

    await act(async () => { await vi.advanceTimersByTimeAsync(0); });

    expect(screen.getByText('the app')).toBeInTheDocument();
  });
});
