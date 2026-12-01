# DisasterMesh REST API Documentation

Base URL: Configurable (`https://<your-backend>.vercel.app` in production, `http://localhost:4000` in local dev).

All responses use a consistent JSON envelope:
```json
{
  "success": true,
  "data": { ... }
}
```
Error responses:
```json
{
  "success": false,
  "error": {
    "code": "ERROR_CODE",
    "message": "Human readable explanation"
  }
}
```

## Authentication Headers
- **Admin Users (`MAIN_ADMIN`, `AREA_ADMIN`)**: `Authorization: Bearer <user_jwt>`
- **Participating Devices**: `Authorization: Bearer <device_jwt>` or `X-Device-Token: <device_jwt>`

---

## Endpoints

### Health & Public Crypto
- `GET /api/health`
  - Public. Verifies Express + live PostgreSQL connectivity (`SELECT 1`).
  - `200 OK`: `{ status: "ok", database: "connected", serverTime, uptimeSeconds }`
- `GET /api/crypto/public-key`
  - Public. Returns `{ algorithm, serverPublicKey, areaPublicKey }`.

### Authentication
- `POST /api/auth/login`
  - Body: `{ email, password }`
  - `200 OK`: `{ token, user: { id, email, name, role, areaCode }, crypto: { serverPublicKey, areaPublicKey, areaPrivateKey? } }`
  - `areaPrivateKey` is returned only to authenticated `AREA_ADMIN` / `MAIN_ADMIN` accounts over HTTPS.
- `GET /api/auth/me` *(Requires User JWT)*
  - Returns current authenticated user profile.

### Device Management
- `POST /api/devices/register`
  - Body: `{ deviceId, deviceName, publicKey, role: "EMERGENCY_USER" | "AREA_ADMIN", areaCode? }`
  - Note: Registering with `role: "AREA_ADMIN"` requires an authenticated `AREA_ADMIN` or `MAIN_ADMIN` JWT (`403 Forbidden` otherwise).
  - `201 Created`: `{ device, deviceToken, crypto }`
- `GET /api/devices` *(Requires `MAIN_ADMIN` or `AREA_ADMIN`)*
  - Returns registered mesh devices (`AREA_ADMIN` scoped to their `areaCode`).

### SOS Alerts
- `POST /api/sos` *(Requires Device Token or User JWT)*
  - Body: `{ alertId (UUID), senderId, relayedByDeviceId?, encryptedPayload, senderSignature?, areaCode?, createdTimestamp, hopCount, expirationTimestamp? }`
  - Decrypts AES-256-GCM envelope, validates 20-word limit & GPS bounds, verifies ECDSA signature if device is registered.
  - Duplicate protection: If `alertId` already exists, returns `200 OK` with `{ alert, duplicate: true }`. New alerts return `201 Created` with `{ alert, duplicate: false }`.
- `GET /api/alerts` *(Requires Device Token or User JWT)*
  - Query params: `status`, `acknowledgementStatus`, `areaCode`, `from`, `to`, `search`, `limit`, `offset`.
  - RBAC:
    - `MAIN_ADMIN`: All alerts.
    - `AREA_ADMIN`: Alerts matching their `areaCode` (or unassigned `areaCode: null`).
    - `EMERGENCY_USER` / `Device`: Only their own alerts.
- `GET /api/alerts/:id` *(Requires Device Token or User JWT)*
  - Looks up by `alertId` or internal `id`, enforcing RBAC scope.
- `POST /api/alerts/:id/acknowledge` *(Requires `MAIN_ADMIN` or `AREA_ADMIN`)*
  - Body: `{ status?: "ACKNOWLEDGED" | "RESOLVED", notes? }`
  - Records `AlertAcknowledgement`, updates `SosAlert`, writes `AuditLog`.

### Synchronisation
- `POST /api/sync` *(Requires Device Token or User JWT)*
  - Body: `{ deviceId, alerts: [ ...SosSubmitRequest ] }`
  - Batch ingests offline/relayed alerts, skips duplicates, records `DeviceSync`, returns `{ uploadedCount, duplicatesSkipped, results, acknowledgedAlerts }`.
- `GET /api/sync/pending` *(Requires Device Token or User JWT)*
  - Query params: `deviceId?`, `since?`
  - Returns `{ serverTime, acknowledgedAlerts, expiredAlertIds, crypto }` for alerts originated or relayed by the device.

### Admin Dashboard & Area Admin Management
- `GET /api/admin/dashboard` *(Requires `MAIN_ADMIN` or `AREA_ADMIN`)*
  - Returns aggregate counts (`totalAlerts`, `activeAlerts`, `acknowledgedAlerts`, `pendingAlerts`, `multiHopAlerts`, `registeredDevicesCount`, `recentSyncsCount`) and `latestAlert`.
- `GET /api/admin/area-admins` *(Requires `MAIN_ADMIN`)*
- `POST /api/admin/area-admins` *(Requires `MAIN_ADMIN`)*
  - Body: `{ email, password, name, areaCode }`
- `PATCH /api/admin/area-admins/:id` *(Requires `MAIN_ADMIN`)*
  - Body: `{ isActive?, areaCode?, name? }`
