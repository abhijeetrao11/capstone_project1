import React, { useEffect, useRef } from 'react';
import L from 'leaflet';

export function AlertMap({ alerts, selectedAlertId, onSelectAlert }) {
  const mapContainerRef = useRef(null);
  const mapInstanceRef = useRef(null);
  const markersLayerRef = useRef(null);

  useEffect(() => {
    if (!mapContainerRef.current || mapInstanceRef.current) return;

    const map = L.map(mapContainerRef.current, {
      center: [20, 0],
      zoom: 2,
      zoomControl: true
    });

    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      attribution: '&copy; OpenStreetMap contributors',
      maxZoom: 19
    }).addTo(map);

    markersLayerRef.current = L.layerGroup().addTo(map);
    mapInstanceRef.current = map;

    return () => {
      map.remove();
      mapInstanceRef.current = null;
      markersLayerRef.current = null;
    };
  }, []);

  useEffect(() => {
    const map = mapInstanceRef.current;
    const layer = markersLayerRef.current;
    if (!map || !layer) return;

    layer.clearLayers();

    const validAlerts = alerts.filter(
      (a) =>
        typeof a.latitude === 'number' &&
        typeof a.longitude === 'number' &&
        !Number.isNaN(a.latitude) &&
        !Number.isNaN(a.longitude)
    );

    if (validAlerts.length === 0) {
      return;
    }

    const bounds = [];

    validAlerts.forEach((alert) => {
      const isPending = alert.acknowledgementStatus === 'PENDING';
      const isSelected = alert.alertId === selectedAlertId;
      const color = isPending ? '#f43f5e' : '#10b981';

      const marker = L.circleMarker([alert.latitude, alert.longitude], {
        radius: isSelected ? 12 : 9,
        color: isSelected ? '#ffffff' : color,
        weight: isSelected ? 3 : 2,
        fillColor: color,
        fillOpacity: 0.85
      });

      const popupHtml = `
        <div style="min-width:180px;color:#0f172a;">
          <div style="font-weight:700;margin-bottom:4px;">${escapeHtml(alert.acknowledgementStatus)} SOS</div>
          <div style="font-size:12px;margin-bottom:4px;">${escapeHtml(alert.message)}</div>
          <div style="font-size:11px;color:#475569;">
            Sender: ${escapeHtml(alert.senderId)}<br/>
            Hops: ${alert.hopCount} | Acc: ${alert.locationAccuracy != null ? `${Math.round(alert.locationAccuracy)}m` : 'N/A'}
          </div>
        </div>
      `;

      marker.bindPopup(popupHtml);
      marker.on('click', () => {
        if (onSelectAlert) onSelectAlert(alert);
      });

      marker.addTo(layer);
      bounds.push([alert.latitude, alert.longitude]);
    });

    if (bounds.length === 1) {
      map.setView(bounds[0], 13);
    } else if (bounds.length > 1) {
      map.fitBounds(bounds, { padding: [36, 36], maxZoom: 14 });
    }
  }, [alerts, selectedAlertId, onSelectAlert]);

  return (
    <div className="relative h-80 w-full overflow-hidden rounded-xl border border-slate-800 bg-slate-900">
      <div ref={mapContainerRef} className="h-full w-full z-0" />
      {alerts.length === 0 && (
        <div className="pointer-events-none absolute inset-0 z-10 flex items-center justify-center bg-slate-950/60">
          <p className="rounded-lg border border-slate-800 bg-slate-900/90 px-4 py-2 text-sm text-slate-300">
            No SOS coordinates to display on map
          </p>
        </div>
      )}
    </div>
  );
}

function escapeHtml(value) {
  return String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}
