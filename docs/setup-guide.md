# DisasterMesh Setup, Build, Testing & Deployment Guide

## 1. Prerequisites
- **Node.js**: v20+ (verified on v24.19.0) & npm
- **PostgreSQL**: v15+ (local PostgreSQL or hosted Neon / Supabase)
- **Android Studio** (with Android SDK Platform API 36/37 and JDK 17+)
- **Vercel CLI** (optional for CLI deployment, or connect Git repository to Vercel)

---

## 2. Backend Setup & Local Testing (`backend/`)

1. Install dependencies:
   ```bash
   cd backend
   npm install
   ```
2. Generate EC P-256 encryption keys:
   ```bash
   npm run keygen
   ```
3. Configure environment variables:
   ```bash
   cp .env.example .env
   # Edit .env and set DATABASE_URL, JWT_SECRET, SERVER_ECDH_PUBLIC_KEY,
   # SERVER_ECDH_PRIVATE_KEY, AREA_ECDH_PUBLIC_KEY, AREA_ECDH_PRIVATE_KEY
   ```
4. Run PostgreSQL migrations & seed admin accounts:
   ```bash
   npx prisma generate
   npx prisma migrate deploy
   npm run prisma:seed
   ```
   Default seeded accounts (change passwords in production):
   - `MAIN_ADMIN`: `main.admin@disastermesh.org` / `DisasterMesh@Admin2026`
   - `AREA_ADMIN` (`SECTOR-NORTH`): `area.north@disastermesh.org` / `AreaAdmin@2026`
   - `AREA_ADMIN` (`SECTOR-SOUTH`): `area.south@disastermesh.org` / `AreaAdmin@2026`
5. Start backend locally:
   ```bash
   npm run dev
   ```
6. Run backend unit & PostgreSQL integration tests:
   ```bash
   npm test
   ```

---

## 3. Main Admin Dashboard Setup (`admin-dashboard/`)

1. Install dependencies:
   ```bash
   cd admin-dashboard
   npm install
   ```
2. Configure backend API URL:
   ```bash
   cp .env.example .env
   # Set VITE_API_BASE_URL=http://localhost:4000 (or your deployed Vercel backend URL)
   ```
3. Run locally:
   ```bash
   npm run dev
   ```
4. Run tests & production build:
   ```bash
   npm test
   npm run build
   ```

---

## 4. Vercel Deployment (Backend + Dashboard)

### Step A: Provision Hosted PostgreSQL (Neon or Supabase)
1. Create a PostgreSQL database in Neon or Supabase and copy the pooled/direct `DATABASE_URL`.
2. Run migrations and seed against the hosted database from `backend/`:
   ```bash
   DATABASE_URL="postgresql://..." npx prisma migrate deploy
   DATABASE_URL="postgresql://..." npm run prisma:seed
   ```

### Step B: Deploy Backend to Vercel
1. Create a Vercel project with **Root Directory** set to `backend`.
2. `backend/vercel.json` routes all requests to `api/index.js` (`@vercel/node`).
3. Add Vercel Environment Variables:
   - `DATABASE_URL`
   - `JWT_SECRET`
   - `CORS_ORIGINS` (set to your deployed dashboard URL)
   - `SERVER_ECDH_PUBLIC_KEY`
   - `SERVER_ECDH_PRIVATE_KEY`
   - `AREA_ECDH_PUBLIC_KEY`
   - `AREA_ECDH_PRIVATE_KEY`
   - `NODE_ENV=production`
4. Deploy (`vercel --prod` or push to Git). Verify `GET https://<your-api>.vercel.app/api/health`.

### Step C: Deploy Main Admin Dashboard to Vercel
1. Create a second Vercel project with **Root Directory** set to `admin-dashboard`.
2. Set Environment Variable:
   - `VITE_API_BASE_URL=https://<your-api>.vercel.app`
3. Deploy (`vercel --prod`).

---

## 5. Android Application Setup (`android-app/`)

1. Open `android-app/` in Android Studio.
2. Configure the single API base URL and server public key in `android-app/gradle.properties` (or `local.properties` / CLI `-P` flags):
   ```properties
   DISASTERMESH_API_BASE_URL=https://<your-api>.vercel.app
   DISASTERMESH_SERVER_PUBLIC_KEY=<your-SERVER_ECDH_PUBLIC_KEY>
   ```
   *(Users can also update the API Base URL at runtime via the gear Settings button in the app.)*
3. Build APK and run JVM unit tests:
   ```bash
   cd android-app
   ./gradlew testDebugUnitTest assembleDebug
   ```
4. Install on physical Android devices (API 26+) to test live BLE multi-hop forwarding:
   ```bash
   ./gradlew installDebug
   ```
