import { describe, it, expect } from 'vitest';
import crypto from 'crypto';
import { createRequire } from 'module';

const require = createRequire(import.meta.url);
const {
  generateEcKeyPair,
  encryptSosPayload,
  decryptSosPayload,
  buildSignatureTranscript,
  signCanonicalPayload,
  verifyDeviceSignature
} = require('../src/utils/crypto');
const { countWords, sosMessageSchema } = require('../src/utils/validation');

describe('SOS Validation & Hybrid AES-256-GCM Cryptography', () => {
  it('enforces non-empty message and 20-word maximum limit', () => {
    expect(countWords('')).toBe(0);
    expect(countWords('   ')).toBe(0);
    expect(sosMessageSchema.safeParse('').success).toBe(false);
    expect(sosMessageSchema.safeParse('   ').success).toBe(false);

    const twentyWords = Array.from({ length: 20 }, (_, i) => `word${i + 1}`).join(' ');
    expect(countWords(twentyWords)).toBe(20);
    expect(sosMessageSchema.safeParse(twentyWords).success).toBe(true);

    const twentyOneWords = `${twentyWords} extra`;
    expect(countWords(twentyOneWords)).toBe(21);
    expect(sosMessageSchema.safeParse(twentyOneWords).success).toBe(false);
  });

  it('encrypts with ECIES + AES-256-GCM and prevents unauthorized relays from decrypting', () => {
    const serverKeys = generateEcKeyPair();
    const areaKeys = generateEcKeyPair();
    const rogueRelayKeys = generateEcKeyPair();

    const alertId = crypto.randomUUID();
    const senderId = 'android-device-001';
    const createdAtEpochMs = Date.now();

    const plaintext = {
      message: 'Emergency! Trapped near collapsed bridge, need medical rescue.',
      latitude: 28.6139,
      longitude: 77.209,
      locationAccuracy: 8.5,
      areaCode: 'SECTOR-NORTH'
    };

    const envelopeStr = encryptSosPayload(plaintext, {
      alertId,
      senderId,
      createdAtEpochMs,
      serverPublicKey: serverKeys.publicKey,
      areaPublicKey: areaKeys.publicKey
    });

    // Relay nodes cannot read plaintext inside ciphertext
    expect(envelopeStr).not.toContain('collapsed bridge');
    expect(envelopeStr).not.toContain('28.6139');

    // Rogue key cannot unwrap CEK
    expect(() => decryptSosPayload(envelopeStr, rogueRelayKeys.privateKey, 'server')).toThrow();

    // Server private key decrypts successfully
    const decryptedByServer = decryptSosPayload(envelopeStr, serverKeys.privateKey, 'server');
    expect(decryptedByServer.message).toBe(plaintext.message);
    expect(decryptedByServer.latitude).toBe(28.6139);
    expect(decryptedByServer.longitude).toBe(77.209);

    // Area Admin private key decrypts area slot
    const decryptedByArea = decryptSosPayload(envelopeStr, areaKeys.privateKey, 'area');
    expect(decryptedByArea.message).toBe(plaintext.message);

    // Tampering with AAD-bound alertId fails AES-GCM tag verification
    const tampered = JSON.parse(envelopeStr);
    tampered.senderId = 'spoofed-device';
    expect(() =>
      decryptSosPayload(JSON.stringify(tampered), serverKeys.privateKey, 'server')
    ).toThrow();
  });

  it('signs and verifies ECDSA P-256 device signatures', () => {
    const deviceKeys = generateEcKeyPair();
    const transcript = buildSignatureTranscript({
      alertId: crypto.randomUUID(),
      senderId: 'device-alpha',
      createdAtEpochMs: 1733000000000,
      encryptedPayload: '{"v":1}'
    });

    const sig = signCanonicalPayload(transcript, deviceKeys.privateKey);
    expect(verifyDeviceSignature(deviceKeys.publicKey, transcript, sig)).toBe(true);
    expect(verifyDeviceSignature(deviceKeys.publicKey, `${transcript}tamper`, sig)).toBe(false);
  });
});
