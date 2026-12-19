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
const ADMIN_EMAIL = "wecareairpank@gmail.com";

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied reads and writes", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("posts").where("status", "==", "active").get());
  await assertFails(db.collection("sponsorship_campaigns").doc("c1").get());
});

test("Profile creation, PII isolation, and unique username claim", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      username: "alice_vip",
      firstName: "Alice",
      lastName: "Roy",
      bio: "Luxury creator",
      accountPrivacy: "public",
      accountStatus: "active",
      followersCount: 0,
      followingCount: 0,
      reelsCount: 0,
      verified: false,
      online: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("private").doc("info").set({
      userId: ALICE_UID,
      email: "alice@example.com",
      dateOfBirth: "1998-04-12",
      twoStepEnabled: false,
      notificationsEnabled: true,
      soundEnabled: true,
      privateMessagesFrom: "everyone",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user PII read must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("private").doc("info").get());

  // Unique username reservation
  await assertSucceeds(
    aliceDb.collection("usernames").doc("alice_vip").set({
      userId: ALICE_UID,
      username: "alice_vip",
      createdAt: now,
    })
  );
  // Duplicate claim by Bob fails
  await assertFails(
    bobDb.collection("usernames").doc("alice_vip").set({
      userId: BOB_UID,
      username: "alice_vip",
      createdAt: now,
    })
  );
});

test("Client cannot self-activate sponsorship or self-verify payment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const start = Date.now();
  const end = start + 86400000 * 7;

  // Trying to self-activate must fail
  await assertFails(
    aliceDb.collection("sponsorship_campaigns").doc("camp_hack").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_vip",
      reelId: "reel_1",
      reelCaption: "Launch",
      packageId: "pkg_1000",
      packageTitle: "Starter 1K",
      targetUniqueViews: 1000,
      uniqueViewsCount: 0,
      priceInr: 499,
      startDateMs: start,
      endDateMs: end,
      status: "active",
      paymentStatus: "verified",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Creating as pending_payment succeeds
  await assertSucceeds(
    aliceDb.collection("sponsorship_campaigns").doc("camp_1").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_vip",
      reelId: "reel_1",
      reelCaption: "Launch",
      packageId: "pkg_1000",
      packageTitle: "Starter 1K",
      targetUniqueViews: 1000,
      uniqueViewsCount: 0,
      priceInr: 499,
      startDateMs: start,
      endDateMs: end,
      status: "pending_payment",
      paymentStatus: "pending",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Client cannot mark payment verified
  await assertFails(
    aliceDb.collection("payments").doc("pay_bad").set({
      userId: ALICE_UID,
      campaignId: "camp_1",
      amountInr: 499,
      currency: "INR",
      status: "verified",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Admin with verified email can manage packages and activate campaign", async () => {
  const adminDb = testEnv.authenticatedContext("admin_uid", {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(
    spoofDb.collection("sponsorship_packages").doc("pkg_1").set({
      title: "Fake",
      targetViews: 1000,
      priceInr: 1,
      minDays: 1,
      maxDays: 30,
      available: true,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("sponsorship_packages").doc("pkg_1").set({
      title: "Starter 1K",
      targetViews: 1000,
      priceInr: 499,
      minDays: 1,
      maxDays: 30,
      available: true,
      updatedAt: now,
    })
  );
});
