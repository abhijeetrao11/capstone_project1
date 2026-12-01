const jwt = require('jsonwebtoken');
const config = require('../config/env');
const prisma = require('../database/prisma');
const { sha256Hex } = require('../utils/crypto');
const { AppError } = require('./errorHandler');

function extractBearerToken(req) {
  const header = req.headers.authorization;
  if (header && header.startsWith('Bearer ')) {
    return header.slice(7).trim();
  }
  return null;
}

async function authenticateUser(req, _res, next) {
  try {
    const token = extractBearerToken(req);
    if (!token) {
      throw new AppError(401, 'Authentication token is required', 'UNAUTHORIZED');
    }

    let decoded;
    try {
      decoded = jwt.verify(token, config.jwtSecret);
    } catch {
      throw new AppError(401, 'Invalid or expired authentication token', 'INVALID_TOKEN');
    }

    if (decoded.tokenType !== 'user') {
      throw new AppError(401, 'User authentication token required', 'INVALID_TOKEN_TYPE');
    }

    const user = await prisma.user.findUnique({
      where: { id: decoded.sub },
      select: { id: true, email: true, name: true, role: true, areaCode: true, isActive: true }
    });

    if (!user || !user.isActive) {
      throw new AppError(403, 'Account is disabled or does not exist', 'ACCOUNT_DISABLED');
    }

    req.user = user;
    next();
  } catch (err) {
    next(err);
  }
}

function requireRole(...allowedRoles) {
  return (req, _res, next) => {
    if (!req.user) {
      return next(new AppError(401, 'Authentication required', 'UNAUTHORIZED'));
    }
    if (!allowedRoles.includes(req.user.role)) {
      return next(
        new AppError(
          403,
          `Access denied. Required role: ${allowedRoles.join(' or ')}`,
          'FORBIDDEN'
        )
      );
    }
    return next();
  };
}

async function authenticateDeviceOrUser(req, _res, next) {
  try {
    const deviceTokenHeader = req.headers['x-device-token'];
    const bearerToken = extractBearerToken(req);
    const token = deviceTokenHeader || bearerToken;

    if (!token) {
      throw new AppError(401, 'Device or user authentication token required', 'UNAUTHORIZED');
    }

    let decoded;
    try {
      decoded = jwt.verify(token, config.jwtSecret);
    } catch {
      throw new AppError(401, 'Invalid or expired token', 'INVALID_TOKEN');
    }

    if (decoded.tokenType === 'user') {
      const user = await prisma.user.findUnique({
        where: { id: decoded.sub },
        select: { id: true, email: true, name: true, role: true, areaCode: true, isActive: true }
      });
      if (!user || !user.isActive) {
        throw new AppError(403, 'Account is disabled or not found', 'ACCOUNT_DISABLED');
      }
      req.user = user;
      return next();
    }

    if (decoded.tokenType === 'device') {
      const device = await prisma.device.findUnique({
        where: { deviceId: decoded.deviceId }
      });
      if (!device || !device.isAuthorized) {
        throw new AppError(403, 'Device is not authorized', 'DEVICE_UNAUTHORIZED');
      }
      const tokenHash = sha256Hex(token);
      if (device.deviceTokenHash && device.deviceTokenHash !== tokenHash) {
        throw new AppError(401, 'Device token has been rotated or revoked', 'TOKEN_REVOKED');
      }

      await prisma.device.update({
        where: { deviceId: device.deviceId },
        data: { lastSeenAt: new Date() }
      });

      req.device = device;
      return next();
    }

    throw new AppError(401, 'Unsupported token type', 'INVALID_TOKEN_TYPE');
  } catch (err) {
    next(err);
  }
}

module.exports = {
  extractBearerToken,
  authenticateUser,
  requireRole,
  authenticateDeviceOrUser
};
