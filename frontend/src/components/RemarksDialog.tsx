import { useState } from 'react';
import { ProblemAlert } from './QueryState';
import { Button, Modal, TextField } from './ui';

/**
 * Asks an admin for the reason behind a decision. The backend requires it and writes it to
 * the audit log, so the UI makes it impossible to skip.
 */
export function RemarksDialog({ open, title, confirmLabel, tone = 'primary', pending, error, onConfirm, onClose }: {
  open: boolean;
  title: string;
  confirmLabel: string;
  tone?: 'primary' | 'danger' | 'success';
  pending: boolean;
  error: unknown;
  onConfirm: (remarks: string) => void;
  onClose: () => void;
}) {
  const [remarks, setRemarks] = useState('');
  const trimmed = remarks.trim();
  return (
    <Modal open={open} title={title} onClose={() => { setRemarks(''); onClose(); }}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); if (trimmed) onConfirm(trimmed); }}>
        <TextField label="Reason (recorded in the audit log)" value={remarks} maxLength={500} autoFocus
                   onChange={(e) => setRemarks(e.target.value)} placeholder="e.g. Verified with the customer by phone" />
        <ProblemAlert error={error} />
        <div className="flex justify-end gap-2">
          <Button variant="secondary" onClick={() => { setRemarks(''); onClose(); }}>Cancel</Button>
          <Button type="submit" variant={tone} loading={pending} disabled={!trimmed}>{confirmLabel}</Button>
        </div>
      </form>
    </Modal>
  );
}
