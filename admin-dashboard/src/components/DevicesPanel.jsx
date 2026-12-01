import React from 'react';
import { Smartphone, CheckCircle, XCircle } from 'lucide-react';

export function DevicesPanel({ devices }) {
  return (
    <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-5">
      <div className="flex items-center gap-2">
        <Smartphone className="h-5 w-5 text-emerald-400" />
        <h3 className="text-base font-semibold text-white">
          Participating Mesh Devices ({devices.length})
        </h3>
      </div>
      <p className="mt-1 text-xs text-slate-400">
        Android nodes registered with ECDSA P-256 device identities for online SOS and BLE relay.
      </p>

      <div className="mt-4 overflow-x-auto">
        {devices.length === 0 ? (
          <p className="py-8 text-center text-sm text-slate-400">
            No devices have registered with the server yet.
          </p>
        ) : (
          <table className="w-full text-left text-sm">
            <thead>
              <tr className="border-b border-slate-800 text-xs uppercase text-slate-400">
                <th className="py-2.5 pr-3">Device Name</th>
                <th className="py-2.5 pr-3">Device ID</th>
                <th className="py-2.5 pr-3">Role</th>
                <th className="py-2.5 pr-3">Area</th>
                <th className="py-2.5 pr-3">Auth Status</th>
                <th className="py-2.5 pr-3">Syncs</th>
                <th className="py-2.5">Last Seen</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800/70">
              {devices.map((d) => (
                <tr key={d.id}>
                  <td className="py-3 pr-3 font-medium text-white">{d.deviceName}</td>
                  <td className="py-3 pr-3 font-mono text-xs text-slate-300">{d.deviceId}</td>
                  <td className="py-3 pr-3">
                    <span className="rounded bg-slate-800 px-2 py-0.5 text-xs text-slate-200">
                      {d.role}
                    </span>
                  </td>
                  <td className="py-3 pr-3 font-mono text-xs text-slate-300">
                    {d.areaCode || '—'}
                  </td>
                  <td className="py-3 pr-3">
                    {d.isAuthorized ? (
                      <span className="inline-flex items-center gap-1 text-xs text-emerald-400">
                        <CheckCircle className="h-3.5 w-3.5" /> Authorized
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 text-xs text-rose-400">
                        <XCircle className="h-3.5 w-3.5" /> Revoked
                      </span>
                    )}
                  </td>
                  <td className="py-3 pr-3 text-slate-300">{d._count?.syncs ?? 0}</td>
                  <td className="py-3 text-xs text-slate-400">
                    {new Date(d.lastSeenAt).toLocaleString()}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}
