const express = require('express');
const { getHealth } = require('../controllers/healthController');
const { login, getMe, getPublicCryptoConfig } = require('../controllers/authController');
const { registerDevice, listDevices } = require('../controllers/deviceController');
const {
  createSos,
  listAlerts,
  getAlertById,
  acknowledgeAlert
} = require('../controllers/sosController');
const { syncAlerts, getPendingSync } = require('../controllers/syncController');
const {
  getDashboardStats,
  listAreaAdmins,
  createAreaAdmin,
  updateAreaAdmin
} = require('../controllers/adminController');
const {
  authenticateUser,
  requireRole,
  authenticateDeviceOrUser
} = require('../middleware/auth');

const router = express.Router();

// Health & Crypto public config
router.get('/health', getHealth);
router.get('/crypto/public-key', getPublicCryptoConfig);

// Authentication
router.post('/auth/login', login);
router.get('/auth/me', authenticateUser, getMe);

// Device management
router.post('/devices/register', registerDevice);
router.get('/devices', authenticateUser, requireRole('MAIN_ADMIN', 'AREA_ADMIN'), listDevices);

// SOS Alerts
router.post('/sos', authenticateDeviceOrUser, createSos);
router.get('/alerts', authenticateDeviceOrUser, listAlerts);
router.get('/alerts/:id', authenticateDeviceOrUser, getAlertById);
router.post(
  '/alerts/:id/acknowledge',
  authenticateUser,
  requireRole('MAIN_ADMIN', 'AREA_ADMIN'),
  acknowledgeAlert
);

// Synchronisation
router.post('/sync', authenticateDeviceOrUser, syncAlerts);
router.get('/sync/pending', authenticateDeviceOrUser, getPendingSync);

// Admin dashboard & Area Admin management
router.get(
  '/admin/dashboard',
  authenticateUser,
  requireRole('MAIN_ADMIN', 'AREA_ADMIN'),
  getDashboardStats
);
router.get('/admin/area-admins', authenticateUser, requireRole('MAIN_ADMIN'), listAreaAdmins);
router.post('/admin/area-admins', authenticateUser, requireRole('MAIN_ADMIN'), createAreaAdmin);
router.patch(
  '/admin/area-admins/:id',
  authenticateUser,
  requireRole('MAIN_ADMIN'),
  updateAreaAdmin
);

module.exports = router;
