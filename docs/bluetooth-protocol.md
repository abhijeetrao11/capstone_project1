# DisasterMesh Bluetooth Low Energy (BLE) Mesh Protocol (`DMESH1`)

Standard Android BLE APIs do not provide native multi-hop mesh routing out of the box. DisasterMesh implements a custom, documented store-and-forward protocol over standard `BluetoothLeScanner`, `BluetoothLeAdvertiser`, `BluetoothGattServer`, and `BluetoothGatt` APIs.

## 1. GATT Service & Characteristics

- **Primary Service UUID**: `7D2EA001-5F3B-4A1E-9C4D-102030405001`
  - Advertised in BLE advertisement packets (`AdvertiseData.Builder().addServiceUuid(...)`) and matched with `ScanFilter`.
- **RX Write Characteristic (`MESH_RX_CHAR`)**: `7D2EA002-5F3B-4A1E-9C4D-102030405001`
  - Properties: `PROPERTY_WRITE | PROPERTY_WRITE_NO_RESPONSE`
  - Receives fragmented binary frames from nearby DisasterMesh peers.
- **Node Info Characteristic (`MESH_INFO_CHAR`)**: `7D2EA003-5F3B-4A1E-9C4D-102030405001`
  - Properties: `PROPERTY_READ`
  - Exposes `"DMESH1:<deviceId>"`.

## 2. MTU Negotiation & Binary Frame Format

Because BLE default ATT MTU is 23 bytes (20-byte ATT payload) and encrypted SOS packets are ~700–1,000 bytes, DisasterMesh:
1. Requests `gatt.requestMtu(512)` upon connection.
2. Dynamically sizes chunks to `max(10, (negotiatedMtu - 3) - 10)` bytes, falling back safely to 23-byte ATT MTU (`10`-byte chunk payloads) if negotiation is unsupported.

### Frame Layout (10-Byte Header + Chunk Payload)

| Offset | Size | Field | Description |
|--------|------|-------|-------------|
| 0..1 | 2 bytes | Magic | `'D'` (`0x44`), `'M'` (`0x4D`) |
| 2 | 1 byte | Version | `0x01` |
| 3 | 1 byte | Packet Type | `0x01` = `SOS_ALERT`, `0x02` = `ACK_SYNC` |
| 4..5 | 2 bytes | Transfer ID | Unsigned 16-bit big-endian transfer identifier |
| 6..7 | 2 bytes | Chunk Index | Unsigned 16-bit big-endian (`0 .. totalChunks - 1`) |
| 8..9 | 2 bytes | Total Chunks | Unsigned 16-bit big-endian (`1 .. 65535`) |
| 10..N | Variable | Chunk Data | Fragment of `(UTF-8 JSON Packet || 4-byte CRC32)` |

### Reassembly & Integrity
- Incoming frames are buffered in `BleMeshCodec.ReassemblyBuffer` keyed by `(sourceBleAddress, transferId)`.
- Supports out-of-order chunk arrival and ignores duplicate chunks.
- Incomplete transfers older than 30 seconds are evicted automatically.
- Once all chunks arrive, the trailing 4-byte big-endian **CRC32** checksum is verified before decoding the JSON payload.

## 3. Multi-Hop Store-and-Forward Rules

Every node implements `MeshForwardingPolicy` backed by Room (`sos_alerts`, `seen_packets`, `relay_acks`):
1. **Expiration Check**: Packets with `expiresAt <= now` are dropped immediately.
2. **Duplicate Suppression**: `seen_packets` records every seen `alertId`. Any already-seen `alertId` is dropped (`DROP_DUPLICATE`), preventing infinite forwarding loops.
3. **Hop Limit**: Default `maxHops = 5`. Each relay increments `hopCount` by 1. When `hopCount == maxHops`, the packet is stored locally (`ACCEPT_TERMINAL_HOP`) for upload when internet arrives, but is no longer forwarded over BLE.
4. **Blind Relay Confidentiality**: Relays store and forward the `encryptedPayload` ciphertext without having the private key to decrypt the SOS message or GPS coordinates. Only authenticated Area Admins (with `areaPrivateKey`) and the Main Admin Server (with `serverPrivateKey`) can decrypt.
5. **Acknowledgement Back-Propagation**: When an alert is acknowledged by an admin, `AckMeshPacket` frames (`TYPE_ACK_SYNC`) are propagated back across BLE hops so offline originating devices update their UI status to `Acknowledged`.

## 4. Android Platform Limitations & Battery Management

- **Force-Stop Restriction**: On Android, if a user explicitly force-stops the app from System Settings, Android terminates `MeshRelayForegroundService` and will not restart scanning/advertising until the user re-opens the app.
- **Doze & Background Limits**: DisasterMesh mitigates OS throttling by running BLE scanning/advertising inside a `connectedDevice` Foreground Service (`MeshRelayForegroundService`) with a persistent notification and uses `SCAN_MODE_LOW_POWER` + `ADVERTISE_MODE_LOW_POWER` plus per-peer transmission cooldowns (`4s`) and relay retry intervals (`12s–15s`) to conserve battery.
- **Simulated vs Physical Device Verification**: Fragmentation, reassembly, CRC32 verification, and multi-hop loop-prevention logic are verified via automated JVM unit tests (`BleMeshCodecTest`, `MeshForwardingPolicyTest`). End-to-end physical RF testing requires two or more physical Android devices with BLE hardware (Android emulators do not expose physical BLE advertising/scanning radios).
