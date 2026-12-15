const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_001";
const BOB_UID = "bob_user_002";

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

test("Unauthenticated users cannot read or write projects or preferences", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").set({
      userId: ALICE_UID,
      name: "Test",
      status: "CREATED",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create, update, and list projects with Kotlin-mirrored payloads", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const projectRef = alice.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1");

  await assertSucceeds(
    projectRef.set({
      userId: ALICE_UID,
      name: "Physics Lecture ZIP",
      status: "CREATED",
      stageMessage: "Ready",
      totalZips: 2,
      extractedZips: 0,
      totalFiles: 0,
      supportedFiles: 0,
      analyzedFiles: 0,
      failedFiles: 0,
      unsupportedFiles: 0,
      totalBytes: 102400,
      zipNames: ["part1.zip", "part2.zip"],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("projects").get());

  await assertSucceeds(
    projectRef.update({
      status: "EXTRACTING",
      extractedZips: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    projectRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow/unknown field
  await assertFails(
    projectRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice subcollections", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").set({
      userId: ALICE_UID,
      name: "Alice Private ZIP",
      status: "CREATED",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(bob.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1").update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Quizzes and Lessons validate schema bounds and allow owner progress updates", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const quizRef = alice
    .collection("users")
    .doc(ALICE_UID)
    .collection("projects")
    .doc("proj_1")
    .collection("quizzes")
    .doc("q_1");

  await assertSucceeds(
    quizRef.set({
      userId: ALICE_UID,
      topic: "Optics",
      questionType: "MCQ",
      question: "What is refraction?",
      options: ["Bending of light", "Reflection", "Absorption", "None"],
      correctAnswer: "Bending of light",
      explanationBn: "আলো এক মাধ্যম থেকে অন্য মাধ্যমে গেলে দিক পরিবর্তন করে।",
      attempted: false,
      answeredCorrectly: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    quizRef.update({
      userAnswer: "Bending of light",
      attempted: true,
      answeredCorrectly: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future timestamp
  await assertFails(
    quizRef.update({
      attempted: true,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
