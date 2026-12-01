const crypto = require('crypto');

const ENVELOPE_VERSION = 1;
const ALGORITHM_NAME = 'ECDH-P256-HKDF-SHA256-AES-256-GCM';

function generateEcKeyPair() {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ec', {
    namedCurve: 'prime256v1',
    publicKeyEncoding: { type: 'spki', format: 'der' },
    privateKeyEncoding: { type: 'pkcs8', format: 'der' }
  });
  return {
    publicKey: publicKey.toString('base64'),
    privateKey: privateKey.toString('base64')
  };
}

function sha256Hex(value) {
  return crypto.createHash('sha256').update(value).digest('hex');
}

function deriveWrapKey(sharedSecret, alertId, target) {
  const salt = Buffer.from(alertId, 'utf8');
  const info = Buffer.from(`DisasterMesh-KeyWrap-${target}`, 'utf8');
  return Buffer.from(crypto.hkdfSync('sha256', sharedSecret, salt, info, 32));
}

function wrapContentKey(cek, recipientPublicKeyB64, alertId, target) {
  const recipientPubDer = Buffer.from(recipientPublicKeyB64, 'base64');
  const recipientKeyObj = crypto.createPublicKey({
    key: recipientPubDer,
    format: 'der',
    type: 'spki'
  });

  const eph = crypto.generateKeyPairSync('ec', {
    namedCurve: 'prime256v1',
    publicKeyEncoding: { type: 'spki', format: 'der' },
    privateKeyEncoding: { type: 'pkcs8', format: 'der' }
  });

  const ephPrivKeyObj = crypto.createPrivateKey({
    key: eph.privateKey,
    format: 'der',
    type: 'pkcs8'
  });

  const sharedSecret = crypto.diffieHellman({
    privateKey: ephPrivKeyObj,
    publicKey: recipientKeyObj
  });

  const wrapKey = deriveWrapKey(sharedSecret, alertId, target);
  const iv = crypto.randomBytes(12);
  const aad = Buffer.from(`wrap|${target}|${alertId}`, 'utf8');

  const cipher = crypto.createCipheriv('aes-256-gcm', wrapKey, iv);
  cipher.setAAD(aad);
  const encrypted = Buffer.concat([cipher.update(cek), cipher.final()]);
  const tag = cipher.getAuthTag();

  return {
    ephemeralPublicKey: Buffer.from(eph.publicKey).toString('base64'),
    iv: iv.toString('base64'),
    wrappedKey: Buffer.concat([encrypted, tag]).toString('base64')
  };
}

function unwrapContentKey(wrappedSlot, recipientPrivateKeyB64, alertId, target) {
  const privDer = Buffer.from(recipientPrivateKeyB64, 'base64');
  const privKeyObj = crypto.createPrivateKey({
    key: privDer,
    format: 'der',
    type: 'pkcs8'
  });

  const ephPubDer = Buffer.from(wrappedSlot.ephemeralPublicKey, 'base64');
  const ephPubObj = crypto.createPublicKey({
    key: ephPubDer,
    format: 'der',
    type: 'spki'
  });

  const sharedSecret = crypto.diffieHellman({
    privateKey: privKeyObj,
    publicKey: ephPubObj
  });

  const wrapKey = deriveWrapKey(sharedSecret, alertId, target);
  const iv = Buffer.from(wrappedSlot.iv, 'base64');
  const combined = Buffer.from(wrappedSlot.wrappedKey, 'base64');
  if (combined.length < 17) {
    throw new Error('Invalid wrapped key payload');
  }

  const ciphertext = combined.subarray(0, combined.length - 16);
  const tag = combined.subarray(combined.length - 16);
  const aad = Buffer.from(`wrap|${target}|${alertId}`, 'utf8');

  const decipher = crypto.createDecipheriv('aes-256-gcm', wrapKey, iv);
  decipher.setAAD(aad);
  decipher.setAuthTag(tag);
  return Buffer.concat([decipher.update(ciphertext), decipher.final()]);
}

function buildPayloadAad(alertId, senderId, createdAtEpochMs) {
  return Buffer.from(`v${ENVELOPE_VERSION}|${alertId}|${senderId}|${createdAtEpochMs}`, 'utf8');
}

function encryptSosPayload(
  payload,
  { alertId, senderId, createdAtEpochMs, serverPublicKey, areaPublicKey }
) {
  if (!serverPublicKey) {
    throw new Error('Server ECDH public key is required for encryption');
  }

  const cek = crypto.randomBytes(32);
  const iv = crypto.randomBytes(12);
  const aad = buildPayloadAad(alertId, senderId, createdAtEpochMs);
  const plaintext = Buffer.from(JSON.stringify(payload), 'utf8');

  const cipher = crypto.createCipheriv('aes-256-gcm', cek, iv);
  cipher.setAAD(aad);
  const encrypted = Buffer.concat([cipher.update(plaintext), cipher.final()]);
  const tag = cipher.getAuthTag();

  const wrappedKeys = {
    server: wrapContentKey(cek, serverPublicKey, alertId, 'server')
  };

  if (areaPublicKey) {
    wrappedKeys.area = wrapContentKey(cek, areaPublicKey, alertId, 'area');
  }

  return JSON.stringify({
    v: ENVELOPE_VERSION,
    alg: ALGORITHM_NAME,
    alertId,
    senderId,
    createdAt: createdAtEpochMs,
    iv: iv.toString('base64'),
    ciphertext: Buffer.concat([encrypted, tag]).toString('base64'),
    wrappedKeys
  });
}

function decryptSosPayload(envelopeInput, privateKeyB64, keySlot = 'server') {
  const envelope =
    typeof envelopeInput === 'string' ? JSON.parse(envelopeInput) : envelopeInput;

  if (!envelope || envelope.v !== ENVELOPE_VERSION) {
    throw new Error('Unsupported encrypted SOS envelope version');
  }

  const slot = envelope.wrappedKeys?.[keySlot];
  if (!slot) {
    throw new Error(`Missing wrapped key for slot "${keySlot}"`);
  }

  const cek = unwrapContentKey(slot, privateKeyB64, envelope.alertId, keySlot);
  const iv = Buffer.from(envelope.iv, 'base64');
  const combined = Buffer.from(envelope.ciphertext, 'base64');
  if (combined.length < 17) {
    throw new Error('Invalid ciphertext payload');
  }

  const ciphertext = combined.subarray(0, combined.length - 16);
  const tag = combined.subarray(combined.length - 16);
  const aad = buildPayloadAad(envelope.alertId, envelope.senderId, envelope.createdAt);

  const decipher = crypto.createDecipheriv('aes-256-gcm', cek, iv);
  decipher.setAAD(aad);
  decipher.setAuthTag(tag);
  const decrypted = Buffer.concat([decipher.update(ciphertext), decipher.final()]);

  return JSON.parse(decrypted.toString('utf8'));
}

function buildSignatureTranscript({ alertId, senderId, createdAtEpochMs, encryptedPayload }) {
  return `${alertId}|${senderId}|${createdAtEpochMs}|${sha256Hex(encryptedPayload)}`;
}

function signCanonicalPayload(canonicalString, privateKeyB64) {
  const privKeyObj = crypto.createPrivateKey({
    key: Buffer.from(privateKeyB64, 'base64'),
    format: 'der',
    type: 'pkcs8'
  });
  return crypto
    .sign('sha256', Buffer.from(canonicalString, 'utf8'), privKeyObj)
    .toString('base64');
}

function verifyDeviceSignature(publicKeyB64, canonicalString, signatureB64) {
  try {
    const pubKeyObj = crypto.createPublicKey({
      key: Buffer.from(publicKeyB64, 'base64'),
      format: 'der',
      type: 'spki'
    });
    return crypto.verify(
      'sha256',
      Buffer.from(canonicalString, 'utf8'),
      pubKeyObj,
      Buffer.from(signatureB64, 'base64')
    );
  } catch {
    return false;
  }
}

module.exports = {
  ENVELOPE_VERSION,
  ALGORITHM_NAME,
  generateEcKeyPair,
  sha256Hex,
  encryptSosPayload,
  decryptSosPayload,
  buildSignatureTranscript,
  signCanonicalPayload,
  verifyDeviceSignature
};
