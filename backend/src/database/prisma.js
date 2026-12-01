const { PrismaClient } = require('@prisma/client');

// Reuse PrismaClient across serverless warm invocations to avoid exhausting DB connections
const globalForPrisma = globalThis;

const prisma =
  globalForPrisma.__disasterMeshPrisma ||
  new PrismaClient({
    log: process.env.NODE_ENV === 'development' ? ['warn', 'error'] : ['error']
  });

if (process.env.NODE_ENV !== 'production') {
  globalForPrisma.__disasterMeshPrisma = prisma;
}

module.exports = prisma;
