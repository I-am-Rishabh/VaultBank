import type { ReactNode } from 'react';

export function AuthShell({ title, subtitle, children }: { title: string; subtitle: ReactNode; children: ReactNode }) {
  return (
    <div className="flex min-h-screen">
      <div className="hidden flex-1 flex-col justify-between bg-gradient-to-br from-slate-900 via-indigo-950 to-indigo-800 p-12 text-white lg:flex">
        <div className="flex items-center gap-2">
          <img src="/vault.svg" alt="" className="h-9 w-9" />
          <span className="text-xl font-bold">VaultBank</span>
        </div>
        <div>
          <p className="text-3xl font-bold leading-tight">Banking that adds up,<br />to the last paisa.</p>
          <p className="mt-4 max-w-md text-indigo-200">
            Double-entry ledger, instant transfers, fixed deposits and loans, built like a real core banking system.
          </p>
        </div>
        <p className="text-xs text-indigo-300">Demo application. Not a real bank.</p>
      </div>
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md">
          <h1 className="text-2xl font-bold text-slate-900">{title}</h1>
          <p className="mt-1 text-sm text-slate-500">{subtitle}</p>
          <div className="mt-8">{children}</div>
        </div>
      </div>
    </div>
  );
}
