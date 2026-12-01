const { generateEcKeyPair } = require('./crypto');

const serverKeys = generateEcKeyPair();
const areaKeys = generateEcKeyPair();

console.log('# Add these to your .env or Vercel Environment Variables:\n');
console.log(`SERVER_ECDH_PUBLIC_KEY="${serverKeys.publicKey}"`);
console.log(`SERVER_ECDH_PRIVATE_KEY="${serverKeys.privateKey}"`);
console.log(`AREA_ECDH_PUBLIC_KEY="${areaKeys.publicKey}"`);
console.log(`AREA_ECDH_PRIVATE_KEY="${areaKeys.privateKey}"`);
