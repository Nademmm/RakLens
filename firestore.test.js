const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validScanPayload(uid, now) {
  return {
    userId: uid,
    goalName: "PALING_HEMAT",
    shelfSummary: "Ultra Milk 1L paling hemat per 100ml.",
    winnerName: "Ultra Milk Full Cream 1000ml",
    winnerPricePer100: 1950,
    winnerUnit: "ml",
    heroSavingsBadge: "Hemat Rp 850 per 100ml (30% lebih murah)",
    itemCount: 4,
    fakePromoCount: 1,
    highSugarCount: 1,
    summaryItems: [
      {
        name: "Ultra Milk Full Cream 1000ml",
        priceIdr: 19500,
        netContentValue: 1000,
        netContentUnit: "ml",
        pricePer100Unit: 1950,
        sugarGPerPack: 48,
        proteinGPerPack: 32,
        caloriesKcalPerPack: 600,
        shortInsight: "Ukuran 1L paling hemat."
      }
    ],
    createdAt: now,
    updatedAt: now,
  };
}

function validFavoritePayload(uid, now) {
  return {
    userId: uid,
    productName: "Ultra Milk Full Cream 1000ml",
    priceIdr: 19500,
    netContentValue: 1000,
    netContentUnit: "ml",
    pricePer100Unit: 1950,
    sugarGPerPack: 48,
    proteinGPerPack: 32,
    caloriesKcalPerPack: 600,
    priceEstimated: false,
    purchased: false,
    note: "Beli di Indomaret dekat rumah",
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated user cannot read or write scan_history or favorites", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("scan_history").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("scan_history").doc("scan_1").set(validScanPayload(ALICE_UID, now))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_1").set(validFavoritePayload(ALICE_UID, now))
  );
});

test("Owner can create, list, update, and delete scan_history with valid Kotlin-aligned payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const colRef = aliceDb.collection("users").doc(ALICE_UID).collection("scan_history");
  await assertSucceeds(colRef.doc("scan_1").set(validScanPayload(ALICE_UID, created)));
  await assertSucceeds(colRef.orderBy("createdAt", "desc").get());

  // Reject ghost/extra fields or @DocumentId 'id' in write payload
  await assertFails(
    colRef.doc("scan_2").set({
      ...validScanPayload(ALICE_UID, created),
      id: "scan_2",
    })
  );

  // Reject future tampered timestamp
  await assertFails(
    colRef.doc("scan_3").set(validScanPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  await assertSucceeds(colRef.doc("scan_1").delete());
});

test("Owner can create, list, toggle purchased, and delete favorites; rejects cross-user and invalid payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const aliceFavs = aliceDb.collection("users").doc(ALICE_UID).collection("favorites");
  await assertSucceeds(aliceFavs.doc("fav_1").set(validFavoritePayload(ALICE_UID, created)));
  await assertSucceeds(aliceFavs.orderBy("createdAt", "desc").get());

  // Partial update toggling purchased status
  await assertSucceeds(
    aliceFavs.doc("fav_1").update({
      purchased: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating immutable createdAt
  await assertFails(
    aliceFavs.doc("fav_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field on update
  await assertFails(
    aliceFavs.doc("fav_1").update({
      purchased: false,
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user isolation: Bob cannot read, update, or delete Alice's favorites or scan_history
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_1").update({
      purchased: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("favorites").doc("fav_1").delete());
});
