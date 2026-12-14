const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const CHARLIE_UID = "charlie_uid_3";
const CHAT_ID = "alice_uid_1_bob_uid_2";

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

test("Unauthenticated user: denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("public_profiles").where("discoverable", "==", true).get());
  await assertFails(unauthDb.collection("channels").where("visibility", "==", "public").get());
  await assertFails(unauthDb.collection("chats").where("memberUids", "array-contains", ALICE_UID).get());
});

test("Private PII users/{uid}: owner CRUD succeeds; cross-user read/write & ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Valid create (no @DocumentId id field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@gmail.com",
      countryCode: "+92",
      phoneNumber: "3001234567",
      displayName: "Alice Khan",
      username: "alice_k",
      bio: "Hello on Meta!",
      statusLabel: "Available",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      phoneNumber: "3007654321",
      bio: "Updated bio",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user PII read/write must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      phoneNumber: "9999999999",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field / @DocumentId id field / immutable email mutation must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      email: "spoofed@gmail.com",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      id: BOB_UID,
      userId: BOB_UID,
      email: "bob@gmail.com",
      countryCode: "+92",
      phoneNumber: "3011234567",
      displayName: "Bob",
      username: "bob_dev",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      email: "bob@gmail.com",
      countryCode: "+92",
      phoneNumber: "3011234567",
      displayName: "Bob",
      username: "bob_dev",
      isAdmin: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Public profiles: filtered list succeeds, unfiltered list fails, cross-user write fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Khan",
      username: "alice_k",
      bio: "Available",
      statusLabel: "Online",
      discoverable: true,
      online: true,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered query succeeds for Bob
  await assertSucceeds(
    bobDb.collection("public_profiles").where("discoverable", "==", true).get()
  );

  // Unfiltered query must fail
  await assertFails(bobDb.collection("public_profiles").get());

  // Cross-user update must fail
  await assertFails(
    bobDb.collection("public_profiles").doc(ALICE_UID).update({
      displayName: "Hacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Public channels & messages: anyone signed in can chat, react, vote on polls, edit own messages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("channels").doc("general_lounge").set({
      name: "General Lounge",
      description: "Open chat for everyone on Meta",
      topic: "General",
      iconEmoji: "💬",
      visibility: "public",
      creatorId: ALICE_UID,
      creatorName: "Alice Khan",
      lastMessageText: "",
      lastSenderName: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered channel query succeeds; unfiltered fails
  await assertSucceeds(bobDb.collection("channels").where("visibility", "==", "public").get());
  await assertFails(bobDb.collection("channels").get());

  // Bob posts a poll message
  await assertSucceeds(
    bobDb.collection("channels").doc("general_lounge").collection("messages").doc("msg_1").set({
      channelId: "general_lounge",
      channelVisibility: "public",
      senderId: BOB_UID,
      senderName: "Bob",
      senderUsername: "bob_dev",
      messageType: "poll",
      text: "Best feature in Meta?",
      pollQuestion: "Best feature in Meta?",
      pollOptions: ["Reactions", "Polls", "Photo Share"],
      pollVotes: {},
      reactions: {},
      edited: false,
      deleted: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice queries messages with channelVisibility == public
  await assertSucceeds(
    aliceDb.collection("channels").doc("general_lounge").collection("messages")
      .where("channelVisibility", "==", "public").get()
  );

  // Alice reacts & votes on Bob's poll
  await assertSucceeds(
    aliceDb.collection("channels").doc("general_lounge").collection("messages").doc("msg_1").update({
      reactions: { [ALICE_UID]: "🔥" },
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("channels").doc("general_lounge").collection("messages").doc("msg_1").update({
      pollVotes: { [ALICE_UID]: "1" },
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Alice CANNOT edit Bob's message text
  await assertFails(
    aliceDb.collection("channels").doc("general_lounge").collection("messages").doc("msg_1").update({
      text: "Tampered text",
      edited: true,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Bob CAN edit his own message text
  await assertSucceeds(
    bobDb.collection("channels").doc("general_lounge").collection("messages").doc("msg_1").update({
      text: "Best feature in Meta? (Updated)",
      edited: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Typing indicator in channel
  await assertSucceeds(
    aliceDb.collection("channels").doc("general_lounge").collection("typing").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Khan",
      channelVisibility: "public",
      typing: true,
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    bobDb.collection("channels").doc("general_lounge").collection("typing").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Spoof",
      channelVisibility: "public",
      typing: true,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Direct chats & messages: restricted strictly to memberUids", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).set({
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice Khan", [BOB_UID]: "Bob" },
      memberUsernames: { [ALICE_UID]: "alice_k", [BOB_UID]: "bob_dev" },
      lastMessageText: "",
      lastSenderId: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice sends DM
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("dm_1").set({
      chatId: CHAT_ID,
      memberUids: [ALICE_UID, BOB_UID],
      senderId: ALICE_UID,
      senderName: "Alice Khan",
      senderUsername: "alice_k",
      messageType: "text",
      text: "Hey Bob!",
      reactions: {},
      edited: false,
      deleted: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can list & read DM messages
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages")
      .where("memberUids", "array-contains", BOB_UID).get()
  );

  // Charlie (non-member) CANNOT read DM chat, individual DM messages, or query Alice's messages
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).get());
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).collection("messages").doc("dm_1").get());
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).collection("messages").get());
  await assertFails(
    charlieDb.collection("chats").doc(CHAT_ID).collection("messages")
      .where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(
    charlieDb.collection("chats").doc(CHAT_ID).collection("messages").doc("dm_2").set({
      chatId: CHAT_ID,
      memberUids: [ALICE_UID, BOB_UID],
      senderId: CHARLIE_UID,
      senderName: "Charlie",
      messageType: "text",
      text: "Intruder!",
      edited: false,
      deleted: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Future timestamp tampered write must fail
  await assertFails(
    bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc("dm_future").set({
      chatId: CHAT_ID,
      memberUids: [ALICE_UID, BOB_UID],
      senderId: BOB_UID,
      senderName: "Bob",
      messageType: "text",
      text: "Future message",
      edited: false,
      deleted: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
