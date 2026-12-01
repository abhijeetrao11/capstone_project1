# DisasterMesh System Architecture

DisasterMesh is an offline-first emergency communication platform designed to deliver SOS alerts when cellular data and internet infrastructure are unavailable.

## High-Level Topology

```
[Emergency User Device A] --(BLE DMESH1)--> [Relay Device B] --(BLE DMESH1)--> [Area Admin / Gateway Device C]
       |                                                                                |
   Room SQLite                                                                    (Internet / HTTPS)
   (AES-256-GCM)                                                                        v
                                                                           [Vercel Serverless Express API]
                                                                                        |
                                                                                [PostgreSQL (Prisma)]
                                                                                        |
                                                                           [Main Admin Web Dashboard]
```

## Components

1. **Android Application (`android-app/`, `com.disastermesh.app`)**
   - **MVVM + Repository** architecture (`MainViewModel` -> `SosRepository`).
   - **Local Persistence**: Room SQLite (`sos_alerts`, `seen_packets`, `relay_acks`) guarantees SOS alerts are never lost when connectivity drops.
   - **Location**: Fused Location Provider (`LocationHelper`) captures latitude, longitude, and horizontal accuracy.
   - **BLE Mesh**: `BleMeshManager` + `BleMeshCodec` + `MeshRelayForegroundService` provide peer discovery, advertising, GATT transfer, chunk fragmentation/reassembly, and multi-hop store-and-forward.
   - **Security**: `DisasterCrypto` encrypts SOS payloads with Hybrid ECIES + AES-256-GCM and signs envelopes with an ECDSA P-256 device key.

2. **Serverless Backend API (`backend/`)**
   - Node.js + Express (`src/app.js`) wrapped for Vercel Serverless Functions (`api/index.js`, `vercel.json`).
   - Persistent PostgreSQL storage via Prisma ORM (`prisma/schema.prisma`) with 6 tables:
     - `users`
     - `devices`
     - `sos_alerts`
     - `alert_acknowledgements`
     - `device_syncs`
     - `audit_logs`
   - Stateless JWT authentication for administrators (`MAIN_ADMIN`, `AREA_ADMIN`) and registered devices.

3. **Main Admin Web Dashboard (`admin-dashboard/`)**
   - React + Vite + Tailwind CSS + Leaflet interactive GPS map.
   - Real-time / 10-second auto-refreshing metrics, alert table, filtering (search, status, area code, date range), alert detail modal, acknowledgement workflow, Area Admin account management, and CSV/JSON export.

## Operational Modes

### Online Mode
1. User captures GPS and submits an SOS (max 20 words).
2. Android encrypts the payload and stores it immediately in Room.
3. App sends `POST /api/sos` over HTTPS.
4. Backend decrypts and validates the payload, persists it in PostgreSQL, and marks it `DELIVERED`.
5. Main Admin / Area Admin acknowledges the alert; the device receives the status via `/api/sync/pending`.

### Offline Mode
1. Android stores the encrypted SOS in Room (`QUEUED`).
2. `MeshRelayForegroundService` advertises the DisasterMesh GATT service UUID and scans for nearby participating devices.
3. Device A transfers chunked `DMESH1` frames to Device B (`hopCount: 0 -> 1`).
4. Device B stores the opaque ciphertext in Room (without being able to read the plaintext) and forwards it to Device C (`hopCount: 1 -> 2`).
5. Any node that regains internet uploads all queued alerts via `POST /api/sync` and pulls acknowledgements via `GET /api/sync/pending`, propagating ACKs back across BLE hops.
