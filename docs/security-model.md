# DisasterMesh Security & Encryption Model

DisasterMesh protects sensitive emergency SOS messages (text and exact GPS coordinates) in hostile or untrusted multi-hop BLE relay environments and over the public internet.

## 1. Cryptographic Design (No Shared Embedded Symmetric Secrets)

Instead of embedding a shared AES key across all Android APKs (which could be extracted by decompiling any user device), DisasterMesh uses **asymmetric hybrid encryption**:

1. **Content Encryption (AES-256-GCM)**:
   - For every SOS alert, the originating Android device generates a fresh random 256-bit Content Encryption Key (`CEK`) and 96-bit IV (`SecureRandom`).
   - Plaintext JSON `{ message, latitude, longitude, locationAccuracy, areaCode }` is encrypted with `AES/GCM/NoPadding` (128-bit authentication tag).
   - **AAD Binding**: Authenticated Associated Data binds `v1|<alertId>|<senderId>|<createdAt>` to the ciphertext so metadata cannot be transplanted across alerts or devices.
2. **Key Wrapping (ECIES: Ephemeral EC P-256 ECDH + HKDF-SHA256 + AES-256-GCM)**:
   - The `CEK` is wrapped using an ephemeral EC P-256 keypair and the **Server Public Key** (`SERVER_ECDH_PUBLIC_KEY`).
   - Only the **public key** is present on Emergency User devices. The corresponding `SERVER_ECDH_PRIVATE_KEY` resides exclusively in backend environment variables (Vercel / `.env`).
   - **Dual-Recipient Area Admin Slot (`area`)**: When `AREA_ECDH_PUBLIC_KEY` is configured, `CEK` is also wrapped for `areaPublicKey`. Authenticated `AREA_ADMIN` and `MAIN_ADMIN` users receive `AREA_ECDH_PRIVATE_KEY` only after HTTPS login (`POST /api/auth/login`), stored in Keystore-backed `EncryptedSharedPreferences`.
   - **Result**: Ordinary Emergency User devices acting as BLE relays **cannot** unwrap `CEK` and **cannot** read the SOS message or GPS coordinates they forward.
3. **Device Identity & Non-Repudiation (ECDSA P-256)**:
   - Each Android installation generates a persistent ECDSA P-256 keypair (`SecurePrefs` backed by Android Keystore AES-256-GCM MasterKey) and registers its public key via `POST /api/devices/register`.
   - Each SOS envelope includes an ECDSA `SHA256withECDSA` signature over `alertId|senderId|createdAt|sha256(encryptedPayload)`, verified by the backend when the sender device is registered.
4. **Transport & API Security**:
   - HTTPS required in production (Vercel TLS).
   - Admin authentication uses `bcryptjs` (cost 12) password hashing and signed JWTs (`Authorization: Bearer`).
   - Role-Based Access Control (RBAC):
     - `MAIN_ADMIN`: Global alerts, acknowledgements, device inventory, Area Admin management.
     - `AREA_ADMIN`: Scoped strictly to their assigned `areaCode` (plus unassigned `null` local alerts); blocked (`403 Forbidden`) from other sectors.
     - `EMERGENCY_USER`: Can only view their own submitted alerts; blocked from admin endpoints and unauthenticated `AREA_ADMIN` device registration (`403 Forbidden`).
   - Duplicate `alertId` protection at both application and PostgreSQL unique constraint levels.
   - Audit logging (`audit_logs` table) records logins, registrations, SOS ingestions, syncs, acknowledgements, and Area Admin changes.

## 2. Threat Model & Honest Limitations

1. **Routing Metadata Visibility**: BLE routing headers (`alertId`, `senderId`, `hopCount`, `expiresAt`, `areaCode`) are unencrypted so relay nodes can perform deduplication and hop-limit enforcement without holding private keys.
2. **Compromised Area Admin Device**: If an authenticated `AREA_ADMIN` device is physically compromised, its cached `areaPrivateKey` could decrypt alerts wrapped for that area until keys are rotated.
3. **Device Registration Spoofing in Zero-Connectivity Scenarios**: Because disaster victims may install the app during an outage before reaching the server, the server accepts SOS envelopes encrypted to `SERVER_ECDH_PUBLIC_KEY` even before online device registration completes (when `senderSignature` is verified only for registered devices). Production deployments should pair pre-provisioned device certificates if Sybil spam resistance is required.
4. **Build-Time Public Key Pinning**: For completely offline first-time use, the server's *public* key (`DISASTERMESH_SERVER_PUBLIC_KEY`) is configured in `gradle.properties` (note: public keys are not secrets). When online, `/api/crypto/public-key` and `/api/sync/pending` refresh it.
