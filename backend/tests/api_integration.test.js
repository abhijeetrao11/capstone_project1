import { describe, it, expect, beforeAll, afterAll } from 'vitest';
import crypto from 'crypto';
import { createRequire } from 'module';

process.env.NODE_ENV = 'test';

const require = createRequire(import.meta.url);
const request = require('supertest');
const app = require('../src/app');
const prisma = require('../src/database/prisma');
const {
  generateEcKeyPair,
  encryptSosPayload,
  buildSignatureTranscript,
  signCanonicalPayload
} = require('../src/utils/crypto');

describe('DisasterMesh API & PostgreSQL Integration Tests', () => {
  let mainAdminToken;
  let areaNorthToken;
  let areaSouthToken;
  let serverPublicKey;

  const testDeviceId = `test-dev-${crypto.randomUUID().slice(0, 8)}`;
  const relayDeviceId = `relay-dev-${crypto.randomUUID().slice(0, 8)}`;
  const deviceKeys = generateEcKeyPair();
  const relayKeys = generateEcKeyPair();
  let deviceToken;
  let relayToken;

  const createdAlertIds = [];
  const createdUserEmails = [];

  beforeAll(async () => {
    const cryptoRes = await request(app).get('/api/crypto/public-key');
    expect(cryptoRes.status).toBe(200);
    serverPublicKey = cryptoRes.body.data.serverPublicKey;

    const mainLogin = await request(app).post('/api/auth/login').send({
      email: 'main.admin@disastermesh.org',
      password: process.env.SEED_MAIN_ADMIN_PASSWORD || 'DisasterMesh@Admin2026'
    });
    expect(mainLogin.status).toBe(200);
    mainAdminToken = mainLogin.body.data.token;

    const northLogin = await request(app).post('/api/auth/login').send({
      email: 'area.north@disastermesh.org',
      password: process.env.SEED_AREA_ADMIN_PASSWORD || 'AreaAdmin@2026'
    });
    expect(northLogin.status).toBe(200);
    areaNorthToken = northLogin.body.data.token;

    const southLogin = await request(app).post('/api/auth/login').send({
      email: 'area.south@disastermesh.org',
      password: process.env.SEED_AREA_ADMIN_PASSWORD || 'AreaAdmin@2026'
    });
    expect(southLogin.status).toBe(200);
    areaSouthToken = southLogin.body.data.token;
  });

  afterAll(async () => {
    if (createdAlertIds.length > 0) {
      await prisma.alertAcknowledgement.deleteMany({
        where: { alertId: { in: createdAlertIds } }
      });
      await prisma.sosAlert.deleteMany({
        where: { alertId: { in: createdAlertIds } }
      });
    }
    await prisma.deviceSync.deleteMany({
      where: { deviceId: { in: [testDeviceId, relayDeviceId] } }
    });
    await prisma.device.deleteMany({
      where: { deviceId: { in: [testDeviceId, relayDeviceId] } }
    });
    if (createdUserEmails.length > 0) {
      await prisma.user.deleteMany({
        where: { email: { in: createdUserEmails } }
      });
    }
    await prisma.$disconnect();
  });

  it('GET /api/health confirms PostgreSQL connectivity', async () => {
    const res = await request(app).get('/api/health');
    expect(res.status).toBe(200);
    expect(res.body.success).toBe(true);
    expect(res.body.data.database).toBe('connected');
  });

  it('rejects invalid admin credentials and enforces device registration RBAC', async () => {
    const badLogin = await request(app).post('/api/auth/login').send({
      email: 'main.admin@disastermesh.org',
      password: 'wrong-password'
    });
    expect(badLogin.status).toBe(401);

    // Unauthenticated AREA_ADMIN device registration must fail
    const unauthAreaDev = await request(app).post('/api/devices/register').send({
      deviceId: 'unauth-area-dev',
      deviceName: 'Rogue Area Phone',
      publicKey: deviceKeys.publicKey,
      role: 'AREA_ADMIN'
    });
    expect(unauthAreaDev.status).toBe(403);

    // Register normal emergency device
    const regRes = await request(app).post('/api/devices/register').send({
      deviceId: testDeviceId,
      deviceName: 'Pixel Field Unit',
      publicKey: deviceKeys.publicKey,
      role: 'EMERGENCY_USER',
      areaCode: 'SECTOR-NORTH'
    });
    expect(regRes.status).toBe(201);
    deviceToken = regRes.body.data.deviceToken;

    // Register relay device
    const relayRes = await request(app).post('/api/devices/register').send({
      deviceId: relayDeviceId,
      deviceName: 'Relay Unit',
      publicKey: relayKeys.publicKey,
      role: 'EMERGENCY_USER',
      areaCode: 'SECTOR-NORTH'
    });
    expect(relayRes.status).toBe(201);
    relayToken = relayRes.body.data.deviceToken;
  });

  it('creates an encrypted SOS alert, prevents duplicates, and enforces 20-word limit', async () => {
    const alertId = crypto.randomUUID();
    createdAlertIds.push(alertId);
    const createdAt = Date.now();

    const encryptedPayload = encryptSosPayload(
      {
        message: 'Emergency! Need immediate medical assistance at river crossing.',
        latitude: 37.7749,
        longitude: -122.4194,
        locationAccuracy: 12.0,
        areaCode: 'SECTOR-NORTH'
      },
      {
        alertId,
        senderId: testDeviceId,
        createdAtEpochMs: createdAt,
        serverPublicKey
      }
    );

    const transcript = buildSignatureTranscript({
      alertId,
      senderId: testDeviceId,
      createdAtEpochMs: createdAt,
      encryptedPayload
    });
    const senderSignature = signCanonicalPayload(transcript, deviceKeys.privateKey);

    const createRes = await request(app)
      .post('/api/sos')
      .set('Authorization', `Bearer ${deviceToken}`)
      .send({
        alertId,
        senderId: testDeviceId,
        encryptedPayload,
        senderSignature,
        createdTimestamp: createdAt,
        hopCount: 0,
        areaCode: 'SECTOR-NORTH'
      });

    expect(createRes.status).toBe(201);
    expect(createRes.body.data.duplicate).toBe(false);
    expect(createRes.body.data.alert.alertId).toBe(alertId);
    expect(createRes.body.data.alert.message).toBe(
      'Emergency! Need immediate medical assistance at river crossing.'
    );

    // Duplicate submission must be idempotent and NOT create a second record
    const dupRes = await request(app)
      .post('/api/sos')
      .set('Authorization', `Bearer ${deviceToken}`)
      .send({
        alertId,
        senderId: testDeviceId,
        encryptedPayload,
        senderSignature,
        createdTimestamp: createdAt,
        hopCount: 0
      });

    expect(dupRes.status).toBe(200);
    expect(dupRes.body.data.duplicate).toBe(true);

    // 21-word payload must fail server validation
    const tooLongId = crypto.randomUUID();
    const tooLongTs = Date.now();
    const tooLongPayload = encryptSosPayload(
      {
        message: Array.from({ length: 21 }, (_, i) => `word${i}`).join(' '),
        latitude: 37.77,
        longitude: -122.41
      },
      {
        alertId: tooLongId,
        senderId: testDeviceId,
        createdAtEpochMs: tooLongTs,
        serverPublicKey
      }
    );
    const badSosRes = await request(app)
      .post('/api/sos')
      .set('Authorization', `Bearer ${deviceToken}`)
      .send({
        alertId: tooLongId,
        senderId: testDeviceId,
        encryptedPayload: tooLongPayload,
        createdTimestamp: tooLongTs,
        hopCount: 0
      });
    expect(badSosRes.status).toBe(400);
    expect(badSosRes.body.error.code).toBe('INVALID_SOS_MESSAGE');
  });

  it('enforces RBAC on alerts and allows acknowledgement + device sync', async () => {
    const offlineAlertId = crypto.randomUUID();
    createdAlertIds.push(offlineAlertId);
    const createdAt = Date.now() - 60000;

    const encryptedPayload = encryptSosPayload(
      {
        message: 'Power outage and flooding near Sector North shelter.',
        latitude: 37.8044,
        longitude: -122.2712,
        locationAccuracy: 15.0,
        areaCode: 'SECTOR-NORTH'
      },
      {
        alertId: offlineAlertId,
        senderId: testDeviceId,
        createdAtEpochMs: createdAt,
        serverPublicKey
      }
    );

    // Relay device uploads multi-hop offline SOS via /api/sync
    const syncRes = await request(app)
      .post('/api/sync')
      .set('X-Device-Token', relayToken)
      .send({
        deviceId: relayDeviceId,
        alerts: [
          {
            alertId: offlineAlertId,
            senderId: testDeviceId,
            encryptedPayload,
            createdTimestamp: createdAt,
            hopCount: 3,
            areaCode: 'SECTOR-NORTH'
          }
        ]
      });

    expect(syncRes.status).toBe(200);
    expect(syncRes.body.data.uploadedCount).toBe(1);
    expect(syncRes.body.data.duplicatesSkipped).toBe(0);

    // SECTOR-SOUTH Area Admin must NOT access SECTOR-NORTH alert
    const southAccess = await request(app)
      .get(`/api/alerts/${offlineAlertId}`)
      .set('Authorization', `Bearer ${areaSouthToken}`);
    expect(southAccess.status).toBe(403);

    // SECTOR-NORTH Area Admin CAN view and acknowledge
    const northAck = await request(app)
      .post(`/api/alerts/${offlineAlertId}/acknowledge`)
      .set('Authorization', `Bearer ${areaNorthToken}`)
      .send({ notes: 'Dispatching ambulance team 2.' });
    expect(northAck.status).toBe(200);
    expect(northAck.body.data.alert.acknowledgementStatus).toBe('ACKNOWLEDGED');
    expect(northAck.body.data.alert.deliveryStatus).toBe('ACKNOWLEDGED');

    // Original sender device retrieves acknowledgement via /api/sync/pending
    const pendingRes = await request(app)
      .get('/api/sync/pending')
      .set('Authorization', `Bearer ${deviceToken}`);
    expect(pendingRes.status).toBe(200);
    const ackedIds = pendingRes.body.data.acknowledgedAlerts.map((a) => a.alertId);
    expect(ackedIds).toContain(offlineAlertId);

    // Main Admin dashboard stats reflect alerts
    const dashRes = await request(app)
      .get('/api/admin/dashboard')
      .set('Authorization', `Bearer ${mainAdminToken}`);
    expect(dashRes.status).toBe(200);
    expect(dashRes.body.data.stats.totalAlerts).toBeGreaterThanOrEqual(2);
    expect(dashRes.body.data.stats.multiHopAlerts).toBeGreaterThanOrEqual(1);
  });

  it('allows only MAIN_ADMIN to manage Area Admin accounts', async () => {
    const newAreaEmail = `area.east.${Date.now()}@disastermesh.org`;
    createdUserEmails.push(newAreaEmail);

    const forbiddenCreate = await request(app)
      .post('/api/admin/area-admins')
      .set('Authorization', `Bearer ${areaNorthToken}`)
      .send({
        email: newAreaEmail,
        password: 'StrongPassword@123',
        name: 'East Admin',
        areaCode: 'SECTOR-EAST'
      });
    expect(forbiddenCreate.status).toBe(403);

    const mainCreate = await request(app)
      .post('/api/admin/area-admins')
      .set('Authorization', `Bearer ${mainAdminToken}`)
      .send({
        email: newAreaEmail,
        password: 'StrongPassword@123',
        name: 'East Admin',
        areaCode: 'SECTOR-EAST'
      });
    expect(mainCreate.status).toBe(201);
    expect(mainCreate.body.data.areaAdmin.areaCode).toBe('SECTOR-EAST');
  });
});
