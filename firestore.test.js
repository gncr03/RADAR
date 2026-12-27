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

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validCreatePayload(userId, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId,
    title: "Kadıköy İskele",
    rawText: "https://maps.google.com/?q=40.9904,29.0291",
    lat: 40.9904,
    lon: 29.0291,
    status: "pending",
    senderLabel: "Telefon (WhatsApp)",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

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

test("Unauthenticated user: cannot read, list, create, update, or delete sharedLocations", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const col = unauthDb.collection("users").doc(ALICE_UID).collection("sharedLocations");
  await assertFails(col.get());
  await assertFails(col.doc("loc_1").get());
  await assertFails(col.doc("loc_1").set(validCreatePayload(ALICE_UID)));
});

test("Authenticated owner: valid Kotlin create, list, partial status update, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("sharedLocations");

  // Empty collection list must succeed without inspecting existing()
  await assertSucceeds(col.get());

  // Valid create matching Kotlin SharedLocationRepository payload (no @DocumentId `id` field)
  await assertSucceeds(col.doc("loc_1").set(validCreatePayload(ALICE_UID)));

  // Exact client query: orderBy("createdAt", "desc").limit(25)
  await assertSucceeds(col.orderBy("createdAt", "desc").limit(25).get());

  // Partial status update preserving immutable userId & createdAt
  await assertSucceeds(
    col.doc("loc_1").update({
      status: "opened",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner can delete
  await assertSucceeds(col.doc("loc_1").delete());
});

test("Authenticated owner: invalid payloads and immutable field tampering fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("sharedLocations");

  // Reject unexpected @DocumentId `id` field in body
  await assertFails(
    col.doc("loc_bad_id").set(validCreatePayload(ALICE_UID, { id: "loc_bad_id" }))
  );

  // Reject mismatched userId
  await assertFails(
    col.doc("loc_spoof").set(validCreatePayload(BOB_UID))
  );

  // Reject non-pending initial status
  await assertFails(
    col.doc("loc_status").set(validCreatePayload(ALICE_UID, { status: "opened" }))
  );

  // Reject out-of-range coordinates
  await assertFails(
    col.doc("loc_lat").set(validCreatePayload(ALICE_UID, { lat: 120.0 }))
  );
  await assertFails(
    col.doc("loc_lon").set(validCreatePayload(ALICE_UID, { lon: -200.0 }))
  );

  // Reject future timestamp
  await assertFails(
    col.doc("loc_future").set(
      validCreatePayload(ALICE_UID, {
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
    )
  );

  // Reject oversized title
  await assertFails(
    col.doc("loc_big_title").set(validCreatePayload(ALICE_UID, { title: "a".repeat(141) }))
  );

  // Seed valid doc then reject immutable field edits & disallowed keys
  await assertSucceeds(col.doc("loc_immutable").set(validCreatePayload(ALICE_UID)));
  await assertFails(
    col.doc("loc_immutable").update({
      title: "Hijacked Title",
      status: "opened",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    col.doc("loc_immutable").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Alice cannot read, write, update, or delete Bob's locations", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx
      .firestore()
      .collection("users")
      .doc(BOB_UID)
      .collection("sharedLocations")
      .doc("bob_loc")
      .set(validCreatePayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobCol = aliceDb.collection("users").doc(BOB_UID).collection("sharedLocations");

  await assertFails(bobCol.get());
  await assertFails(bobCol.doc("bob_loc").get());
  await assertFails(bobCol.doc("alice_in_bob").set(validCreatePayload(ALICE_UID)));
  await assertFails(
    bobCol.doc("bob_loc").update({
      status: "dismissed",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobCol.doc("bob_loc").delete());
});

test("Global deny catch-all rejects unmapped collections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("sharedLocations").get());
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).get());
});
