const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_museforge_123";
const BOB_UID = "bob_museforge_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validUserPayload(uid, ts) {
  return {
    userId: uid,
    displayName: "Alex Rivera",
    credits: 240,
    totalTracksCreated: 4,
    preferredQuality: "320kbps",
    defaultBpm: 110,
    createdAt: ts,
    updatedAt: ts,
  };
}

function validTrackPayload(uid, ts) {
  return {
    userId: uid,
    title: "Neon Rain",
    artistName: "MuseForge AI",
    prompt: "Late night lo-fi synthwave drive, 95 BPM, Female vocals",
    genre: "Lo-Fi",
    mood: "Synthwave",
    vocalStyle: "Female",
    instrumentalOnly: false,
    bpm: 95,
    durationSeconds: 165,
    takeLabel: "Take 1",
    coverKey: "neon_rain",
    favorite: true,
    exported: false,
    exportedFormat: "MP3 • 320kbps",
    synthSeed: 48291,
    chordProgression: "Am - F - C - G",
    lyricsLines: [
      "Streetlights flicker through the midnight haze",
      "Analog dreams in a digital maze",
      "Dancing in the neon rain, washing all the static away",
    ],
    createdAt: ts,
    updatedAt: ts,
  };
}

function validLyricPayload(uid, ts) {
  return {
    userId: uid,
    topic: "Late night drive in the rain",
    tone: "Melancholic",
    language: "English",
    bpm: 124,
    verse1: "Streetlights blur across the windshield glass.",
    chorus: "Oh, we're drifting through the midnight rain.",
    verse2: "Radio is humming low and sweet.",
    bridge: "No destination on the map tonight.",
    outro: "Fading tail-lights in the pouring rain...",
    createdAt: ts,
    updatedAt: ts,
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

test("Unauthenticated user cannot read or write users, tracks, or lyricProjects", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tracks").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("tracks").doc("track_1").set(validTrackPayload(ALICE_UID, ts))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("lyricProjects").get());
});

test("Authenticated owner can create and update StudioUser profile; invalid mutations fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const userRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(userRef.set(validUserPayload(ALICE_UID, created)));
  await assertSucceeds(userRef.get());

  // Valid credits + track count update
  await assertSucceeds(
    userRef.update({
      credits: 230,
      totalTracksCreated: 5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Valid preferences update
  await assertSucceeds(
    userRef.update({
      displayName: "Alex Studio",
      preferredQuality: "192kbps",
      defaultBpm: 124,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field
  await assertFails(
    userRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    userRef.update({
      createdAt: new Date(Date.now() - 300),
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Reject future timestamp
  await assertFails(
    userRef.update({
      credits: 220,
      totalTracksCreated: 6,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Authenticated owner can create, list, update, and delete MusicTracks matching Kotlin models", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const tracksCol = aliceDb.collection("users").doc(ALICE_UID).collection("tracks");

  // List empty subcollection succeeds
  await assertSucceeds(tracksCol.get());

  // Create track without @DocumentId `id` field
  await assertSucceeds(tracksCol.doc("track_1").set(validTrackPayload(ALICE_UID, created)));

  // Reject create containing `@DocumentId` `id` field
  const withId = validTrackPayload(ALICE_UID, created);
  withId.id = "track_2";
  await assertFails(tracksCol.doc("track_2").set(withId));

  // Partial update: favorite toggle
  await assertSucceeds(
    tracksCol.doc("track_1").update({
      favorite: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Partial update: MP3 export metadata
  await assertSucceeds(
    tracksCol.doc("track_1").update({
      title: "Neon Rain (Master)",
      artistName: "Alex Rivera",
      exported: true,
      exportedFormat: "MP3 • 320kbps",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid coverKey
  await assertFails(
    tracksCol.doc("track_3").set({
      ...validTrackPayload(ALICE_UID, created),
      coverKey: "invalid_cover",
    })
  );

  // Delete track
  await assertSucceeds(tracksCol.doc("track_1").delete());
});

test("Authenticated owner can create, list, update, and delete LyricProjects", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const lyricsCol = aliceDb.collection("users").doc(ALICE_UID).collection("lyricProjects");

  await assertSucceeds(lyricsCol.get());
  await assertSucceeds(lyricsCol.doc("lyric_1").set(validLyricPayload(ALICE_UID, created)));

  await assertSucceeds(
    lyricsCol.doc("lyric_1").update({
      topic: "Midnight synthwave highway",
      tone: "Dreamy",
      language: "English",
      bpm: 95,
      verse1: "Updated verse 1.",
      chorus: "Updated chorus.",
      verse2: "Updated verse 2.",
      bridge: "Updated bridge.",
      outro: "Updated outro.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid tone
  await assertFails(
    lyricsCol.doc("lyric_1").update({
      tone: "InvalidTone",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation: Bob cannot read or mutate Alice's profile, tracks, or lyrics", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(validUserPayload(ALICE_UID, created));
    await db.collection("users").doc(ALICE_UID).collection("tracks").doc("track_1").set(validTrackPayload(ALICE_UID, created));
    await db.collection("users").doc(ALICE_UID).collection("lyricProjects").doc("lyric_1").set(validLyricPayload(ALICE_UID, created));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ credits: 999, totalTracksCreated: 0, updatedAt: new Date() }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tracks").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tracks").doc("track_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tracks").doc("track_1").update({ favorite: false, updatedAt: new Date() }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tracks").doc("track_1").delete());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("lyricProjects").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("lyricProjects").doc("bob_inject").set(validLyricPayload(BOB_UID, created)));
});
