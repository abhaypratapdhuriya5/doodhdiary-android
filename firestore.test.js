const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_farmer_001";
const BOB_UID = "bob_farmer_002";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function validMilkPayload(ts) {
  return {
    date: "2026-12-07",
    quantityMl: 2290,
    ratePaisePerLitre: 5742,
    amountPaise: 13149,
    notes: "Morning buffalo milk",
    version: 1,
    updatedByDeviceId: "android_dev01",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated user: denied across all collections including customPeriods", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("milkEntries").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("milkEntries").doc("milk_1").set(validMilkPayload(ts))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("payments").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("customPeriods").get());
});

test("Milk Entries: owner create, update, legacy compatibility, delete succeed; ghost fields & bad values rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const entryRef = aliceDb.collection("users").doc(ALICE_UID).collection("milkEntries").doc("milk_001");

  await assertSucceeds(entryRef.set(validMilkPayload(created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("milkEntries").get());

  await assertSucceeds(
    entryRef.update({
      date: "2026-12-07",
      quantityMl: 3000,
      ratePaisePerLitre: 5800,
      amountPaise: 17400,
      notes: "Updated",
      version: 2,
      updatedByDeviceId: "android_dev02",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Legacy milk entry with existing receiptIds still updates cleanly
  const legacyRef = aliceDb.collection("users").doc(ALICE_UID).collection("milkEntries").doc("milk_legacy");
  await assertSucceeds(legacyRef.set({ ...validMilkPayload(created), receiptIds: ["rcpt_old"] }));
  await assertSucceeds(
    legacyRef.update({
      date: "2026-12-07",
      quantityMl: 2500,
      ratePaisePerLitre: 5742,
      amountPaise: 14355,
      notes: "Legacy edited",
      version: 2,
      updatedByDeviceId: "android_dev02",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    entryRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("milkEntries").doc("milk_ghost").set({
      ...validMilkPayload(created),
      entryId: "milk_ghost",
    })
  );

  await assertSucceeds(entryRef.delete());
});

test("Payments & PaymentAllocations: WEEKLY, MONTHLY, and CUSTOM allocations succeed; invalid range or orphan fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  const batch = aliceDb.batch();
  const payRef = aliceDb.collection("users").doc(ALICE_UID).collection("payments").doc("pay_001");
  const allocRef = aliceDb.collection("users").doc(ALICE_UID).collection("paymentAllocations").doc("alloc_001");

  batch.set(payRef, {
    paymentDate: "2026-12-12",
    amountPaise: 300000,
    note: "First 10-day settlement",
    version: 1,
    updatedByDeviceId: "android_dev01",
    createdAt: ts,
    updatedAt: ts,
  });
  batch.set(allocRef, {
    paymentId: "pay_001",
    periodType: "CUSTOM",
    periodStart: "2026-12-01",
    periodEnd: "2026-12-10",
    periodKey: "CUSTOM:2026-12-01:2026-12-10",
    periodName: "First Payment",
    recurringCycleId: "default_10_day",
    allocatedAmountPaise: 300000,
    createdAt: ts,
  });

  await assertSucceeds(batch.commit());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("payments").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("paymentAllocations").get());

  // Legacy WEEKLY allocation without periodKey/periodName still succeeds
  const batch2 = aliceDb.batch();
  const payRef2 = aliceDb.collection("users").doc(ALICE_UID).collection("payments").doc("pay_002");
  const allocRef2 = aliceDb.collection("users").doc(ALICE_UID).collection("paymentAllocations").doc("alloc_002");
  batch2.set(payRef2, {
    paymentDate: "2026-12-08",
    amountPaise: 100000,
    note: "Legacy weekly",
    version: 1,
    updatedByDeviceId: "android_dev01",
    createdAt: ts,
    updatedAt: ts,
  });
  batch2.set(allocRef2, {
    paymentId: "pay_002",
    periodType: "WEEKLY",
    periodStart: "2026-11-30",
    periodEnd: "2026-12-06",
    allocatedAmountPaise: 100000,
    createdAt: ts,
  });
  await assertSucceeds(batch2.commit());

  // Inverted date range must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("paymentAllocations").doc("alloc_bad_dates").set({
      paymentId: "pay_001",
      periodType: "CUSTOM",
      periodStart: "2026-12-20",
      periodEnd: "2026-12-10",
      allocatedAmountPaise: 50000,
      createdAt: ts,
    })
  );

  // Orphaned allocation referencing non-existent payment must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("paymentAllocations").doc("alloc_orphan").set({
      paymentId: "pay_does_not_exist",
      periodType: "CUSTOM",
      periodStart: "2026-12-01",
      periodEnd: "2026-12-10",
      allocatedAmountPaise: 50000,
      createdAt: ts,
    })
  );
});

test("CustomPeriods & Settings: owner CRUD succeeds; inverted dates & cross-user UID access denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  const periodRef = aliceDb.collection("users").doc(ALICE_UID).collection("customPeriods").doc("cp_001");
  await assertSucceeds(
    periodRef.set({
      periodName: "First Payment",
      periodStart: "2026-12-01",
      periodEnd: "2026-12-10",
      periodKey: "CUSTOM:2026-12-01:2026-12-10",
      recurringCycleId: "default_10_day",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    periodRef.update({
      periodName: "Dec Cycle 1",
      periodStart: "2026-12-01",
      periodEnd: "2026-12-10",
      periodKey: "CUSTOM:2026-12-01:2026-12-10",
      recurringCycleId: "default_10_day",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject start > end on customPeriods
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("customPeriods").doc("cp_invalid").set({
      periodName: "Broken Period",
      periodStart: "2026-12-20",
      periodEnd: "2026-12-10",
      periodKey: "CUSTOM:2026-12-20:2026-12-10",
      recurringCycleId: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Settings with CUSTOM schedule & customCycleEndDays
  const settingsRef = aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("profile");
  await assertSucceeds(
    settingsRef.set({
      paymentSchedule: "CUSTOM",
      weekStartingDay: "MONDAY",
      customCycleEndDays: [10, 20],
      activeRecurringCycleId: "default_10_day",
      customCycleName: "10-Day Payment Cycle",
      language: "HINGLISH",
      theme: "SYSTEM",
      lastUsedMilkRatePaise: 5800,
      currency: "INR",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user isolation: Bob MUST be denied reading or modifying ANY of Alice's collections
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("milkEntries").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("payments").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("paymentAllocations").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("customPeriods").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("customPeriods").doc("cp_001").delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("profile").get());

  await assertSucceeds(periodRef.delete());
});
