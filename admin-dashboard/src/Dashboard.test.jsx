import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { DashboardPage } from './pages/DashboardPage';
import { api } from './services/api';

vi.mock('./components/AlertMap', () => ({
  AlertMap: ({ alerts }) => (
    <div data-testid="mock-map">Map markers: {alerts.length}</div>
  )
}));

describe('DashboardPage', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('displays clear empty state when no alerts are available', async () => {
    vi.spyOn(api, 'getDashboardStats').mockResolvedValue({
      serverStatus: 'online',
      stats: {
        totalAlerts: 0,
        activeAlerts: 0,
        acknowledgedAlerts: 0,
        pendingAlerts: 0,
        multiHopAlerts: 0,
        registeredDevicesCount: 0
      },
      latestAlert: null
    });
    vi.spyOn(api, 'getAlerts').mockResolvedValue({ alerts: [] });
    vi.spyOn(api, 'getDevices').mockResolvedValue({ devices: [] });
    vi.spyOn(api, 'getAreaAdmins').mockResolvedValue({ areaAdmins: [] });

    render(
      <DashboardPage
        token="test-token"
        user={{ id: '1', name: 'Main Admin', role: 'MAIN_ADMIN' }}
        onLogout={() => {}}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('No SOS alerts available')).toBeInTheDocument();
    });
  });

  it('renders actual alert records retrieved from backend API', async () => {
    const sampleAlert = {
      alertId: '11111111-1111-4111-8111-111111111111',
      senderId: 'android-node-42',
      relayedByDeviceId: 'android-relay-7',
      message: 'Emergency! Bridge collapsed near Sector North.',
      latitude: 37.7749,
      longitude: -122.4194,
      locationAccuracy: 9.5,
      areaCode: 'SECTOR-NORTH',
      hopCount: 2,
      deliveryStatus: 'DELIVERED',
      acknowledgementStatus: 'PENDING',
      createdTimestamp: '2026-12-01T12:00:00.000Z',
      receivedTimestamp: '2026-12-01T12:01:00.000Z',
      expirationTimestamp: '2026-12-02T12:00:00.000Z',
      encryptedPayload: 'eyJ2IjoxfQ=='
    };

    vi.spyOn(api, 'getDashboardStats').mockResolvedValue({
      serverStatus: 'online',
      stats: {
        totalAlerts: 1,
        activeAlerts: 1,
        acknowledgedAlerts: 0,
        pendingAlerts: 1,
        multiHopAlerts: 1,
        registeredDevicesCount: 2
      },
      latestAlert: sampleAlert
    });
    vi.spyOn(api, 'getAlerts').mockResolvedValue({ alerts: [sampleAlert] });
    vi.spyOn(api, 'getDevices').mockResolvedValue({ devices: [] });
    vi.spyOn(api, 'getAreaAdmins').mockResolvedValue({ areaAdmins: [] });

    render(
      <DashboardPage
        token="test-token"
        user={{ id: '1', name: 'Main Admin', role: 'MAIN_ADMIN' }}
        onLogout={() => {}}
      />
    );

    await waitFor(() => {
      expect(screen.getAllByText('Emergency! Bridge collapsed near Sector North.').length).toBeGreaterThanOrEqual(1);
    });
    expect(screen.getByTestId('mock-map')).toHaveTextContent('Map markers: 1');
    expect(screen.getByText('2 hops')).toBeInTheDocument();
  });
});
