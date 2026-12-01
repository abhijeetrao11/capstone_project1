const prisma = require('../database/prisma');
const config = require('../config/env');
const { syncUploadSchema } = require('../utils/validation');
const { ingestAlert } = require('../services/sosService');
const { recordAuditLog } = require('../services/auditService');

async function syncAlerts(req, res, next) {
  try {
    const parsed = syncUploadSchema.parse(req.body);
    const activeDeviceId = req.device?.deviceId || parsed.deviceId;

    let uploadedCount = 0;
    let duplicatesSkipped = 0;
    const results = [];
    const failedAlerts = [];

    for (const alertItem of parsed.alerts) {
      try {
        const { alert, duplicate } = await ingestAlert(
          {
            ...alertItem,
            relayedByDeviceId:
              alertItem.relayedByDeviceId ||
              (alertItem.senderId !== activeDeviceId ? activeDeviceId : null)
          },
          {
            userId: req.user?.id || null,
            deviceId: activeDeviceId,
            ipAddress: req.ip
          }
        );

        if (duplicate) {
          duplicatesSkipped += 1;
        } else {
          uploadedCount += 1;
        }

        results.push({
          alertId: alert.alertId,
          duplicate,
          deliveryStatus: alert.deliveryStatus,
          acknowledgementStatus: alert.acknowledgementStatus
        });
      } catch (err) {
        failedAlerts.push({
          alertId: alertItem.alertId,
          error: err.message
        });
      }
    }

    // Fetch acknowledgements relevant to this device (sender or relayed)
    const acknowledgedAlerts = await prisma.sosAlert.findMany({
      where: {
        OR: [{ senderId: activeDeviceId }, { relayedByDeviceId: activeDeviceId }],
        acknowledgementStatus: { in: ['ACKNOWLEDGED', 'RESOLVED'] }
      },
      select: {
        alertId: true,
        acknowledgementStatus: true,
        deliveryStatus: true,
        updatedAt: true,
        acknowledgements: {
          orderBy: { acknowledgedAt: 'desc' },
          take: 1,
          select: {
            acknowledgedAt: true,
            acknowledgedByRole: true,
            notes: true
          }
        }
      }
    });

    const deviceExists = await prisma.device.findUnique({
      where: { deviceId: activeDeviceId }
    });

    if (deviceExists) {
      await prisma.deviceSync.create({
        data: {
          deviceId: activeDeviceId,
          syncType: 'BIDIRECTIONAL',
          uploadedCount,
          duplicatesSkipped,
          pendingAcksReturned: acknowledgedAlerts.length,
          status: failedAlerts.length > 0 ? 'PARTIAL' : 'SUCCESS'
        }
      });
    }

    await recordAuditLog({
      actorUserId: req.user?.id || null,
      actorDeviceId: activeDeviceId,
      action: 'DEVICE_SYNC_COMPLETED',
      resourceType: 'DeviceSync',
      resourceId: activeDeviceId,
      details: {
        uploadedCount,
        duplicatesSkipped,
        failedCount: failedAlerts.length,
        acknowledgedCount: acknowledgedAlerts.length
      },
      ipAddress: req.ip
    });

    return res.status(200).json({
      success: true,
      data: {
        deviceId: activeDeviceId,
        uploadedCount,
        duplicatesSkipped,
        failedAlerts,
        results,
        acknowledgedAlerts,
        serverTime: new Date().toISOString()
      }
    });
  } catch (err) {
    next(err);
  }
}

async function getPendingSync(req, res, next) {
  try {
    const deviceId = req.device?.deviceId || req.query.deviceId;
    const sinceParam = req.query.since ? new Date(String(req.query.since)) : null;

    const whereAck = {
      acknowledgementStatus: { in: ['ACKNOWLEDGED', 'RESOLVED'] }
    };

    if (deviceId) {
      whereAck.OR = [{ senderId: String(deviceId) }, { relayedByDeviceId: String(deviceId) }];
    }

    if (sinceParam && !Number.isNaN(sinceParam.getTime())) {
      whereAck.updatedAt = { gte: sinceParam };
    }

    const acknowledgedAlerts = await prisma.sosAlert.findMany({
      where: whereAck,
      select: {
        alertId: true,
        senderId: true,
        acknowledgementStatus: true,
        deliveryStatus: true,
        updatedAt: true,
        acknowledgements: {
          orderBy: { acknowledgedAt: 'desc' },
          take: 1,
          select: {
            acknowledgedAt: true,
            acknowledgedByRole: true,
            notes: true
          }
        }
      }
    });

    const expiredAlerts = await prisma.sosAlert.findMany({
      where: {
        ...(deviceId ? { OR: [{ senderId: String(deviceId) }, { relayedByDeviceId: String(deviceId) }] } : {}),
        expirationTimestamp: { lte: new Date() }
      },
      select: { alertId: true }
    });

    return res.status(200).json({
      success: true,
      data: {
        serverTime: new Date().toISOString(),
        acknowledgedAlerts,
        expiredAlertIds: expiredAlerts.map((a) => a.alertId),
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

module.exports = {
  syncAlerts,
  getPendingSync
};
