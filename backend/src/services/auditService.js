const prisma = require('../database/prisma');

async function recordAuditLog({
  actorUserId = null,
  actorDeviceId = null,
  action,
  resourceType,
  resourceId = null,
  details = null,
  ipAddress = null
}) {
  try {
    await prisma.auditLog.create({
      data: {
        actorUserId,
        actorDeviceId,
        action,
        resourceType,
        resourceId,
        details: details || undefined,
        ipAddress
      }
    });
  } catch (err) {
    // Audit logging should not crash primary emergency flows, but must be logged
    console.error('[AuditLog Error]', err.message);
  }
}

module.exports = { recordAuditLog };
