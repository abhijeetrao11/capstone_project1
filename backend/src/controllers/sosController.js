const prisma = require('../database/prisma');
const { acknowledgeAlertSchema } = require('../utils/validation');
const { AppError } = require('../middleware/errorHandler');
const {
  ingestAlert,
  buildAlertScopeFilter,
  canAccessAlert
} = require('../services/sosService');
const { recordAuditLog } = require('../services/auditService');

function getActor(req) {
  if (req.user) return { type: 'user', user: req.user };
  if (req.device) return { type: 'device', device: req.device };
  return null;
}

async function createSos(req, res, next) {
  try {
    const { alert, duplicate } = await ingestAlert(req.body, {
      userId: req.user?.id || null,
      deviceId: req.device?.deviceId || null,
      ipAddress: req.ip
    });

    return res.status(duplicate ? 200 : 201).json({
      success: true,
      data: {
        alert,
        duplicate
      }
    });
  } catch (err) {
    next(err);
  }
}

async function listAlerts(req, res, next) {
  try {
    const actor = getActor(req);
    const scopeFilter = buildAlertScopeFilter(actor);

    const {
      status,
      acknowledgementStatus,
      areaCode,
      from,
      to,
      search,
      limit = '50',
      offset = '0'
    } = req.query;

    const where = { ...scopeFilter };

    if (status) {
      where.deliveryStatus = status;
    }
    if (acknowledgementStatus) {
      where.acknowledgementStatus = acknowledgementStatus;
    }
    if (areaCode) {
      where.areaCode = areaCode;
    }
    if (from || to) {
      where.createdTimestamp = {};
      if (from) where.createdTimestamp.gte = new Date(from);
      if (to) where.createdTimestamp.lte = new Date(to);
    }
    if (search) {
      where.AND = [
        ...(where.AND || []),
        {
          OR: [
            { message: { contains: String(search), mode: 'insensitive' } },
            { senderId: { contains: String(search), mode: 'insensitive' } },
            { alertId: { contains: String(search), mode: 'insensitive' } }
          ]
        }
      ];
    }

    const take = Math.min(Math.max(Number.parseInt(String(limit), 10) || 50, 1), 200);
    const skip = Math.max(Number.parseInt(String(offset), 10) || 0, 0);

    const [alerts, total] = await Promise.all([
      prisma.sosAlert.findMany({
        where,
        orderBy: { createdTimestamp: 'desc' },
        take,
        skip,
        include: {
          acknowledgements: {
            orderBy: { acknowledgedAt: 'desc' },
            take: 1,
            include: {
              acknowledgedBy: {
                select: { id: true, name: true, email: true, role: true }
              }
            }
          }
        }
      }),
      prisma.sosAlert.count({ where })
    ]);

    return res.status(200).json({
      success: true,
      data: {
        alerts,
        pagination: {
          total,
          limit: take,
          offset: skip
        }
      }
    });
  } catch (err) {
    next(err);
  }
}

async function getAlertById(req, res, next) {
  try {
    const { id } = req.params;
    const alert = await prisma.sosAlert.findFirst({
      where: {
        OR: [{ alertId: id }, { id }]
      },
      include: {
        acknowledgements: {
          orderBy: { acknowledgedAt: 'desc' },
          include: {
            acknowledgedBy: {
              select: { id: true, name: true, email: true, role: true }
            }
          }
        }
      }
    });

    if (!alert) {
      throw new AppError(404, 'SOS alert not found', 'ALERT_NOT_FOUND');
    }

    const actor = getActor(req);
    if (!canAccessAlert(actor, alert)) {
      throw new AppError(403, 'You are not authorized to access this alert', 'FORBIDDEN');
    }

    return res.status(200).json({
      success: true,
      data: { alert }
    });
  } catch (err) {
    next(err);
  }
}

async function acknowledgeAlert(req, res, next) {
  try {
    const { id } = req.params;
    const { notes, status } = acknowledgeAlertSchema.parse(req.body || {});

    const existing = await prisma.sosAlert.findFirst({
      where: {
        OR: [{ alertId: id }, { id }]
      }
    });

    if (!existing) {
      throw new AppError(404, 'SOS alert not found', 'ALERT_NOT_FOUND');
    }

    const actor = getActor(req);
    if (!canAccessAlert(actor, existing)) {
      throw new AppError(403, 'You are not authorized to acknowledge this alert', 'FORBIDDEN');
    }

    const result = await prisma.$transaction(async (tx) => {
      const ack = await tx.alertAcknowledgement.create({
        data: {
          alertId: existing.alertId,
          acknowledgedByUserId: req.user.id,
          acknowledgedByRole: req.user.role,
          notes: notes || null
        },
        include: {
          acknowledgedBy: {
            select: { id: true, name: true, email: true, role: true }
          }
        }
      });

      const updatedAlert = await tx.sosAlert.update({
        where: { alertId: existing.alertId },
        data: {
          acknowledgementStatus: status,
          deliveryStatus: 'ACKNOWLEDGED'
        },
        include: {
          acknowledgements: {
            orderBy: { acknowledgedAt: 'desc' },
            include: {
              acknowledgedBy: {
                select: { id: true, name: true, email: true, role: true }
              }
            }
          }
        }
      });

      return { alert: updatedAlert, acknowledgement: ack };
    });

    await recordAuditLog({
      actorUserId: req.user.id,
      action: 'ALERT_ACKNOWLEDGED',
      resourceType: 'SosAlert',
      resourceId: existing.alertId,
      details: { status, notes: notes || null },
      ipAddress: req.ip
    });

    return res.status(200).json({
      success: true,
      data: result
    });
  } catch (err) {
    next(err);
  }
}

module.exports = {
  createSos,
  listAlerts,
  getAlertById,
  acknowledgeAlert
};
