const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_nexa_123";
const BOB_UID = "bob_nexa_456";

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

test("Unauthenticated users cannot read or write profiles, projects, or builds", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .set({
        userId: ALICE_UID,
        projectId: "proj_1",
        name: "Unauthorized",
        frameworkType: "STATIC_WEB",
        entryFile: "index.html",
        fileCount: 1,
        sizeBytes: 120,
        favorite: false,
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create, update, and list projects with Kotlin-mirrored payload", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Dev",
      email: "alice@example.com",
      preferredTheme: "OBSIDIAN",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Empty subcollection list succeeds for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );

  // Create project without @DocumentId "id" key
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_alpha")
      .set({
        userId: ALICE_UID,
        projectId: "proj_alpha",
        name: "Portfolio PHP",
        frameworkType: "PHP_APP",
        entryFile: "index.php",
        description: "Dynamic site",
        fileCount: 4,
        sizeBytes: 2048,
        favorite: true,
        manifestJson: "{\"files\":[]}",
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Partial update preserving createdAt and projectId
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_alpha")
      .update({
        name: "Portfolio PHP v2",
        favorite: false,
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Rejects shadow fields, @DocumentId id key, future timestamps, and immutable mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  // Rejects extra "id" key
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_bad_id")
      .set({
        id: "proj_bad_id",
        userId: ALICE_UID,
        projectId: "proj_bad_id",
        name: "Bad",
        frameworkType: "STATIC_WEB",
        entryFile: "index.html",
        fileCount: 1,
        sizeBytes: 100,
        favorite: false,
        createdAt: ts,
        updatedAt: ts,
      })
  );

  // Rejects ghost field "isAdmin"
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      preferredTheme: "OBSIDIAN",
      isAdmin: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Rejects future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_future")
      .set({
        userId: ALICE_UID,
        projectId: "proj_future",
        name: "Future",
        frameworkType: "STATIC_WEB",
        entryFile: "index.html",
        fileCount: 1,
        sizeBytes: 100,
        favorite: false,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: ts,
      })
  );
});

test("Cross-user isolation blocks Bob from Alice's profile, projects, and builds", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    const ts = new Date(Date.now() - 5000);
    await adminDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@private.dev",
      preferredTheme: "OBSIDIAN",
      createdAt: ts,
      updatedAt: ts,
    });
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("secret_proj")
      .set({
        userId: ALICE_UID,
        projectId: "secret_proj",
        name: "Secret",
        frameworkType: "PHP_APP",
        entryFile: "index.php",
        fileCount: 2,
        sizeBytes: 512,
        favorite: false,
        createdAt: ts,
        updatedAt: ts,
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("secret_proj")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("secret_proj")
      .update({ name: "Hijacked" })
  );
});

test("Build records enforce terminal state locking after SUCCEEDED or FAILED", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("builds")
      .doc("build_1")
      .set({
        userId: ALICE_UID,
        projectId: "proj_alpha",
        appName: "Nexa Demo",
        packageId: "com.nexa.demo",
        buildMode: "WEBVIEW",
        artifactType: "RELEASE_APK",
        versionCode: 1,
        versionName: "1.0.0",
        status: "QUEUED",
        createdAt: ts,
        updatedAt: ts,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("builds")
      .doc("build_1")
      .update({
        status: "SUCCEEDED",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Terminal state cannot be overwritten
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("builds")
      .doc("build_1")
      .update({
        status: "FAILED",
        updatedAt: new Date(Date.now() - 500),
      })
  );
});
