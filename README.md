# DisasterMesh — Emergency Communication & Disaster Management System

DisasterMesh is an offline-first emergency SOS communication platform built for natural disasters and cellular/internet blackouts. Nearby Android devices form an encrypted Bluetooth Low Energy (BLE) multi-hop store-and-forward mesh until any internet-connected node synchronises alerts to a serverless Node.js/PostgreSQL backend and Main Admin Command Dashboard.

## Repository Structure

```
DisasterMesh/
├── android-app/          # Kotlin + Jetpack Compose Android app (minSdk 26)
├── backend/              # Vercel-ready Express.js + Prisma + PostgreSQL API
├── admin-dashboard/      # React + Vite + Tailwind + Leaflet Main Admin Dashboard
└── docs/
    ├── architecture.md
    ├── api-documentation.md
    ├── bluetooth-protocol.md
    ├── security-model.md
    ├── setup-guide.md
    └── progress.md
```

## Key Capabilities

- **Online & Offline SOS Creation**: Captures Fused Location Provider GPS coordinates + accuracy, enforces a 20-word SOS message limit with live word counter, generates UUID `alertId`, persists immediately to Room SQLite, sends online if connected, and falls back to BLE mesh automatically.
- **Custom BLE Multi-Hop Mesh (`DMESH1`)**: Uses `BluetoothLeScanner`, `BluetoothLeAdvertiser`, and `BluetoothGattServer` inside a `connectedDevice` Foreground Service with ATT MTU negotiation (512 with 23-byte fallback), 10-byte binary chunk framing, CRC32 verification, duplicate packet suppression (`seen_packets`), hop limits (`maxHops = 5`), expiration TTLs, and ACK back-propagation.
- **Zero-Trust Relay Encryption**: SOS payloads are encrypted with **AES-256-GCM** using a per-alert Content Encryption Key wrapped via **ECIES (EC P-256 ECDH + HKDF-SHA256)** to the Main Admin Server public key (plus optional Area Admin key), and signed with the sender device's **ECDSA P-256** key. Relays forward ciphertext without being able to read SOS text or coordinates.
- **Role-Based Access Control**:
  - `EMERGENCY_USER`: Create SOS, capture GPS, view own alert history & delivery/acknowledgement status.
  - `AREA_ADMIN`: Authenticated Android/Dashboard responder scoped to an `areaCode`; can decrypt local area BLE alerts offline, acknowledge alerts, and sync to Main Admin.
  - `MAIN_ADMIN`: Global dashboard visibility, live Leaflet GPS map, filters, CSV/JSON export, Area Admin account management, and acknowledgement controls.

## Documentation

- [System Architecture](docs/architecture.md)
- [REST API Documentation](docs/api-documentation.md)
- [BLE Mesh Protocol (`DMESH1`)](docs/bluetooth-protocol.md)
- [Security & Encryption Model](docs/security-model.md)
- [Setup, Testing & Vercel Deployment Guide](docs/setup-guide.md)
- [Implementation Progress & Verification Status](docs/progress.md)
