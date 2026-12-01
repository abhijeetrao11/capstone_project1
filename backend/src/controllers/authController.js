const bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken');
const prisma = require('../database/prisma');
const config = require('../config/env');
const { loginSchema } = require('../utils/validation');
const { AppError } = require('../middleware/errorHandler');
const { recordAuditLog } = require('../services/auditService');

async function login(req, res, next) {
  try {
    const { email, password } = loginSchema.parse(req.body);
    const normalizedEmail = email.toLowerCase().trim();

    const user = await prisma.user.findUnique({
      where: { email: normalizedEmail }
    });

    if (!user || !user.isActive) {
      await recordAuditLog({
        action: 'LOGIN_FAILED',
        resourceType: 'User',
        details: { email: normalizedEmail, reason: 'User not found or inactive' },
        ipAddress: req.ip
      });
      throw new AppError(401, 'Invalid email or password', 'INVALID_CREDENTIALS');
    }

    const passwordMatches = await bcrypt.compare(password, user.passwordHash);
    if (!passwordMatches) {
      await recordAuditLog({
        actorUserId: user.id,
        action: 'LOGIN_FAILED',
        resourceType: 'User',
        resourceId: user.id,
        details: { reason: 'Wrong password' },
        ipAddress: req.ip
      });
      throw new AppError(401, 'Invalid email or password', 'INVALID_CREDENTIALS');
    }

    const token = jwt.sign(
      {
        sub: user.id,
        email: user.email,
        role: user.role,
        areaCode: user.areaCode,
        tokenType: 'user'
      },
      config.jwtSecret,
      { expiresIn: config.jwtExpiresIn }
    );

    await recordAuditLog({
      actorUserId: user.id,
      action: 'LOGIN_SUCCESS',
      resourceType: 'User',
      resourceId: user.id,
      details: { role: user.role },
      ipAddress: req.ip
    });

    const isAdmin = user.role === 'MAIN_ADMIN' || user.role === 'AREA_ADMIN';

    return res.status(200).json({
      success: true,
      data: {
        token,
        user: {
          id: user.id,
          email: user.email,
          name: user.name,
          role: user.role,
          areaCode: user.areaCode
        },
        crypto: {
          serverPublicKey: config.serverEcdhPublicKey,
          areaPublicKey: config.areaEcdhPublicKey || null,
          // Only authenticated admins receive the Area decryption key over HTTPS for offline BLE inspection
          ...(isAdmin && config.areaEcdhPrivateKey
            ? { areaPrivateKey: config.areaEcdhPrivateKey }
            : {})
        }
      }
    });
  } catch (err) {
    next(err);
  }
}

async function getMe(req, res) {
  return res.status(200).json({
    success: true,
    data: {
      user: req.user
    }
  });
}

async function getPublicCryptoConfig(_req, res) {
  return res.status(200).json({
    success: true,
    data: {
      algorithm: 'ECDH-P256-HKDF-SHA256-AES-256-GCM',
      serverPublicKey: config.serverEcdhPublicKey,
      areaPublicKey: config.areaEcdhPublicKey || null
    }
  });
}

module.exports = {
  login,
  getMe,
  getPublicCryptoConfig
};
