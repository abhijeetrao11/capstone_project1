import React from 'react';

export function StatCard({ title, value, subtitle, icon: Icon, tone = 'slate' }) {
  const toneClasses = {
    rose: 'border-rose-500/30 bg-rose-950/20 text-rose-400',
    amber: 'border-amber-500/30 bg-amber-950/20 text-amber-400',
    emerald: 'border-emerald-500/30 bg-emerald-950/20 text-emerald-400',
    sky: 'border-sky-500/30 bg-sky-950/20 text-sky-400',
    slate: 'border-slate-800 bg-slate-900/70 text-slate-300'
  };

  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4 shadow-sm">
      <div className="flex items-start justify-between">
        <div>
          <p className="text-xs font-medium uppercase tracking-wider text-slate-400">{title}</p>
          <p className="mt-2 text-3xl font-bold text-white">{value}</p>
          {subtitle && <p className="mt-1 text-xs text-slate-400">{subtitle}</p>}
        </div>
        {Icon && (
          <div className={`rounded-lg border p-2.5 ${toneClasses[tone] || toneClasses.slate}`}>
            <Icon className="h-5 w-5" />
          </div>
        )}
      </div>
    </div>
  );
}
