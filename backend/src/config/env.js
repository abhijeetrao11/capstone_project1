require('dotenv').config();
const crypto = require('crypto');

// Generate an ephemeral dev/test EC P-256 keypair if env vars are not provided
// In production (Vercel), SERVER_ECDH_PUBLIC_KEY and SERVER_ECDH_PRIVATE_KEY MUST be set via env vars.
let fallbackServerKeys = null;
function getFallbackServerKeys() {
  if (!fallbackServerKeys) {
    const { publicKey, privateKey } = crypto.generateKeyPairSync('ec', {
      namedCurve: 'prime256v1',
      publicKeyEncoding: { type: 'spki', format: 'der' },
      privateKeyEncoding: { type: 'pkcs8', format: 'der' }
    });
    fallbackServerKeys = {
      publicKey: publicKey.toString('base64'),
      privateKey: privateKey.toString('base64')
    };
  }
  return fallbackServerKeys;
}

const isProduction = process.env.NODE_ENV === 'production';

if (isProduction && !process.env.JWT_SECRET) {
  throw new Error('FATAL: JWT_SECRET environment variable must be set in production.');
}

const config = {
  nodeEnv: process.env.NODE_ENV || 'development',
  isProduction,
  port: Number(process.env.PORT || 4000),
  jwtSecret: process.env.JWT_SECRET || 'dev-insecure-jwt-secret-change-in-production-min32',
  jwtExpiresIn: process.env.JWT_EXPIRES_IN || '12h',
  corsOrigins: (process.env.CORS_ORIGINS || 'http://localhost:5173,http://localhost:3000')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean),
  get serverEcdhPublicKey() {
    return process.env.SERVER_ECDH_PUBLIC_KEY || getFallbackServerKeys().publicKey;
  },
  get serverEcdhPrivateKey() {
    return process.env.SERVER_ECDH_PRIVATE_KEY || getFallbackServerKeys().privateKey;
  },
  areaEcdhPublicKey: process.env.AREA_ECDH_PUBLIC_KEY || '',
  areaEcdhPrivateKey: process.env.AREA_ECDH_PRIVATE_KEY || ''
};

module.exports = config;
