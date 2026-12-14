import type { Page } from '../../api/types';
import { Button } from './Button';

export function Pagination({ page, onChange }: { page: Page<unknown>; onChange: (page: number) => void }) {
  if (page.totalPages <= 1) return null;
  return (
    <div className="mt-4 flex items-center justify-between text-sm text-slate-600">
      <span>
        Page {page.page + 1} of {page.totalPages} · {page.totalElements.toLocaleString('en-IN')} results
      </span>
      <div className="flex gap-2">
        <Button variant="secondary" size="sm" disabled={page.first} onClick={() => onChange(page.page - 1)}>Previous</Button>
        <Button variant="secondary" size="sm" disabled={page.last} onClick={() => onChange(page.page + 1)}>Next</Button>
      </div>
    </div>
  );
}
