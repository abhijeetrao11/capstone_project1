import React, { useState } from 'react';
import { X, MapPin, ShieldCheck, Radio, Clock, CheckCircle2 } from 'lucide-react';
import { AckStatusBadge, DeliveryStatusBadge } from './StatusBadge';

export function AlertDetailModal({ alert, onClose, onAcknowledge, acknowledging }) {
  const [notes, setNotes] = useState('');
  const [status, setStatus] = useState('ACKNOWLEDGED');

  if (!alert) return null;

  const handleSubmit = async (e) => {
    e.preventDefault();
    await onAcknowledge(alert.alertId, { notes, status });
    setNotes('');
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-2xl border border-slate-700 bg-slate-900 p-6 shadow-2xl">
        <div className="flex items-start justify-between gap-4 border-b border-slate-800 pb-4">
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <AckStatusBadge status={alert.acknowledgementStatus} />
              <DeliveryStatusBadge status={alert.deliveryStatus} />
              <span className="rounded bg-slate-800 px-2 py-0.5 font-mono text-xs text-slate-300">
                {alert.hopCount === 0 ? 'Direct Upload' : `${alert.hopCount} BLE Hops`}
              </span>
            </div>
            <h2 className="mt-2 text-lg font-bold text-white">SOS Alert Details</h2>
            <p className="font-mono text-xs text-slate-400">ID: {alert.alertId}</p>
          </div>
          <button
            onClick={onClose}
            className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-800 hover:text-white"
            aria-label="Close alert details"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="mt-4 space-y-4">
          <div className="rounded-xl border border-rose-500/30 bg-rose-950/20 p-4">
            <p className="text-xs font-semibold uppercase tracking-wider text-rose-300">
              Emergency Message
            </p>
            <p className="mt-1 text-base font-medium text-white">{alert.message}</p>
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <div className="rounded-xl border border-slate-800 bg-slate-950/60 p-3">
              <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
                <MapPin className="h-4 w-4 text-sky-400" />
                GPS Location
              </div>
              <p className="mt-1 font-mono text-sm text-white">
                {alert.latitude.toFixed(6)}, {alert.longitude.toFixed(6)}
              </p>
              <p className="mt-0.5 text-xs text-slate-400">
                Accuracy:{' '}
                {alert.locationAccuracy != null ? `±${Math.round(alert.locationAccuracy)} m` : 'N/A'}
                {alert.areaCode ? ` • Area: ${alert.areaCode}` : ''}
              </p>
            </div>

            <div className="rounded-xl border border-slate-800 bg-slate-950/60 p-3">
              <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
                <Radio className="h-4 w-4 text-purple-400" />
                Device & Relay Chain
              </div>
              <p className="mt-1 font-mono text-xs text-white">Sender: {alert.senderId}</p>
              <p className="mt-0.5 font-mono text-xs text-slate-400">
                Relayed By: {alert.relayedByDeviceId || 'Direct (Internet)'}
              </p>
            </div>

            <div className="rounded-xl border border-slate-800 bg-slate-950/60 p-3 sm:col-span-2">
              <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
                <Clock className="h-4 w-4 text-amber-400" />
                Timeline
              </div>
              <div className="mt-1 grid grid-cols-1 gap-1 text-xs text-slate-300 sm:grid-cols-3">
                <div>Created: {new Date(alert.createdTimestamp).toLocaleString()}</div>
                <div>Received: {new Date(alert.receivedTimestamp).toLocaleString()}</div>
                <div>Expires: {new Date(alert.expirationTimestamp).toLocaleString()}</div>
              </div>
            </div>
          </div>

          <div className="rounded-xl border border-slate-800 bg-slate-950/60 p-3">
            <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
              <ShieldCheck className="h-4 w-4 text-emerald-400" />
              Cryptographic Envelope (AES-256-GCM + ECDH P-256)
            </div>
            <p className="mt-1 truncate font-mono text-xs text-slate-400">
              {alert.encryptedPayload}
            </p>
          </div>

          {alert.acknowledgements && alert.acknowledgements.length > 0 && (
            <div className="rounded-xl border border-emerald-500/30 bg-emerald-950/15 p-3">
              <p className="text-xs font-semibold uppercase tracking-wider text-emerald-300">
                Acknowledgement History
              </p>
              <ul className="mt-2 space-y-2">
                {alert.acknowledgements.map((ack) => (
                  <li key={ack.id} className="text-xs text-slate-300">
                    <span className="font-semibold text-white">
                      {ack.acknowledgedBy?.name || ack.acknowledgedByRole}
                    </span>{' '}
                    ({ack.acknowledgedByRole}) at{' '}
                    {new Date(ack.acknowledgedAt).toLocaleString()}
                    {ack.notes && <p className="mt-0.5 text-slate-400">Note: {ack.notes}</p>}
                  </li>
                ))}
              </ul>
            </div>
          )}

          {alert.acknowledgementStatus !== 'RESOLVED' && (
            <form onSubmit={handleSubmit} className="rounded-xl border border-slate-800 bg-slate-950 p-4">
              <p className="text-sm font-semibold text-white">Acknowledge / Update Response</p>
              <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-3">
                <select
                  value={status}
                  onChange={(e) => setStatus(e.target.value)}
                  className="rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white focus:border-rose-500 focus:outline-none"
                >
                  <option value="ACKNOWLEDGED">Acknowledge</option>
                  <option value="RESOLVED">Mark Resolved</option>
                </select>
                <input
                  type="text"
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                  placeholder="Responder dispatch notes (optional)"
                  className="sm:col-span-2 rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white placeholder-slate-500 focus:border-rose-500 focus:outline-none"
                />
              </div>
              <div className="mt-3 flex justify-end">
                <button
                  type="submit"
                  disabled={acknowledging}
                  className="inline-flex items-center gap-2 rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-500 disabled:opacity-50"
                >
                  <CheckCircle2 className="h-4 w-4" />
                  {acknowledging ? 'Saving...' : 'Confirm Acknowledgement'}
                </button>
              </div>
            </form>
          )}
        </div>
      </div>
    </div>
  );
}
