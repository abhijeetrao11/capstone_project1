const prisma = require('../database/prisma');

async function getHealth(_req, res) {
  try {
    await prisma.$queryRaw`SELECT 1`;
    return res.status(200).json({
      success: true,
      data: {
        status: 'ok',
        service: 'DisasterMesh API',
        database: 'connected',
        serverTime: new Date().toISOString(),
        uptimeSeconds: Math.floor(process.uptime())
      }
    });
  } catch (err) {
    return res.status(503).json({
      success: false,
      error: {
        code: 'DATABASE_UNAVAILABLE',
        message: 'Backend cannot connect to PostgreSQL database'
      }
    });
  }
}

module.exports = { getHealth };
