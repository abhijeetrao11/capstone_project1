const jwt = require('jsonwebtoken');
const prisma = require('../database/prisma');
const config = require('../config/env');
const { deviceRegisterSchema } = require('../utils/validation');
const { sha256Hex } = require('../utils/crypto');
const { AppError } = require('../middleware/errorHandler');
const { extractBearerToken } = require('../middleware/auth');
const { recordAuditLog } = require('../services/auditService');

async function registerDevice(req, res, next) {
  try {
    const parsed = deviceRegisterSchema.parse(req.body);

    // Prevent unauthenticated privilege escalation to AREA_ADMIN device role
    let linkedUserId = null;
    const bearer = extractBearerToken(req);
    if (bearer) {
      try {
        const decoded = jwt.verify(bearer, config.jwtSecret);
        if (decoded.tokenType === 'user') {
          const user = await prisma.user.findUnique({ where: { id: decoded.sub } });
          if (user && user.isActive) {
            linkedUserId = user.id;
            if (
              parsed.role === 'AREA_ADMIN' &&
              user.role !== 'AREA_ADMIN' &&
              user.role !== 'MAIN_ADMIN'
            ) {
              throw new AppError(403, 'Insufficient permissions to register Area Admin device', 'FORBIDDEN');
            }
          }
        }
      } catch (err) {
        if (err instanceof AppError) throw err;
      }
    }

    if (parsed.role === 'AREA_ADMIN' && !linkedUserId) {
      throw new AppError(
        403,
        'Authenticated Area Admin or Main Admin credentials required for AREA_ADMIN device registration',
        'FORBIDDEN'
      );
    }

    const deviceToken = jwt.sign(
      {
        deviceId: parsed.deviceId,
        role: parsed.role,
        areaCode: parsed.areaCode || null,
        tokenType: 'device'
      },
      config.jwtSecret,
      { expiresIn: '90d' }
    );

    const tokenHash = sha256Hex(deviceToken);

    const device = await prisma.device.upsert({
      where: { deviceId: parsed.deviceId },
      update: {
        deviceName: parsed.deviceName,
        publicKey: parsed.publicKey,
        role: parsed.role,
        areaCode: parsed.areaCode || null,
        deviceTokenHash: tokenHash,
        userId: linkedUserId || undefined,
        lastSeenAt: new Date()
      },
      create: {
        deviceId: parsed.deviceId,
        deviceName: parsed.deviceName,
        publicKey: parsed.publicKey,
        role: parsed.role,
        areaCode: parsed.areaCode || null,
        deviceTokenHash: tokenHash,
        userId: linkedUserId,
        isAuthorized: true
      },
      select: {
        id: true,
        deviceId: true,
        deviceName: true,
        role: true,
        areaCode: true,
        isAuthorized: true,
        lastSeenAt: true,
        createdAt: true
      }
    });

    await recordAuditLog({
      actorUserId: linkedUserId,
      actorDeviceId: device.deviceId,
      action: 'DEVICE_REGISTERED',
      resourceType: 'Device',
      resourceId: device.deviceId,
      details: { role: device.role, areaCode: device.areaCode },
      ipAddress: req.ip
    });

    return res.status(201).json({
      success: true,
      data: {
        device,
        deviceToken,
        crypto: {
          serverPublicKey: config.serverEcdhPublicKey,
          areaPublicKey: config.areaEcdhPublicKey || null
        }
      }
    });
  } catch (err) {
    next(err);
  }
}

async function listDevices(req, res, next) {
  try {
    const where =
      req.user.role === 'AREA_ADMIN' && req.user.areaCode
        ? { OR: [{ areaCode: req.user.areaCode }, { areaCode: null }] }
        : {};

    const devices = await prisma.device.findMany({
      where,
      orderBy: { lastSeenAt: 'desc' },
      select: {
        id: true,
        deviceId: true,
        deviceName: true,
        role: true,
        areaCode: true,
        isAuthorized: true,
        lastSeenAt: true,
        createdAt: true,
        _count: {
          select: { syncs: true }
        }
      }
    });

    return res.status(200).json({
      success: true,
      data: {
        devices,
        count: devices.length
      }
    });
  } catch (err) {
    next(err);
  }
}

module.exports = {
  registerDevice,
  listDevices
};
