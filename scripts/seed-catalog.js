/**
 * Admin Seeder Script for RakLens Cloud Product Catalog (`/product_catalog`).
 *
 * Usage:
 *   1. npm install firebase-admin
 *   2. Set GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json
 *   3. node scripts/seed-catalog.js
 *
 * Updates existing SKU documents and inserts new ones directly into the named
 * Firestore database without needing an Android APK release.
 */

const fs = require("node:fs");
const path = require("node:path");
const { initializeApp, applicationDefault } = require("firebase-admin/app");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-a66c2486-8e8b-46b7-9f0b-c5376e3eb364";

async function main() {
  const catalogPath = path.resolve(__dirname, "../catalog/indonesia_catalog.json");
  const raw = fs.readFileSync(catalogPath, "utf8");
  const entries = JSON.parse(raw);

  if (!Array.isArray(entries) || entries.length === 0) {
    throw new Error("catalog/indonesia_catalog.json must be a non-empty JSON array.");
  }

  initializeApp({ credential: applicationDefault() });
  const db = getFirestore(DATABASE_ID);

  const collection = db.collection("product_catalog");
  let written = 0;

  for (let i = 0; i < entries.length; i += 400) {
    const batch = db.batch();
    const chunk = entries.slice(i, i + 400);
    for (const item of chunk) {
      if (!item.id || !item.canonicalName) {
        throw new Error(`Invalid catalog item missing id or canonicalName: ${JSON.stringify(item)}`);
      }
      const { id, ...fields } = item;
      batch.set(
        collection.doc(id),
        {
          ...fields,
          updatedAt: FieldValue.serverTimestamp(),
        },
        { merge: true }
      );
      written++;
    }
    await batch.commit();
  }

  console.log(`Seeded ${written} verified SKU profiles into '${DATABASE_ID}' /product_catalog.`);
}

main().catch((err) => {
  console.error("Failed to seed product_catalog:", err);
  process.exit(1);
});
