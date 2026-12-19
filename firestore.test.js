const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_student_1";
const BOB_UID = "bob_student_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function sampleExamPayload(userId, createdDate, updatedDate) {
  return {
    userId,
    formattedDate: "19 Dec 2026",
    subject: "Physics",
    scoredMarks: 82.5,
    totalMarks: 100,
    timestampMillis: Date.now() - 5000,
    student: {
      fullName: "Aarav Sharma",
      studentClass: "12",
      rollNumber: "24015",
      schoolName: "Future Drop Academy",
      boardOrMedium: "CBSE / English",
    },
    paper: {
      subject: "Physics",
      studentClass: "12",
      boardOrExam: "CBSE",
      language: "English",
      totalMarks: 100,
      totalQuestions: 20,
      questionTypes: "Both",
      answerKeySummary: "Q1:B, Q2:C",
      questions: [
        {
          number: 1,
          text: "Unit of force?",
          type: "MCQ",
          marks: 2,
          correctAnswer: "B",
          options: ["Joule", "Newton", "Watt", "Pascal"],
        },
      ],
    },
    omrAnswers: {
      "1": "B",
      "2": "A",
    },
    evaluation: {
      totalMarks: 100,
      scoredMarks: 82.5,
      marksLost: 17.5,
      summary: "Strong conceptual clarity overall.",
      mistakes: [
        {
          questionNumber: "2",
          studentAnswer: "A",
          correctAnswer: "C",
          explanation: "Review Newton's second law formula.",
          marksLost: 2,
        },
      ],
      goodAnswers: ["Clear derivation on Q1."],
      topicPerformance: [
        {
          topic: "Mechanics",
          status: "Strong",
          scorePercent: 88,
          note: "Solid accuracy.",
        },
      ],
    },
    createdAt: createdDate,
    updatedAt: updatedDate,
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write profiles or exams", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("exams").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exams")
      .doc("exam_1")
      .set(sampleExamPayload(ALICE_UID, now, now))
  );
});

test("Owner can create, update, list, and delete own exam record", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Aarav Sharma",
      email: "aarav@example.com",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid create (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exams")
      .doc("exam_001")
      .set(sampleExamPayload(ALICE_UID, created, created))
  );

  // Valid subcollection list matching Kotlin repository query
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exams")
      .orderBy("timestampMillis", "desc")
      .get()
  );

  // Valid partial update keeping createdAt & userId unchanged
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exams")
      .doc("exam_001")
      .update({
        subject: "Physics Honors",
        updatedAt: updated,
      })
  );

  // Reject ghost field shadow update
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exams")
      .doc("exam_001")
      .update({
        isAdmin: true,
        updatedAt: updated,
      })
  );

  // Reject future timestamp tampering
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exams")
      .doc("exam_002")
      .set(sampleExamPayload(ALICE_UID, new Date(Date.now() + 60000), created))
  );

  // Reject extra `id` field
  const badWithId = {
    ...sampleExamPayload(ALICE_UID, created, created),
    id: "exam_003",
  };
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exams")
      .doc("exam_003")
      .set(badWithId)
  );

  // Owner can delete own exam
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("exams")
      .doc("exam_001")
      .delete()
  );
});

test("Cross-user access to profile and exams is denied", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "bob@example.com",
      createdAt: created,
      updatedAt: created,
    });
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("exams")
      .doc("bob_exam_1")
      .set(sampleExamPayload(BOB_UID, created, created));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("exams").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("exams")
      .doc("bob_exam_1")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("exams")
      .doc("bob_exam_1")
      .delete()
  );
});

test("Users cannot list /users root collection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").get());
});
