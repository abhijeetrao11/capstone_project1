const { z } = require('zod');

function countWords(text) {
  if (typeof text !== 'string') return 0;
  const trimmed = text.trim();
  if (!trimmed) return 0;
  return trimmed.split(/\s+/).length;
}

const sosMessageSchema = z
  .string()
  .trim()
  .min(1, 'Emergency message cannot be empty')
  .refine((val) => countWords(val) <= 20, {
    message: 'Emergency message must not exceed 20 words'
  });

const alertPayloadSchema = z.object({
  alertId: z.string().uuid('alertId must be a valid UUID'),
  senderId: z.string().min(3).max(128),
  relayedByDeviceId: z.string().min(3).max(128).optional().nullable(),
  encryptedPayload: z.string().min(10, 'encryptedPayload is required'),
  senderSignature: z.string().min(10).optional().nullable(),
  // Optional fallback fields if encryptedPayload is decrypted by server; validated when present
  latitude: z.number().min(-90).max(90).optional(),
  longitude: z.number().min(-180).max(180).optional(),
  locationAccuracy: z.number().min(0).max(100000).optional().nullable(),
  areaCode: z.string().max(64).optional().nullable(),
  createdTimestamp: z.union([z.string().datetime(), z.number().int().positive()]),
  hopCount: z.number().int().min(0).max(50).default(0),
  deliveryStatus: z
    .enum(['QUEUED', 'MESH_FORWARDED', 'SENT_ONLINE', 'DELIVERED', 'ACKNOWLEDGED', 'EXPIRED'])
    .optional(),
  expirationTimestamp: z.union([z.string().datetime(), z.number().int().positive()]).optional()
});

const deviceRegisterSchema = z.object({
  deviceId: z.string().min(3).max(128),
  deviceName: z.string().min(1).max(128),
  publicKey: z.string().min(20),
  role: z.enum(['EMERGENCY_USER', 'AREA_ADMIN']).optional().default('EMERGENCY_USER'),
  areaCode: z.string().max(64).optional().nullable()
});

const loginSchema = z.object({
  email: z.string().email(),
  password: z.string().min(6)
});

const createAreaAdminSchema = z.object({
  email: z.string().email(),
  password: z.string().min(8, 'Password must be at least 8 characters'),
  name: z.string().min(2).max(100),
  areaCode: z.string().min(2).max(64)
});

const acknowledgeAlertSchema = z.object({
  notes: z.string().max(500).optional().nullable(),
  status: z.enum(['ACKNOWLEDGED', 'RESOLVED']).optional().default('ACKNOWLEDGED')
});

const syncUploadSchema = z.object({
  deviceId: z.string().min(3).max(128),
  alerts: z.array(alertPayloadSchema).max(100)
});

module.exports = {
  countWords,
  sosMessageSchema,
  alertPayloadSchema,
  deviceRegisterSchema,
  loginSchema,
  createAreaAdminSchema,
  acknowledgeAlertSchema,
  syncUploadSchema
};
