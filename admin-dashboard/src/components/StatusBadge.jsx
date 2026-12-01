import React from 'react';

const ACK_STYLES = {
  PENDING: 'bg-rose-500/15 text-rose-300 border-rose-500/40',
  ACKNOWLEDGED: 'bg-emerald-500/15 text-emerald-300 border-emerald-500/40',
  RESOLVED: 'bg-sky-500/15 text-sky-300 border-sky-500/40'
};

const DELIVERY_STYLES = {
  QUEUED: 'bg-amber-500/15 text-amber-300 border-amber-500/40',
  MESH_FORWARDED: 'bg-purple-500/15 text-purple-300 border-purple-500/40',
  SENT_ONLINE: 'bg-sky-500/15 text-sky-300 border-sky-500/40',
  DELIVERED: 'bg-blue-500/15 text-blue-300 border-blue-500/40',
  ACKNOWLEDGED: 'bg-emerald-500/15 text-emerald-300 border-emerald-500/40',
  EXPIRED: 'bg-slate-600/20 text-slate-400 border-slate-600/40'
};

export function AckStatusBadge({ status }) {
  const cls = ACK_STYLES[status] || 'bg-slate-700 text-slate-300 border-slate-600';
  return (
    <span className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold border ${cls}`}>
      {status}
    </span>
  );
}

export function DeliveryStatusBadge({ status }) {
  const cls = DELIVERY_STYLES[status] || 'bg-slate-700 text-slate-300 border-slate-600';
  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded-md text-xs font-medium border ${cls}`}>
      {status}
    </span>
  );
}
