const bcrypt = require('bcryptjs');
const prisma = require('../database/prisma');
const { createAreaAdminSchema } = require('../utils/validation');
const { AppError } = require('../middleware/errorHandler');
const { buildAlertScopeFilter } = require('../services/sosService');
const { recordAuditLog } = require('../services/auditService');

async function getDashboardStats(req, res, next) {
  try {
    const scopeFilter = buildAlertScopeFilter({ type: 'user', user: req.user });
    const now = new Date();

    const [
      totalAlerts,
      acknowledgedAlerts,
      pendingAlerts,
      activeAlerts,
      latestAlert,
      registeredDevicesCount,
      recentSyncsCount,
      multiHopCount
    ] = await Promise.all([
      prisma.sosAlert.count({ where: scopeFilter }),
      prisma.sosAlert.count({
        where: {
          ...scopeFilter,
          acknowledgementStatus: { in: ['ACKNOWLEDGED', 'RESOLVED'] }
        }
      }),
      prisma.sosAlert.count({
        where: {
          ...scopeFilter,
          acknowledgementStatus: 'PENDING'
        }
      }),
      prisma.sosAlert.count({
        where: {
          ...scopeFilter,
          acknowledgementStatus: 'PENDING',
          expirationTimestamp: { gt: now }
        }
      }),
      prisma.sosAlert.findFirst({
        where: scopeFilter,
        orderBy: { createdTimestamp: 'desc' },
        include: {
          acknowledgements: {
            orderBy: { acknowledgedAt: 'desc' },
            take: 1
          }
        }
      }),
      prisma.device.count({
        where:
          req.user.role === 'AREA_ADMIN' && req.user.areaCode
            ? { OR: [{ areaCode: req.user.areaCode }, { areaCode: null }] }
            : {}
      }),
      prisma.deviceSync.count({
        where: {
          syncedAt: { gte: new Date(Date.now() - 24 * 60 * 60 * 1000) }
        }
      }),
      prisma.sosAlert.count({
        where: {
          ...scopeFilter,
          hopCount: { gt: 0 }
        }
      })
    ]);

    return res.status(200).json({
      success: true,
      data: {
        serverStatus: 'online',
        serverTime: now.toISOString(),
        scope: req.user.role === 'AREA_ADMIN' ? req.user.areaCode || 'ALL' : 'GLOBAL',
        stats: {
          totalAlerts,
          activeAlerts,
          acknowledgedAlerts,
          pendingAlerts,
          multiHopAlerts: multiHopCount,
          registeredDevicesCount,
          recentSyncsCount
        },
        latestAlert
      }
    });
  } catch (err) {
    next(err);
  }
}

async function listAreaAdmins(_req, res, next) {
  try {
    const areaAdmins = await prisma.user.findMany({
      where: { role: 'AREA_ADMIN' },
      orderBy: { createdAt: 'desc' },
      select: {
        id: true,
        email: true,
        name: true,
        role: true,
        areaCode: true,
        isActive: true,
        createdAt: true
      }
    });

    return res.status(200).json({
      success: true,
      data: {
        areaAdmins
      }
    });
  } catch (err) {
    next(err);
  }
}

async function createAreaAdmin(req, res, next) {
  try {
    const parsed = createAreaAdminSchema.parse(req.body);
    const normalizedEmail = parsed.email.toLowerCase().trim();

    const existing = await prisma.user.findUnique({ where: { email: normalizedEmail } });
    if (existing) {
      throw new AppError(409, 'An account with this email already exists', 'EMAIL_EXISTS');
    }

    const passwordHash = await bcrypt.hash(parsed.password, 12);
    const areaAdmin = await prisma.user.create({
      data: {
        email: normalizedEmail,
        passwordHash,
        name: parsed.name,
        role: 'AREA_ADMIN',
        areaCode: parsed.areaCode.toUpperCase().trim(),
        isActive: true
      },
      select: {
        id: true,
        email: true,
        name: true,
        role: true,
        areaCode: true,
        isActive: true,
        createdAt: true
      }
    });

    await recordAuditLog({
      actorUserId: req.user.id,
      action: 'AREA_ADMIN_CREATED',
      resourceType: 'User',
      resourceId: areaAdmin.id,
      details: { email: areaAdmin.email, areaCode: areaAdmin.areaCode },
      ipAddress: req.ip
    });

    return res.status(201).json({
      success: true,
      data: { areaAdmin }
    });
  } catch (err) {
    next(err);
  }
}

async function updateAreaAdmin(req, res, next) {
  try {
    const { id } = req.params;
    const { isActive, areaCode, name } = req.body;

    const target = await prisma.user.findUnique({ where: { id } });
    if (!target || target.role !== 'AREA_ADMIN') {
      throw new AppError(404, 'Area Admin account not found', 'NOT_FOUND');
    }

    const updated = await prisma.user.update({
      where: { id },
      data: {
        ...(typeof isActive === 'boolean' ? { isActive } : {}),
        ...(typeof areaCode === 'string' && areaCode.trim()
          ? { areaCode: areaCode.toUpperCase().trim() }
          : {}),
        ...(typeof name === 'string' && name.trim() ? { name: name.trim() } : {})
      },
      select: {
        id: true,
        email: true,
        name: true,
        role: true,
        areaCode: true,
        isActive: true,
        createdAt: true
      }
    });

    await recordAuditLog({
      actorUserId: req.user.id,
      action: 'AREA_ADMIN_UPDATED',
      resourceType: 'User',
      resourceId: id,
      details: { isActive: updated.isActive, areaCode: updated.areaCode },
      ipAddress: req.ip
    });

    return res.status(200).json({
      success: true,
      data: { areaAdmin: updated }
    });
  } catch (err) {
    next(err);
  }
}

module.exports = {
  getDashboardStats,
  listAreaAdmins,
  createAreaAdmin,
  updateAreaAdmin
};
