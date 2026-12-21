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

function validNutritionSubmissionPayload(uid, now) {
  return {
    userId: uid,
    productName: "Ultra Milk Full Cream 1000ml",
    brand: "Ultrajaya",
    netContentValue: 1000,
    netContentUnit: "ml",
    sugarGPerPack: 48,
    proteinGPerPack: 32,
    caloriesKcalPerPack: 600,
    fatGPerPack: 32,
    carbsGPerPack: 48,
    sodiumMgPerPack: 400,
    ingredientsText: "Susu sapi segar",
    servingInfo: "4 sajian per kemasan (250ml)",
    createdAt: now,
  };
}

test("Product catalog allows public get and list for unauthenticated and authenticated users, denies all client writes", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("product_catalog").doc("sku_ultramilk_1000ml").set({
      productName: "Ultra Milk Full Cream 1000ml",
      brand: "Ultrajaya",
      netContentValue: 1000,
      netContentUnit: "ml",
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Guest (unauthenticated) and authenticated reads succeed
  await assertSucceeds(unauthDb.collection("product_catalog").doc("sku_ultramilk_1000ml").get());
  await assertSucceeds(unauthDb.collection("product_catalog").get());
  await assertSucceeds(aliceDb.collection("product_catalog").doc("sku_ultramilk_1000ml").get());
  await assertSucceeds(aliceDb.collection("product_catalog").get());

  // Invalid skuId on get is rejected
  await assertFails(unauthDb.collection("product_catalog").doc("bad sku!").get());

  // Unauthenticated client writes (create, update, delete) are denied
  await assertFails(
    unauthDb.collection("product_catalog").doc("sku_new_unauth").set({ productName: "Fake" })
  );
  await assertFails(
    unauthDb.collection("product_catalog").doc("sku_ultramilk_1000ml").update({ productName: "Tampered" })
  );
  await assertFails(
    unauthDb.collection("product_catalog").doc("sku_ultramilk_1000ml").delete()
  );

  // Authenticated client writes (create, update, delete) are denied
  await assertFails(
    aliceDb.collection("product_catalog").doc("sku_new_auth").set({ productName: "Fake" })
  );
  await assertFails(
    aliceDb.collection("product_catalog").doc("sku_ultramilk_1000ml").update({ productName: "Tampered" })
  );
  await assertFails(
    aliceDb.collection("product_catalog").doc("sku_ultramilk_1000ml").delete()
  );
});

test("Owner can create, get, list, and delete nutrition_submissions; denies unauth, cross-user, updates, and invalid/extra fields", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const aliceSubs = aliceDb.collection("users").doc(ALICE_UID).collection("nutrition_submissions");

  // Unauthenticated user cannot list, get, or create
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("nutrition_submissions").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("nutrition_submissions").doc("sub_1").set(
      validNutritionSubmissionPayload(ALICE_UID, created)
    )
  );

  // Owner can create, get, and list valid submission
  await assertSucceeds(aliceSubs.doc("sub_1").set(validNutritionSubmissionPayload(ALICE_UID, created)));
  await assertSucceeds(aliceSubs.doc("sub_1").get());
  await assertSucceeds(aliceSubs.orderBy("createdAt", "desc").get());

  // Unauthenticated user cannot get, update, or delete existing submission
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("nutrition_submissions").doc("sub_1").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("nutrition_submissions").doc("sub_1").delete()
  );

  // Other user (Bob) cannot list, get, create, update, or delete Alice's submissions
  const bobAliceSubs = bobDb.collection("users").doc(ALICE_UID).collection("nutrition_submissions");
  await assertFails(bobAliceSubs.get());
  await assertFails(bobAliceSubs.doc("sub_1").get());
  await assertFails(bobAliceSubs.doc("sub_bob").set(validNutritionSubmissionPayload(ALICE_UID, created)));
  await assertFails(bobAliceSubs.doc("sub_1").update({ brand: "Hacked" }));
  await assertFails(bobAliceSubs.doc("sub_1").delete());

  // Owner is denied update (submissions are immutable after creation)
  await assertFails(aliceSubs.doc("sub_1").update({ brand: "Edited Brand" }));

  // Reject extra/ghost fields
  await assertFails(
    aliceSubs.doc("sub_extra").set({
      ...validNutritionSubmissionPayload(ALICE_UID, created),
      verified: true,
    })
  );

  // Reject missing required field
  const missingField = validNutritionSubmissionPayload(ALICE_UID, created);
  delete missingField.servingInfo;
  await assertFails(aliceSubs.doc("sub_missing").set(missingField));

  // Reject mismatched userId
  await assertFails(
    aliceSubs.doc("sub_wrong_uid").set(validNutritionSubmissionPayload(BOB_UID, created))
  );

  // Reject invalid field values and bounds
  await assertFails(
    aliceSubs.doc("sub_empty_name").set({
      ...validNutritionSubmissionPayload(ALICE_UID, created),
      productName: "",
    })
  );
  await assertFails(
    aliceSubs.doc("sub_bad_unit").set({
      ...validNutritionSubmissionPayload(ALICE_UID, created),
      netContentUnit: "kg",
    })
  );
  await assertFails(
    aliceSubs.doc("sub_zero_net").set({
      ...validNutritionSubmissionPayload(ALICE_UID, created),
      netContentValue: 0,
    })
  );
  await assertFails(
    aliceSubs.doc("sub_neg_sugar").set({
      ...validNutritionSubmissionPayload(ALICE_UID, created),
      sugarGPerPack: -1,
    })
  );
  await assertFails(
    aliceSubs.doc("sub_high_sodium").set({
      ...validNutritionSubmissionPayload(ALICE_UID, created),
      sodiumMgPerPack: 100001,
    })
  );
  await assertFails(
    aliceSubs.doc("sub_long_ingredients").set({
      ...validNutritionSubmissionPayload(ALICE_UID, created),
      ingredientsText: "a".repeat(1201),
    })
  );
  await assertFails(
    aliceSubs.doc("sub_future_ts").set(
      validNutritionSubmissionPayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );

  // Owner can delete their own submission
  await assertSucceeds(aliceSubs.doc("sub_1").delete());
});

test("scan_history accepts up to 20 SKUs and rejects counts or summaryItems exceeding 20", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const colRef = aliceDb.collection("users").doc(ALICE_UID).collection("scan_history");

  const makeSummaryItem = (index) => ({
    name: `Produk ${index}`,
    priceIdr: 10000 + index * 500,
    netContentValue: 500,
    netContentUnit: "ml",
    pricePer100Unit: 2000,
    sugarGPerPack: 10,
    proteinGPerPack: 5,
    caloriesKcalPerPack: 150,
    shortInsight: "Hemat.",
  });

  const twentyItems = Array.from({ length: 20 }, (_, i) => makeSummaryItem(i + 1));
  const twentyOneItems = Array.from({ length: 21 }, (_, i) => makeSummaryItem(i + 1));

  // Accepts itemCount: 20, fakePromoCount: 20, highSugarCount: 20, summaryItems.length: 20
  await assertSucceeds(
    colRef.doc("scan_20").set({
      ...validScanPayload(ALICE_UID, created),
      itemCount: 20,
      fakePromoCount: 20,
      highSugarCount: 20,
      summaryItems: twentyItems,
    })
  );

  // Rejects itemCount: 21
  await assertFails(
    colRef.doc("scan_21_items").set({
      ...validScanPayload(ALICE_UID, created),
      itemCount: 21,
      summaryItems: twentyItems,
    })
  );

  // Rejects fakePromoCount: 21
  await assertFails(
    colRef.doc("scan_21_promo").set({
      ...validScanPayload(ALICE_UID, created),
      fakePromoCount: 21,
    })
  );

  // Rejects highSugarCount: 21
  await assertFails(
    colRef.doc("scan_21_sugar").set({
      ...validScanPayload(ALICE_UID, created),
      highSugarCount: 21,
    })
  );

  // Rejects summaryItems with 21 entries
  await assertFails(
    colRef.doc("scan_21_summary").set({
      ...validScanPayload(ALICE_UID, created),
      itemCount: 20,
      summaryItems: twentyOneItems,
    })
  );
});

test("favorites accepts optional valid category, omits category for legacy clients, and rejects invalid or mutated category", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const aliceFavs = aliceDb.collection("users").doc(ALICE_UID).collection("favorites");

  // Legacy client payload without category succeeds
  await assertSucceeds(
    aliceFavs.doc("fav_no_category").set(validFavoritePayload(ALICE_UID, created))
  );

  // Payload with category: 'NON_FOOD' succeeds
  await assertSucceeds(
    aliceFavs.doc("fav_non_food").set({
      ...validFavoritePayload(ALICE_UID, created),
      category: "NON_FOOD",
    })
  );

  // Payload with category: 'FOOD_BEVERAGE' succeeds
  await assertSucceeds(
    aliceFavs.doc("fav_food_bev").set({
      ...validFavoritePayload(ALICE_UID, created),
      category: "FOOD_BEVERAGE",
    })
  );

  // Partial update on a favorite with category still works for allowed mutable fields
  await assertSucceeds(
    aliceFavs.doc("fav_non_food").update({
      purchased: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid category value on create
  await assertFails(
    aliceFavs.doc("fav_invalid_category").set({
      ...validFavoritePayload(ALICE_UID, created),
      category: "INVALID",
    })
  );

  // Reject non-string / null category on create
  await assertFails(
    aliceFavs.doc("fav_null_category").set({
      ...validFavoritePayload(ALICE_UID, created),
      category: null,
    })
  );

  // Reject mutating category on update (immutable after create)
  await assertFails(
    aliceFavs.doc("fav_non_food").update({
      category: "FOOD_BEVERAGE",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

function validVisualEmbeddingPayload(uid, now) {
  return {
    contributorUid: uid,
    productKey: "ultrajaya_ultra_milk_full_cream_1000ml",
    brand: "Ultrajaya",
    canonicalName: "Ultra Milk Full Cream 1000ml",
    netContentValue: 1000,
    netContentUnit: "ml",
    category: "FOOD_BEVERAGE",
    sugarGPerPack: 48,
    proteinGPerPack: 32,
    caloriesKcalPerPack: 600,
    isNutritionVerified: true,
    embeddingModel: "mobilenet_v3_small",
    embeddingBase64: "A".repeat(256),
    sampleCount: 3,
    reportCount: 0,
    createdAt: now,
    updatedAt: now,
  };
}

test("visual_embeddings allows public get and list for guests and authenticated users, denies unauthenticated writes", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("visual_embeddings").doc("emb_ultramilk_1").set(
      validVisualEmbeddingPayload(ALICE_UID, created)
    );
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Guest Mode and authenticated reads succeed
  await assertSucceeds(unauthDb.collection("visual_embeddings").doc("emb_ultramilk_1").get());
  await assertSucceeds(unauthDb.collection("visual_embeddings").get());
  await assertSucceeds(aliceDb.collection("visual_embeddings").doc("emb_ultramilk_1").get());
  await assertSucceeds(bobDb.collection("visual_embeddings").get());

  // Invalid document ID on get is rejected
  await assertFails(unauthDb.collection("visual_embeddings").doc("bad id!").get());

  // Unauthenticated create, update, and delete are denied
  await assertFails(
    unauthDb.collection("visual_embeddings").doc("emb_unauth").set(
      validVisualEmbeddingPayload(ALICE_UID, created)
    )
  );
  await assertFails(
    unauthDb.collection("visual_embeddings").doc("emb_ultramilk_1").update({
      sampleCount: 4,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    unauthDb.collection("visual_embeddings").doc("emb_ultramilk_1").delete()
  );
});

test("visual_embeddings enforces contributor ownership, immutable fields, strict schema, and anti-poisoning bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const aliceCol = aliceDb.collection("visual_embeddings");
  const bobCol = bobDb.collection("visual_embeddings");

  // Contributor can create valid embedding
  await assertSucceeds(
    aliceCol.doc("emb_alice_1").set(validVisualEmbeddingPayload(ALICE_UID, created))
  );

  // Boundary checks: empty brand, min/max embeddingBase64 length, max sampleCount, NON_FOOD
  await assertSucceeds(
    aliceCol.doc("emb_alice_bounds").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      brand: "",
      category: "NON_FOOD",
      embeddingBase64: "B".repeat(64),
      sampleCount: 1,
    })
  );
  await assertSucceeds(
    aliceCol.doc("emb_alice_max_vec").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      embeddingBase64: "C".repeat(16384),
      sampleCount: 500,
    })
  );

  // Owner can update mutable fields on their own embedding
  await assertSucceeds(
    aliceCol.doc("emb_alice_1").update({
      embeddingBase64: "D".repeat(512),
      sampleCount: 4,
      canonicalName: "Ultra Milk Full Cream 1L",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Another authenticated user (Bob) cannot create under Alice's contributorUid
  await assertFails(
    bobCol.doc("emb_spoof").set(validVisualEmbeddingPayload(ALICE_UID, created))
  );

  // Bob cannot overwrite, partially update, or delete Alice's embedding
  await assertFails(
    bobCol.doc("emb_alice_1").update({
      sampleCount: 5,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobCol.doc("emb_alice_1").set(validVisualEmbeddingPayload(BOB_UID, created))
  );
  await assertFails(bobCol.doc("emb_alice_1").delete());

  // Reject non-zero reportCount on create
  await assertFails(
    aliceCol.doc("emb_bad_report").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      reportCount: 1,
    })
  );

  // Reject ghost/extra fields (e.g. photoUrl, id, isAdmin) on create and update
  await assertFails(
    aliceCol.doc("emb_extra").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      photoUrl: "https://example.com/photo.jpg",
    })
  );
  await assertFails(
    aliceCol.doc("emb_alice_1").update({
      extraField: "poison",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject missing required field on create
  const missingModel = validVisualEmbeddingPayload(ALICE_UID, created);
  delete missingModel.embeddingModel;
  await assertFails(aliceCol.doc("emb_missing").set(missingModel));

  // Reject mutating immutable fields (contributorUid, createdAt, reportCount) on update
  await assertFails(
    aliceCol.doc("emb_alice_1").update({
      contributorUid: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceCol.doc("emb_alice_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceCol.doc("emb_alice_1").update({
      reportCount: 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject oversized or undersized embeddingBase64 (anti-blob / anti-photo poisoning) on create & update
  await assertFails(
    aliceCol.doc("emb_too_big").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      embeddingBase64: "X".repeat(16385),
    })
  );
  await assertFails(
    aliceCol.doc("emb_too_small").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      embeddingBase64: "X".repeat(63),
    })
  );
  await assertFails(
    aliceCol.doc("emb_alice_1").update({
      embeddingBase64: "X".repeat(16385),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid types and range violations
  await assertFails(
    aliceCol.doc("emb_float_sample").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      sampleCount: 2.5,
    })
  );
  await assertFails(
    aliceCol.doc("emb_over_sample").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      sampleCount: 501,
    })
  );
  await assertFails(
    aliceCol.doc("emb_short_key").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      productKey: "ab",
    })
  );
  await assertFails(
    aliceCol.doc("emb_short_name").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      canonicalName: "A",
    })
  );
  await assertFails(
    aliceCol.doc("emb_bad_model").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      embeddingModel: "v3",
    })
  );
  await assertFails(
    aliceCol.doc("emb_bad_unit").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      netContentUnit: "liter",
    })
  );
  await assertFails(
    aliceCol.doc("emb_bad_cat").set({
      ...validVisualEmbeddingPayload(ALICE_UID, created),
      category: "ELECTRONICS",
    })
  );
  await assertFails(
    aliceCol.doc("emb_future_ts").set(
      validVisualEmbeddingPayload(ALICE_UID, new Date(Date.now() + 60000))
    )
  );
  await assertFails(
    aliceCol.doc("emb_alice_1").update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // If Admin SDK previously incremented reportCount, owner can still update embedding without tampering reportCount
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("visual_embeddings").doc("emb_alice_1").update({
      reportCount: 3,
    });
  });
  await assertSucceeds(
    aliceCol.doc("emb_alice_1").update({
      sampleCount: 6,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Owner cannot reset reportCount back to 0
  await assertFails(
    aliceCol.doc("emb_alice_1").update({
      reportCount: 0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner can delete their own embedding
  await assertSucceeds(aliceCol.doc("emb_alice_1").delete());
});
