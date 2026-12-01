import React, { useCallback, useEffect, useState } from 'react';
import {
  Radio,
  RefreshCw,
  LogOut,
  AlertTriangle,
  CheckCircle2,
  Clock,
  Activity,
  Download,
  MapPin,
  Search,
  Eye,
  Users,
  Smartphone,
  LayoutDashboard
} from 'lucide-react';
import { api } from '../services/api';
import { exportAlertsToCsv, exportAlertsToJson } from '../services/export';
import { StatCard } from '../components/StatCard';
import { AckStatusBadge, DeliveryStatusBadge } from '../components/StatusBadge';
import { AlertMap } from '../components/AlertMap';
import { AlertDetailModal } from '../components/AlertDetailModal';
import { AreaAdminPanel } from '../components/AreaAdminPanel';
import { DevicesPanel } from '../components/DevicesPanel';

export function DashboardPage({ token, user, onLogout }) {
  const [activeTab, setActiveTab] = useState('overview');
  const [serverOnline, setServerOnline] = useState(true);
  const [statsData, setStatsData] = useState(null);
  const [alerts, setAlerts] = useState([]);
  const [devices, setDevices] = useState([]);
  const [areaAdmins, setAreaAdmins] = useState([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [selectedAlert, setSelectedAlert] = useState(null);
  const [acknowledging, setAcknowledging] = useState(false);
  const [error, setError] = useState('');

  // Filters
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [areaFilter, setAreaFilter] = useState('');
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');

  const fetchData = useCallback(
    async (isManual = false) => {
      if (isManual) setRefreshing(true);
      try {
        const [dashRes, alertsRes, devicesRes] = await Promise.all([
          api.getDashboardStats(token),
          api.getAlerts(token, {
            search: search || undefined,
            acknowledgementStatus: statusFilter || undefined,
            areaCode: areaFilter || undefined,
            from: fromDate ? new Date(fromDate).toISOString() : undefined,
            to: toDate ? new Date(`${toDate}T23:59:59`).toISOString() : undefined,
            limit: 100
          }),
          api.getDevices(token)
        ]);

        setStatsData(dashRes);
        setAlerts(alertsRes.alerts || []);
        setDevices(devicesRes.devices || []);
        setServerOnline(true);
        setError('');

        if (user.role === 'MAIN_ADMIN') {
          const adminsRes = await api.getAreaAdmins(token);
          setAreaAdmins(adminsRes.areaAdmins || []);
        }
      } catch (err) {
        if (err.status === 401) {
          onLogout();
          return;
        }
        setServerOnline(false);
        setError(err.message || 'Failed to retrieve dashboard data from server');
      } finally {
        setLoading(false);
        setRefreshing(false);
      }
    },
    [token, user.role, search, statusFilter, areaFilter, fromDate, toDate, onLogout]
  );

  useEffect(() => {
    fetchData(false);
  }, [fetchData]);

  useEffect(() => {
    if (!autoRefresh) return undefined;
    const interval = setInterval(() => {
      fetchData(false);
    }, 10000);
    return () => clearInterval(interval);
  }, [autoRefresh, fetchData]);

  const handleAcknowledge = async (alertId, body) => {
    setAcknowledging(true);
    try {
      const result = await api.acknowledgeAlert(token, alertId, body);
      setSelectedAlert(result.alert);
      await fetchData(false);
    } catch (err) {
      setError(err.message || 'Failed to acknowledge alert');
    } finally {
      setAcknowledging(false);
    }
  };

  const handleCreateAreaAdmin = async (payload) => {
    await api.createAreaAdmin(token, payload);
    await fetchData(false);
  };

  const handleToggleAreaAdmin = async (admin) => {
    await api.updateAreaAdmin(token, admin.id, { isActive: !admin.isActive });
    await fetchData(false);
  };

  const stats = statsData?.stats || {
    totalAlerts: 0,
    activeAlerts: 0,
    acknowledgedAlerts: 0,
    pendingAlerts: 0,
    multiHopAlerts: 0,
    registeredDevicesCount: 0
  };

  const latestAlert = statsData?.latestAlert || null;

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100">
      {/* Top Navbar */}
      <header className="sticky top-0 z-30 border-b border-slate-800 bg-slate-950/90 backdrop-blur">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-4 py-3 sm:px-6">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-rose-600/20 text-rose-400 ring-1 ring-rose-500/40">
              <Radio className="h-5 w-5" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <span className="text-lg font-bold tracking-tight text-white">DisasterMesh</span>
                <span
                  className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-xs font-semibold ${
                    serverOnline
                      ? 'bg-emerald-500/15 text-emerald-300'
                      : 'bg-rose-500/15 text-rose-300'
                  }`}
                >
                  <span
                    className={`h-1.5 w-1.5 rounded-full ${
                      serverOnline ? 'bg-emerald-400' : 'bg-rose-400'
                    }`}
                  />
                  Server {serverOnline ? 'Online' : 'Offline'}
                </span>
              </div>
              <p className="text-xs text-slate-400">
                {user.name} • <span className="font-semibold text-sky-300">{user.role}</span>
                {user.areaCode ? ` (${user.areaCode})` : ''}
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <label className="flex cursor-pointer items-center gap-1.5 rounded-lg border border-slate-800 bg-slate-900 px-3 py-1.5 text-xs text-slate-300">
              <input
                type="checkbox"
                checked={autoRefresh}
                onChange={(e) => setAutoRefresh(e.target.checked)}
                className="accent-rose-500"
              />
              Auto-refresh (10s)
            </label>

            <button
              onClick={() => fetchData(true)}
              disabled={refreshing}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-slate-800 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${refreshing ? 'animate-spin' : ''}`} />
              Refresh
            </button>

            <button
              onClick={onLogout}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-medium text-rose-300 hover:bg-rose-950/40"
            >
              <LogOut className="h-3.5 w-3.5" />
              Sign Out
            </button>
          </div>
        </div>

        {/* Navigation Tabs */}
        <div className="mx-auto flex max-w-7xl gap-1 px-4 sm:px-6">
          <button
            onClick={() => setActiveTab('overview')}
            className={`inline-flex items-center gap-1.5 border-b-2 px-4 py-2.5 text-xs font-semibold transition ${
              activeTab === 'overview'
                ? 'border-rose-500 text-white'
                : 'border-transparent text-slate-400 hover:text-slate-200'
            }`}
          >
            <LayoutDashboard className="h-4 w-4" />
            SOS Operations
          </button>
          <button
            onClick={() => setActiveTab('devices')}
            className={`inline-flex items-center gap-1.5 border-b-2 px-4 py-2.5 text-xs font-semibold transition ${
              activeTab === 'devices'
                ? 'border-rose-500 text-white'
                : 'border-transparent text-slate-400 hover:text-slate-200'
            }`}
          >
            <Smartphone className="h-4 w-4" />
            Mesh Devices ({devices.length})
          </button>
          {user.role === 'MAIN_ADMIN' && (
            <button
              onClick={() => setActiveTab('admins')}
              className={`inline-flex items-center gap-1.5 border-b-2 px-4 py-2.5 text-xs font-semibold transition ${
                activeTab === 'admins'
                  ? 'border-rose-500 text-white'
                  : 'border-transparent text-slate-400 hover:text-slate-200'
              }`}
            >
              <Users className="h-4 w-4" />
              Area Admins ({areaAdmins.length})
            </button>
          )}
        </div>
      </header>

      <main className="mx-auto max-w-7xl space-y-6 px-4 py-6 sm:px-6">
        {error && (
          <div className="rounded-xl border border-rose-500/40 bg-rose-950/40 px-4 py-3 text-sm text-rose-200">
            {error}
          </div>
        )}

        {activeTab === 'overview' && (
          <>
            {/* Metrics Row */}
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <StatCard
                title="Total SOS Alerts"
                value={stats.totalAlerts}
                subtitle={`${stats.multiHopAlerts} received via BLE multi-hop`}
                icon={AlertTriangle}
                tone="slate"
              />
              <StatCard
                title="Active Alerts"
                value={stats.activeAlerts}
                subtitle="Unexpired & awaiting response"
                icon={Activity}
                tone="rose"
              />
              <StatCard
                title="Pending Alerts"
                value={stats.pendingAlerts}
                subtitle="Not yet acknowledged"
                icon={Clock}
                tone="amber"
              />
              <StatCard
                title="Acknowledged Alerts"
                value={stats.acknowledgedAlerts}
                subtitle={`${stats.registeredDevicesCount} registered devices`}
                icon={CheckCircle2}
                tone="emerald"
              />
            </div>

            {/* Latest Alert Highlight */}
            <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <span className="text-xs font-semibold uppercase tracking-wider text-rose-400">
                    Latest Incoming SOS Alert
                  </span>
                  {latestAlert ? (
                    <div className="mt-1">
                      <p className="text-base font-semibold text-white">{latestAlert.message}</p>
                      <p className="mt-1 text-xs text-slate-400">
                        Sender: <span className="font-mono">{latestAlert.senderId}</span> • GPS:{' '}
                        {latestAlert.latitude.toFixed(5)}, {latestAlert.longitude.toFixed(5)} •{' '}
                        Hops: {latestAlert.hopCount} •{' '}
                        {new Date(latestAlert.createdTimestamp).toLocaleString()}
                      </p>
                    </div>
                  ) : (
                    <p className="mt-1 text-sm text-slate-400">
                      No SOS alerts have been received yet.
                    </p>
                  )}
                </div>
                {latestAlert && (
                  <div className="flex items-center gap-2">
                    <AckStatusBadge status={latestAlert.acknowledgementStatus} />
                    <button
                      onClick={() => setSelectedAlert(latestAlert)}
                      className="rounded-lg bg-slate-800 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-700"
                    >
                      Inspect Latest
                    </button>
                  </div>
                )}
              </div>
            </div>

            {/* Map + Filters */}
            <div className="space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="flex items-center gap-2 text-base font-semibold text-white">
                  <MapPin className="h-4 w-4 text-rose-400" />
                  Live Emergency GPS Map
                </h2>
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => exportAlertsToCsv(alerts)}
                    disabled={alerts.length === 0}
                    className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-slate-800 disabled:opacity-40"
                  >
                    <Download className="h-3.5 w-3.5" />
                    Export CSV
                  </button>
                  <button
                    onClick={() => exportAlertsToJson(alerts)}
                    disabled={alerts.length === 0}
                    className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-slate-800 disabled:opacity-40"
                  >
                    <Download className="h-3.5 w-3.5" />
                    Export JSON
                  </button>
                </div>
              </div>

              <AlertMap
                alerts={alerts}
                selectedAlertId={selectedAlert?.alertId}
                onSelectAlert={setSelectedAlert}
              />
            </div>

            {/* Filters Bar */}
            <div className="grid grid-cols-1 gap-3 rounded-xl border border-slate-800 bg-slate-900/80 p-4 sm:grid-cols-2 lg:grid-cols-5">
              <div className="relative lg:col-span-2">
                <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-500" />
                <input
                  type="text"
                  value={search}
                  onChange={(e) => setSearch(e.target.value)}
                  placeholder="Search message, sender device ID, or alert ID..."
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 py-2 pl-9 pr-3 text-xs text-white placeholder-slate-500 focus:border-rose-500 focus:outline-none"
                />
              </div>

              <select
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value)}
                aria-label="Filter by acknowledgement status"
                className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white focus:border-rose-500 focus:outline-none"
              >
                <option value="">All Statuses</option>
                <option value="PENDING">Pending</option>
                <option value="ACKNOWLEDGED">Acknowledged</option>
                <option value="RESOLVED">Resolved</option>
              </select>

              <input
                type="text"
                value={areaFilter}
                onChange={(e) => setAreaFilter(e.target.value)}
                placeholder="Area code (e.g. SECTOR-NORTH)"
                className="rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs uppercase text-white placeholder-slate-500 focus:border-rose-500 focus:outline-none"
              />

              <div className="flex gap-2">
                <input
                  type="date"
                  value={fromDate}
                  onChange={(e) => setFromDate(e.target.value)}
                  aria-label="From date"
                  className="w-1/2 rounded-lg border border-slate-700 bg-slate-950 px-2 py-2 text-xs text-white focus:border-rose-500 focus:outline-none"
                />
                <input
                  type="date"
                  value={toDate}
                  onChange={(e) => setToDate(e.target.value)}
                  aria-label="To date"
                  className="w-1/2 rounded-lg border border-slate-700 bg-slate-950 px-2 py-2 text-xs text-white focus:border-rose-500 focus:outline-none"
                />
              </div>
            </div>

            {/* Alerts Table */}
            <div className="rounded-xl border border-slate-800 bg-slate-900/80 p-5">
              <h2 className="text-base font-semibold text-white">
                Recent SOS Alerts ({alerts.length})
              </h2>

              {loading ? (
                <p className="py-10 text-center text-sm text-slate-400">
                  Loading SOS alerts from server...
                </p>
              ) : alerts.length === 0 ? (
                <div className="py-12 text-center">
                  <p className="text-sm font-medium text-slate-300">No SOS alerts available</p>
                  <p className="mt-1 text-xs text-slate-500">
                    Incoming alerts from DisasterMesh Android devices will appear here automatically.
                  </p>
                </div>
              ) : (
                <div className="mt-4 overflow-x-auto">
                  <table className="w-full text-left text-sm">
                    <thead>
                      <tr className="border-b border-slate-800 text-xs uppercase text-slate-400">
                        <th className="py-2.5 pr-3">Status</th>
                        <th className="py-2.5 pr-3">Emergency Message</th>
                        <th className="py-2.5 pr-3">Sender / Device</th>
                        <th className="py-2.5 pr-3">Location</th>
                        <th className="py-2.5 pr-3">Hops</th>
                        <th className="py-2.5 pr-3">Timestamp</th>
                        <th className="py-2.5 text-right">Actions</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-800/70">
                      {alerts.map((alert) => (
                        <tr key={alert.alertId} className="hover:bg-slate-800/30">
                          <td className="py-3 pr-3">
                            <div className="flex flex-col gap-1">
                              <AckStatusBadge status={alert.acknowledgementStatus} />
                              <DeliveryStatusBadge status={alert.deliveryStatus} />
                            </div>
                          </td>
                          <td className="max-w-xs py-3 pr-3 font-medium text-white">
                            {alert.message}
                            {alert.areaCode && (
                              <span className="mt-1 block font-mono text-xs text-sky-400">
                                {alert.areaCode}
                              </span>
                            )}
                          </td>
                          <td className="py-3 pr-3 font-mono text-xs text-slate-300">
                            {alert.senderId}
                            {alert.relayedByDeviceId && (
                              <span className="block text-slate-500">
                                via {alert.relayedByDeviceId}
                              </span>
                            )}
                          </td>
                          <td className="py-3 pr-3 font-mono text-xs text-slate-300">
                            {alert.latitude.toFixed(4)}, {alert.longitude.toFixed(4)}
                            {alert.locationAccuracy != null && (
                              <span className="block text-slate-500">
                                ±{Math.round(alert.locationAccuracy)}m
                              </span>
                            )}
                          </td>
                          <td className="py-3 pr-3 text-xs text-slate-300">
                            {alert.hopCount === 0 ? 'Direct' : `${alert.hopCount} hops`}
                          </td>
                          <td className="py-3 pr-3 text-xs text-slate-400">
                            {new Date(alert.createdTimestamp).toLocaleString()}
                          </td>
                          <td className="py-3 text-right">
                            <div className="inline-flex gap-1.5">
                              <button
                                onClick={() => setSelectedAlert(alert)}
                                className="inline-flex items-center gap-1 rounded-lg border border-slate-700 px-2.5 py-1 text-xs text-slate-200 hover:bg-slate-800"
                              >
                                <Eye className="h-3.5 w-3.5" />
                                Details
                              </button>
                              {alert.acknowledgementStatus === 'PENDING' && (
                                <button
                                  onClick={() =>
                                    handleAcknowledge(alert.alertId, {
                                      status: 'ACKNOWLEDGED',
                                      notes: 'Acknowledged from Operations Dashboard'
                                    })
                                  }
                                  className="rounded-lg bg-emerald-600 px-2.5 py-1 text-xs font-semibold text-white hover:bg-emerald-500"
                                >
                                  Ack
                                </button>
                              )}
                            </div>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </>
        )}

        {activeTab === 'devices' && <DevicesPanel devices={devices} />}

        {activeTab === 'admins' && user.role === 'MAIN_ADMIN' && (
          <AreaAdminPanel
            areaAdmins={areaAdmins}
            onCreate={handleCreateAreaAdmin}
            onToggleActive={handleToggleAreaAdmin}
          />
        )}
      </main>

      <AlertDetailModal
        alert={selectedAlert}
        onClose={() => setSelectedAlert(null)}
        onAcknowledge={handleAcknowledge}
        acknowledging={acknowledging}
      />
    </div>
  );
}
