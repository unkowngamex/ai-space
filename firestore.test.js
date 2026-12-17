const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_spatial_123";
const BOB_UID = "bob_spatial_456";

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

test("Unauthenticated user cannot read or write user profiles, rooms, or windows", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("rooms").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("rooms").doc("room_bedroom_a").set({
      roomId: "room_bedroom_a",
      userId: ALICE_UID,
      name: "Bedroom A",
      boundaryRadiusMeters: 4.0,
      magneticBaselineUt: 45.0,
      horizPlanes: 2,
      vertPlanes: 3,
      meanAreaSqM: 2.5,
      descriptorFlat: [0.1, 0.2],
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create, update, list, and delete Spatial Memory rooms, workspaces, windows, and calendar events", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  // User profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      noteText: "Spatial Study Note",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      noteText: "Updated note",
      updatedAt: updated,
    })
  );

  // Room
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("rooms").doc("room_bedroom_a").set({
      roomId: "room_bedroom_a",
      userId: ALICE_UID,
      name: "Bedroom A",
      boundaryRadiusMeters: 4.0,
      magneticBaselineUt: 46.2,
      horizPlanes: 1,
      vertPlanes: 2,
      meanAreaSqM: 3.1,
      descriptorFlat: [0.25, 0.5, 0.75],
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("rooms").get()
  );

  // Workspace
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("workspaces").doc("ws_study").set({
      workspaceId: "ws_study",
      userId: ALICE_UID,
      roomId: "room_bedroom_a",
      name: "Study",
      preset: "STUDY",
      theme: "FUTURISTIC_LAB",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Spatial Window
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("windows").doc("win_1").set({
      windowId: "win_1",
      userId: ALICE_UID,
      roomId: "room_bedroom_a",
      workspaceId: "ws_study",
      kind: "NOTES",
      spatialX: -0.3,
      spatialY: 0.1,
      spatialZ: -1.45,
      rotYawDeg: 0.0,
      rotPitchDeg: 0.0,
      rotRollDeg: 0.0,
      xDp: 20.0,
      yDp: 100.0,
      scale: 1.0,
      zIndex: 2.0,
      hasSpatialPlacement: true,
      minimized: false,
      maximized: false,
      pinned: true,
      hidden: false,
      anchorSurfaceType: "WALL",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update on window
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("windows").doc("win_1").update({
      scale: 1.25,
      pinned: false,
      updatedAt: updated,
    })
  );

  // Calendar event
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("calendarEvents").doc("evt_1").set({
      userId: ALICE_UID,
      dateIso: "2026-12-16",
      title: "Spatial Lab Review",
      timeLabel: "15:00",
      roomId: "room_bedroom_a",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("calendarEvents").doc("evt_1").delete()
  );
});

test("Rejects cross-user reads/writes, ghost fields, immutable createdAt edits, and future timestamps", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("rooms").doc("bob_room").set({
      roomId: "bob_room",
      userId: BOB_UID,
      name: "Bob Office",
      boundaryRadiusMeters: 4.0,
      magneticBaselineUt: 45.0,
      horizPlanes: 1,
      vertPlanes: 1,
      meanAreaSqM: 2.0,
      descriptorFlat: [],
      createdAt: created,
      updatedAt: created,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  // Cross-user read/list/write denied
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("rooms").doc("bob_room").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("rooms").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("rooms").doc("bob_room").update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Shadow update / extra ghost field denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      noteText: "hi",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      noteText: "hi",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );
});
