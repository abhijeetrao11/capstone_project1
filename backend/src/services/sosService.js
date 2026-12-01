const prisma = require('../database/prisma');
const config = require('../config/env');
const {
  decryptSosPayload,
  buildSignatureTranscript,
  verifyDeviceSignature
} = require('../utils/crypto');
const {
  alertPayloadSchema,
  sosMessageSchema
} = require('../utils/validation');
const { AppError } = require('../middleware/errorHandler');
const { recordAuditLog } = require('./auditService');

function toDate(value, fallbackMs = null) {
  if (value === undefined || value === null) {
    return fallbackMs ? new Date(fallbackMs) : null;
  }
  if (typeof value === 'number') {
    return new Date(value);
  }
  return new Date(value);
}

async function ingestAlert(rawInput, context = {}) {
  const parsed = alertPayloadSchema.parse(rawInput);

  // Duplicate protection by unique alertId
  const existing = await prisma.sosAlert.findUnique({
    where: { alertId: parsed.alertId },
    include: {
      acknowledgements: {
        orderBy: { acknowledgedAt: 'desc' },
        take: 1
      }
    }
  });

  if (existing) {
    return { alert: existing, duplicate: true };
  }

  // Decrypt AES-256-GCM + ECIES payload using server private key
  let decrypted;
  try {
    decrypted = decryptSosPayload(
      parsed.encryptedPayload,
      config.serverEcdhPrivateKey,
      'server'
    );
  } catch (err) {
    throw new AppError(
      400,
      `Failed to decrypt or authenticate SOS payload: ${err.message}`,
      'DECRYPTION_FAILED'
    );
  }

  // Validate decrypted message (non-empty, max 20 words)
  const messageResult = sosMessageSchema.safeParse(decrypted.message);
  if (!messageResult.success) {
    throw new AppError(
      400,
      messageResult.error.errors[0]?.message || 'Invalid SOS message',
      'INVALID_SOS_MESSAGE'
    );
  }
  const message = messageResult.data;

  const latitude =
    typeof decrypted.latitude === 'number' ? decrypted.latitude : parsed.latitude;
  const longitude =
    typeof decrypted.longitude === 'number' ? decrypted.longitude : parsed.longitude;
  const locationAccuracy =
    typeof decrypted.locationAccuracy === 'number'
      ? decrypted.locationAccuracy
      : parsed.locationAccuracy ?? null;

  if (
    typeof latitude !== 'number' ||
    Number.isNaN(latitude) ||
    latitude < -90 ||
    latitude > 90 ||
    typeof longitude !== 'number' ||
    Number.isNaN(longitude) ||
    longitude < -180 ||
    longitude > 180
  ) {
    throw new AppError(400, 'Valid GPS latitude and longitude are required', 'INVALID_COORDINATES');
  }

  const createdTimestamp = toDate(parsed.createdTimestamp);
  const createdEpochMs = createdTimestamp.getTime();

  // Verify ECDSA device signature if sender device is registered and signature provided
  const senderDevice = await prisma.device.findUnique({
    where: { deviceId: parsed.senderId }
  });

  if (parsed.senderSignature && senderDevice?.publicKey) {
    const transcript = buildSignatureTranscript({
      alertId: parsed.alertId,
      senderId: parsed.senderId,
      createdAtEpochMs: createdEpochMs,
      encryptedPayload: parsed.encryptedPayload
    });
    const validSig = verifyDeviceSignature(
      senderDevice.publicKey,
      transcript,
      parsed.senderSignature
    );
    if (!validSig) {
      throw new AppError(401, 'Invalid sender device signature', 'INVALID_SIGNATURE');
    }
  }

  const expirationTimestamp = toDate(
    parsed.expirationTimestamp,
    createdEpochMs + 24 * 60 * 60 * 1000
  );
  const isExpired = expirationTimestamp.getTime() <= Date.now();

  const areaCode = parsed.areaCode || decrypted.areaCode || senderDevice?.areaCode || null;
  const deliveryStatus = isExpired
    ? 'EXPIRED'
    : parsed.hopCount > 0
      ? 'DELIVERED'
      : parsed.deliveryStatus === 'SENT_ONLINE'
        ? 'DELIVERED'
        : 'DELIVERED';

  const alert = await prisma.sosAlert.create({
    data: {
      alertId: parsed.alertId,
      senderId: parsed.senderId,
      senderUserId: context.userId || senderDevice?.userId || null,
      relayedByDeviceId:
        parsed.relayedByDeviceId ||
        (context.deviceId && context.deviceId !== parsed.senderId ? context.deviceId : null),
      encryptedPayload: parsed.encryptedPayload,
      senderSignature: parsed.senderSignature || null,
      message,
      latitude,
      longitude,
      locationAccuracy,
      areaCode,
      createdTimestamp,
      hopCount: parsed.hopCount,
      deliveryStatus,
      acknowledgementStatus: 'PENDING',
      expirationTimestamp
    }
  });

  await recordAuditLog({
    actorUserId: context.userId || null,
    actorDeviceId: context.deviceId || parsed.senderId,
    action: parsed.hopCount > 0 ? 'SOS_RELAYED_INGESTED' : 'SOS_CREATED',
    resourceType: 'SosAlert',
    resourceId: alert.alertId,
    details: {
      hopCount: alert.hopCount,
      relayedByDeviceId: alert.relayedByDeviceId,
      areaCode: alert.areaCode
    },
    ipAddress: context.ipAddress || null
  });

  return { alert, duplicate: false };
}

function buildAlertScopeFilter(actor) {
  if (!actor) return {};
  if (actor.type === 'user') {
    if (actor.user.role === 'MAIN_ADMIN') {
      return {};
    }
    if (actor.user.role === 'AREA_ADMIN') {
      if (!actor.user.areaCode) return {};
      return {
        OR: [{ areaCode: actor.user.areaCode }, { areaCode: null }]
      };
    }
    // EMERGENCY_USER sees only alerts linked to their userId
    return { senderUserId: actor.user.id };
  }
  if (actor.type === 'device') {
    return { senderId: actor.device.deviceId };
  }
  return {};
}

function canAccessAlert(actor, alert) {
  if (!actor) return false;
  if (actor.type === 'user') {
    if (actor.user.role === 'MAIN_ADMIN') return true;
    if (actor.user.role === 'AREA_ADMIN') {
      return !actor.user.areaCode || !alert.areaCode || alert.areaCode === actor.user.areaCode;
    }
    return alert.senderUserId === actor.user.id;
  }
  if (actor.type === 'device') {
    return alert.senderId === actor.device.deviceId;
  }
  return false;
}

module.exports = {
  ingestAlert,
  buildAlertScopeFilter,
  canAccessAlert
};
