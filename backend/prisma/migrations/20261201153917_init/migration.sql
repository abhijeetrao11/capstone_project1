-- CreateEnum
CREATE TYPE "UserRole" AS ENUM ('EMERGENCY_USER', 'AREA_ADMIN', 'MAIN_ADMIN');

-- CreateEnum
CREATE TYPE "DeliveryStatus" AS ENUM ('QUEUED', 'MESH_FORWARDED', 'SENT_ONLINE', 'DELIVERED', 'ACKNOWLEDGED', 'EXPIRED');

-- CreateEnum
CREATE TYPE "AcknowledgementStatus" AS ENUM ('PENDING', 'ACKNOWLEDGED', 'RESOLVED');

-- CreateEnum
CREATE TYPE "SyncType" AS ENUM ('UPLOAD', 'DOWNLOAD', 'BIDIRECTIONAL');

-- CreateEnum
CREATE TYPE "SyncStatus" AS ENUM ('SUCCESS', 'PARTIAL', 'FAILED');

-- CreateTable
CREATE TABLE "users" (
    "id" TEXT NOT NULL,
    "email" TEXT NOT NULL,
    "password_hash" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "role" "UserRole" NOT NULL DEFAULT 'EMERGENCY_USER',
    "area_code" TEXT,
    "is_active" BOOLEAN NOT NULL DEFAULT true,
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "users_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "devices" (
    "id" TEXT NOT NULL,
    "device_id" TEXT NOT NULL,
    "device_name" TEXT NOT NULL,
    "public_key" TEXT NOT NULL,
    "role" "UserRole" NOT NULL DEFAULT 'EMERGENCY_USER',
    "area_code" TEXT,
    "device_token_hash" TEXT,
    "is_authorized" BOOLEAN NOT NULL DEFAULT true,
    "user_id" TEXT,
    "last_seen_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "devices_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "sos_alerts" (
    "id" TEXT NOT NULL,
    "alert_id" TEXT NOT NULL,
    "sender_id" TEXT NOT NULL,
    "sender_user_id" TEXT,
    "relayed_by_device_id" TEXT,
    "encrypted_payload" TEXT NOT NULL,
    "sender_signature" TEXT,
    "message" TEXT NOT NULL,
    "latitude" DOUBLE PRECISION NOT NULL,
    "longitude" DOUBLE PRECISION NOT NULL,
    "location_accuracy" DOUBLE PRECISION,
    "area_code" TEXT,
    "created_timestamp" TIMESTAMP(3) NOT NULL,
    "received_timestamp" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "hop_count" INTEGER NOT NULL DEFAULT 0,
    "delivery_status" "DeliveryStatus" NOT NULL DEFAULT 'DELIVERED',
    "acknowledgement_status" "AcknowledgementStatus" NOT NULL DEFAULT 'PENDING',
    "expiration_timestamp" TIMESTAMP(3) NOT NULL,
    "updated_at" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "sos_alerts_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "alert_acknowledgements" (
    "id" TEXT NOT NULL,
    "alert_id" TEXT NOT NULL,
    "acknowledged_by_user_id" TEXT NOT NULL,
    "acknowledged_by_role" "UserRole" NOT NULL,
    "notes" TEXT,
    "acknowledged_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "alert_acknowledgements_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "device_syncs" (
    "id" TEXT NOT NULL,
    "device_id" TEXT NOT NULL,
    "sync_type" "SyncType" NOT NULL DEFAULT 'BIDIRECTIONAL',
    "uploaded_count" INTEGER NOT NULL DEFAULT 0,
    "duplicates_skipped" INTEGER NOT NULL DEFAULT 0,
    "pending_acks_returned" INTEGER NOT NULL DEFAULT 0,
    "status" "SyncStatus" NOT NULL DEFAULT 'SUCCESS',
    "synced_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "device_syncs_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "audit_logs" (
    "id" TEXT NOT NULL,
    "actor_user_id" TEXT,
    "actor_device_id" TEXT,
    "action" TEXT NOT NULL,
    "resource_type" TEXT NOT NULL,
    "resource_id" TEXT,
    "details" JSONB,
    "ip_address" TEXT,
    "created_at" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "audit_logs_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE UNIQUE INDEX "users_email_key" ON "users"("email");

-- CreateIndex
CREATE UNIQUE INDEX "devices_device_id_key" ON "devices"("device_id");

-- CreateIndex
CREATE INDEX "devices_role_idx" ON "devices"("role");

-- CreateIndex
CREATE INDEX "devices_area_code_idx" ON "devices"("area_code");

-- CreateIndex
CREATE UNIQUE INDEX "sos_alerts_alert_id_key" ON "sos_alerts"("alert_id");

-- CreateIndex
CREATE INDEX "sos_alerts_sender_id_idx" ON "sos_alerts"("sender_id");

-- CreateIndex
CREATE INDEX "sos_alerts_acknowledgement_status_idx" ON "sos_alerts"("acknowledgement_status");

-- CreateIndex
CREATE INDEX "sos_alerts_delivery_status_idx" ON "sos_alerts"("delivery_status");

-- CreateIndex
CREATE INDEX "sos_alerts_area_code_idx" ON "sos_alerts"("area_code");

-- CreateIndex
CREATE INDEX "sos_alerts_created_timestamp_idx" ON "sos_alerts"("created_timestamp");

-- CreateIndex
CREATE INDEX "sos_alerts_expiration_timestamp_idx" ON "sos_alerts"("expiration_timestamp");

-- CreateIndex
CREATE INDEX "alert_acknowledgements_alert_id_idx" ON "alert_acknowledgements"("alert_id");

-- CreateIndex
CREATE INDEX "device_syncs_device_id_idx" ON "device_syncs"("device_id");

-- CreateIndex
CREATE INDEX "device_syncs_synced_at_idx" ON "device_syncs"("synced_at");

-- CreateIndex
CREATE INDEX "audit_logs_action_idx" ON "audit_logs"("action");

-- CreateIndex
CREATE INDEX "audit_logs_created_at_idx" ON "audit_logs"("created_at");

-- AddForeignKey
ALTER TABLE "devices" ADD CONSTRAINT "devices_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "sos_alerts" ADD CONSTRAINT "sos_alerts_sender_user_id_fkey" FOREIGN KEY ("sender_user_id") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "alert_acknowledgements" ADD CONSTRAINT "alert_acknowledgements_alert_id_fkey" FOREIGN KEY ("alert_id") REFERENCES "sos_alerts"("alert_id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "alert_acknowledgements" ADD CONSTRAINT "alert_acknowledgements_acknowledged_by_user_id_fkey" FOREIGN KEY ("acknowledged_by_user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "device_syncs" ADD CONSTRAINT "device_syncs_device_id_fkey" FOREIGN KEY ("device_id") REFERENCES "devices"("device_id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "audit_logs" ADD CONSTRAINT "audit_logs_actor_user_id_fkey" FOREIGN KEY ("actor_user_id") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE;
