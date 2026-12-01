export function exportAlertsToCsv(alerts) {
  const headers = [
    'Alert ID',
    'Sender Device ID',
    'Relayed By',
    'Message',
    'Latitude',
    'Longitude',
    'Accuracy (m)',
    'Area Code',
    'Hop Count',
    'Delivery Status',
    'Acknowledgement Status',
    'Created Timestamp',
    'Received Timestamp',
    'Expiration Timestamp'
  ];

  const escapeCsv = (val) => {
    if (val === null || val === undefined) return '';
    const str = String(val).replace(/"/g, '""');
    return `"${str}"`;
  };

  const rows = alerts.map((a) =>
    [
      a.alertId,
      a.senderId,
      a.relayedByDeviceId || '',
      a.message,
      a.latitude,
      a.longitude,
      a.locationAccuracy ?? '',
      a.areaCode || '',
      a.hopCount,
      a.deliveryStatus,
      a.acknowledgementStatus,
      a.createdTimestamp,
      a.receivedTimestamp,
      a.expirationTimestamp
    ]
      .map(escapeCsv)
      .join(',')
  );

  const csvContent = [headers.join(','), ...rows].join('\n');
  triggerDownload(csvContent, `disastermesh-alerts-${Date.now()}.csv`, 'text/csv;charset=utf-8;');
}

export function exportAlertsToJson(alerts) {
  const jsonContent = JSON.stringify(alerts, null, 2);
  triggerDownload(
    jsonContent,
    `disastermesh-alerts-${Date.now()}.json`,
    'application/json;charset=utf-8;'
  );
}

function triggerDownload(content, filename, mimeType) {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.setAttribute('download', filename);
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  URL.revokeObjectURL(url);
}
