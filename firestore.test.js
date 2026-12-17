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

test("Unauthenticated user cannot read or write any Anita user data", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("messages").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("mood_entries")
      .doc("mood_1")
      .set({
        userId: ALICE_UID,
        emotion: "HAPPY",
        intensity: 8,
        anitaFeeling: "CELEBRATING",
        note: "Great day",
        anitaResponse: "So happy for you!",
        source: "MANUAL",
        createdAt: past,
      })
  );
});

test("Owner can create and update UserProfile; shadow fields and cross-user writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Sandeep",
      preferredLanguage: "Hinglish",
      anitaPersonaTone: "Warm & Caring",
      currentMood: "CALM",
      anitaFeeling: "WARM",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Partial update allowed fields
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      currentMood: "HAPPY",
      anitaFeeling: "CELEBRATING",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject cross-user read or write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create, list, and delete ChatMessages; invalid payloads and cross-user access fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        sender: "ANITA",
        text: "Main hoon na, sab theek ho jayega!",
        detectedEmotion: "STRESSED",
        anitaFeeling: "COMFORTING",
        supportType: "SUPPORTIVE",
        source: "CHAT",
        createdAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .orderBy("createdAt")
      .get()
  );

  // Reject @DocumentId "id" key in payload
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_2")
      .set({
        id: "msg_2",
        userId: ALICE_UID,
        sender: "USER",
        text: "Test",
        detectedEmotion: "NEUTRAL",
        anitaFeeling: "WARM",
        supportType: "CHECK_IN",
        source: "CHAT",
        createdAt: past,
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_future")
      .set({
        userId: ALICE_UID,
        sender: "USER",
        text: "Future",
        detectedEmotion: "NEUTRAL",
        anitaFeeling: "WARM",
        supportType: "CHECK_IN",
        source: "CHAT",
        createdAt: new Date(Date.now() + 60000),
      })
  );

  // Reject cross-user list
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("messages").get()
  );

  // Owner can delete
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("messages")
      .doc("msg_1")
      .delete()
  );
});

test("Owner can create, update, list, and delete MoodEntries and SharedMemories; bounds enforced", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 4000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("mood_entries")
      .doc("entry_1")
      .set({
        userId: ALICE_UID,
        emotion: "TIRED",
        intensity: 7,
        anitaFeeling: "GENTLE",
        note: "Long day at work",
        anitaResponse: "Thoda rest karo yaar, main yahin hoon.",
        source: "CAMERA_CHECK",
        createdAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("mood_entries")
      .doc("entry_1")
      .update({
        emotion: "CALM",
        intensity: 5,
        note: "Feeling much better after talking",
      })
  );

  // Intensity out of 1..10 range fails
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("mood_entries")
      .doc("entry_bad")
      .set({
        userId: ALICE_UID,
        emotion: "HAPPY",
        intensity: 99,
        anitaFeeling: "CELEBRATING",
        note: "Invalid intensity",
        anitaResponse: "Yay",
        source: "MANUAL",
        createdAt: past,
      })
  );

  // Memory create & list
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_1")
      .set({
        userId: ALICE_UID,
        title: "Loves evening ginger chai when stressed",
        category: "FAVORITE",
        createdAt: past,
      })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("mood_entries").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
});
