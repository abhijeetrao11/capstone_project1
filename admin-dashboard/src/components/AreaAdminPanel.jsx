import React, { useState } from 'react';
import { UserPlus, Shield, Power } from 'lucide-react';

export function AreaAdminPanel({ areaAdmins, onCreate, onToggleActive }) {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [areaCode, setAreaCode] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setSubmitting(true);
    try {
      await onCreate({ name, email, password, areaCode });
      setName('');
      setEmail('');
      setPassword('');
      setAreaCode('');
    } catch (err) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
      <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-5">
        <div className="flex items-center gap-2">
          <UserPlus className="h-5 w-5 text-rose-400" />
          <h3 className="text-base font-semibold text-white">Create Area Admin</h3>
        </div>
        <p className="mt-1 text-xs text-slate-400">
          Assign local responders to manage alerts in a specific sector.
        </p>

        {error && (
          <div className="mt-3 rounded-lg border border-rose-500/40 bg-rose-950/40 px-3 py-2 text-xs text-rose-200">
            {error}
          </div>
        )}

        <form onSubmit={handleSubmit} className="mt-4 space-y-3">
          <div>
            <label className="block text-xs font-medium text-slate-300">Full Name</label>
            <input
              type="text"
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Sector East Coordinator"
              className="mt-1 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white focus:border-rose-500 focus:outline-none"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-300">Email</label>
            <input
              type="email"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="area.east@disastermesh.org"
              className="mt-1 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white focus:border-rose-500 focus:outline-none"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-300">Area Code</label>
            <input
              type="text"
              required
              value={areaCode}
              onChange={(e) => setAreaCode(e.target.value)}
              placeholder="SECTOR-EAST"
              className="mt-1 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm uppercase text-white focus:border-rose-500 focus:outline-none"
            />
          </div>
          <div>
            <label className="block text-xs font-medium text-slate-300">Temporary Password</label>
            <input
              type="password"
              required
              minLength={8}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Min 8 characters"
              className="mt-1 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white focus:border-rose-500 focus:outline-none"
            />
          </div>
          <button
            type="submit"
            disabled={submitting}
            className="w-full rounded-lg bg-rose-600 px-4 py-2 text-sm font-semibold text-white hover:bg-rose-500 disabled:opacity-50"
          >
            {submitting ? 'Creating...' : 'Create Area Admin'}
          </button>
        </form>
      </div>

      <div className="lg:col-span-2 rounded-xl border border-slate-800 bg-slate-900/80 p-5">
        <div className="flex items-center gap-2">
          <Shield className="h-5 w-5 text-sky-400" />
          <h3 className="text-base font-semibold text-white">
            Area Admin Accounts ({areaAdmins.length})
          </h3>
        </div>

        <div className="mt-4 overflow-x-auto">
          {areaAdmins.length === 0 ? (
            <p className="py-8 text-center text-sm text-slate-400">No Area Admins configured.</p>
          ) : (
            <table className="w-full text-left text-sm">
              <thead>
                <tr className="border-b border-slate-800 text-xs uppercase text-slate-400">
                  <th className="py-2.5 pr-3">Name</th>
                  <th className="py-2.5 pr-3">Email</th>
                  <th className="py-2.5 pr-3">Area</th>
                  <th className="py-2.5 pr-3">Status</th>
                  <th className="py-2.5 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {areaAdmins.map((admin) => (
                  <tr key={admin.id}>
                    <td className="py-3 pr-3 font-medium text-white">{admin.name}</td>
                    <td className="py-3 pr-3 text-slate-300">{admin.email}</td>
                    <td className="py-3 pr-3">
                      <span className="rounded bg-slate-800 px-2 py-0.5 font-mono text-xs text-sky-300">
                        {admin.areaCode || 'UNASSIGNED'}
                      </span>
                    </td>
                    <td className="py-3 pr-3">
                      <span
                        className={`rounded-full px-2 py-0.5 text-xs font-medium ${
                          admin.isActive
                            ? 'bg-emerald-500/15 text-emerald-300'
                            : 'bg-slate-700 text-slate-400'
                        }`}
                      >
                        {admin.isActive ? 'Active' : 'Disabled'}
                      </span>
                    </td>
                    <td className="py-3 text-right">
                      <button
                        onClick={() => onToggleActive(admin)}
                        className="inline-flex items-center gap-1 rounded-lg border border-slate-700 px-2.5 py-1 text-xs text-slate-300 hover:bg-slate-800"
                      >
                        <Power className="h-3.5 w-3.5" />
                        {admin.isActive ? 'Disable' : 'Enable'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      </div>
    </div>
  );
}
