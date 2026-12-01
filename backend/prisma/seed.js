const bcrypt = require('bcryptjs');
const { PrismaClient } = require('@prisma/client');

const prisma = new PrismaClient();

async function main() {
  const mainAdminEmail = (process.env.SEED_MAIN_ADMIN_EMAIL || 'main.admin@disastermesh.org').toLowerCase();
  const mainAdminPassword = process.env.SEED_MAIN_ADMIN_PASSWORD || 'DisasterMesh@Admin2026';

  const areaNorthEmail = 'area.north@disastermesh.org';
  const areaSouthEmail = 'area.south@disastermesh.org';
  const areaDefaultPassword = process.env.SEED_AREA_ADMIN_PASSWORD || 'AreaAdmin@2026';

  const mainAdminHash = await bcrypt.hash(mainAdminPassword, 12);
  const areaAdminHash = await bcrypt.hash(areaDefaultPassword, 12);

  await prisma.user.upsert({
    where: { email: mainAdminEmail },
    update: {
      name: 'Main Command Administrator',
      role: 'MAIN_ADMIN',
      isActive: true
    },
    create: {
      email: mainAdminEmail,
      passwordHash: mainAdminHash,
      name: 'Main Command Administrator',
      role: 'MAIN_ADMIN',
      isActive: true
    }
  });

  await prisma.user.upsert({
    where: { email: areaNorthEmail },
    update: {
      name: 'Sector North Area Admin',
      role: 'AREA_ADMIN',
      areaCode: 'SECTOR-NORTH',
      isActive: true
    },
    create: {
      email: areaNorthEmail,
      passwordHash: areaAdminHash,
      name: 'Sector North Area Admin',
      role: 'AREA_ADMIN',
      areaCode: 'SECTOR-NORTH',
      isActive: true
    }
  });

  await prisma.user.upsert({
    where: { email: areaSouthEmail },
    update: {
      name: 'Sector South Area Admin',
      role: 'AREA_ADMIN',
      areaCode: 'SECTOR-SOUTH',
      isActive: true
    },
    create: {
      email: areaSouthEmail,
      passwordHash: areaAdminHash,
      name: 'Sector South Area Admin',
      role: 'AREA_ADMIN',
      areaCode: 'SECTOR-SOUTH',
      isActive: true
    }
  });

  console.log('Seeded DisasterMesh admin accounts:');
  console.log(`- MAIN_ADMIN: ${mainAdminEmail}`);
  console.log(`- AREA_ADMIN (SECTOR-NORTH): ${areaNorthEmail}`);
  console.log(`- AREA_ADMIN (SECTOR-SOUTH): ${areaSouthEmail}`);
  console.log('Note: No fake SOS alerts are seeded in production.');
}

main()
  .catch((err) => {
    console.error('Seed failed:', err);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
