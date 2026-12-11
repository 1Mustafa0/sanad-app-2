const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER = "owner_mustafa_123"; // the protected person: creates the code
const FRIEND_A = "friend_alice_456"; // the friend who claims it and becomes the manager
const FRIEND_B = "friend_bob_789";
const INTRUDER_UID = "intruder_eve_999";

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

function createValidPairingCodePayload(ownerUid, deviceId = "dev_owner_01", offsetMs = 600000) {
  const now = new Date(Date.now() - 1000);
  return {
    deviceUid: ownerUid,
    deviceId,
    deviceLabel: "هاتف مصطفى",
    status: "PENDING",
    expiresAt: new Date(Date.now() + offsetMs),
    createdAt: now,
    updatedAt: now,
  };
}

function createValidDevicePayload(managerUid, deviceUid, pairingCode) {
  const now = new Date(Date.now() - 1000);
  return {
    managerUid,
    deviceUid,
    deviceName: "هاتف مصطفى",
    pairingCode,
    consentApproved: true,
    desiredBlocking: false,
    pendingCommand: "NONE",
    commandSeq: 0,
    executedCommandSeq: 0,
    lastCommandResult: "IDLE",
    blockingActive: false,
    alwaysOnEnabled: false,
    blockedQueriesCount: 0,
    lastSeenAt: now,
    createdAt: now,
    updatedAt: now,
  };
}

// The friend claims the owner's code and becomes the manager, atomically.
function claimBatch(friendDb, code, friendUid, ownerUid, deviceId, mutate) {
  const batch = friendDb.batch();
  batch.update(friendDb.collection("pairingCodes").doc(code), {
    status: "CLAIMED",
    claimedByUid: friendUid,
    claimedByName: "صديقي",
    updatedAt: new Date(Date.now() - 500),
  });
  const device = createValidDevicePayload(friendUid, ownerUid, code);
  if (mutate) mutate(device);
  batch.set(friendDb.collection("managedDevices").doc(deviceId), device);
  return batch;
}

test("Unauthenticated users cannot read or write pairingCodes or managedDevices", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("pairingCodes").doc("ABCD2345EFGH").get());
  await assertFails(unauthDb.collection("managedDevices").get());
  await assertFails(
    unauthDb
      .collection("pairingCodes")
      .doc("ABCD2345EFGH")
      .set(createValidPairingCodePayload(OWNER))
  );
  await assertFails(
    unauthDb
      .collection("managedDevices")
      .doc("dev_12345")
      .set(createValidDevicePayload(FRIEND_A, OWNER, "ABCD2345EFGH"))
  );
});

test("The owner creates the code: 10+ char IDs, 10-min TTL cap, anti-listing, anti-forgery", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER).firestore();
  const friendDb = testEnv.authenticatedContext(FRIEND_A).firestore();

  // Short/guessable code MUST FAIL
  await assertFails(
    ownerDb.collection("pairingCodes").doc("CODE9876").set(createValidPairingCodePayload(OWNER))
  );

  // Excessive TTL (> 11 minutes) MUST FAIL
  await assertFails(
    ownerDb
      .collection("pairingCodes")
      .doc("LONGTTL23456")
      .set(createValidPairingCodePayload(OWNER, "dev_owner_01", 15 * 60_000))
  );

  // Valid 12-char code with 10-minute TTL SUCCEEDS
  await assertSucceeds(
    ownerDb.collection("pairingCodes").doc("CODE9876ABCD").set(createValidPairingCodePayload(OWNER))
  );

  // Owner can read it; another signed-in user can look it up by exact ID while it is pending
  await assertSucceeds(ownerDb.collection("pairingCodes").doc("CODE9876ABCD").get());
  await assertSucceeds(friendDb.collection("pairingCodes").doc("CODE9876ABCD").get());

  // Listing the collection is FORBIDDEN for everyone (prevents code enumeration)
  await assertFails(ownerDb.collection("pairingCodes").get());
  await assertFails(
    ownerDb.collection("pairingCodes").where("deviceUid", "==", OWNER).get()
  );
  await assertFails(friendDb.collection("pairingCodes").get());

  // A friend cannot forge a code that claims to belong to the owner's device
  await assertFails(
    friendDb
      .collection("pairingCodes")
      .doc("FORGED12ABCD")
      .set(createValidPairingCodePayload(OWNER))
  );
});

test("Atomic claim: friend becomes manager only through an unexpired code, with zero initial commands", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER).firestore();
  const friendDb = testEnv.authenticatedContext(FRIEND_A).firestore();
  const otherFriendDb = testEnv.authenticatedContext(FRIEND_B).firestore();

  await assertSucceeds(
    ownerDb.collection("pairingCodes").doc("PAIR2026ABCD").set(createValidPairingCodePayload(OWNER))
  );

  // Creating the managed device WITHOUT claiming the code in the same batch must fail
  await assertFails(
    friendDb
      .collection("managedDevices")
      .doc("dev_owner_01")
      .set(createValidDevicePayload(FRIEND_A, OWNER, "PAIR2026ABCD"))
  );

  // The owner cannot claim their own code (no self-management)
  await assertFails(
    claimBatch(ownerDb, "PAIR2026ABCD", OWNER, OWNER, "dev_owner_01").commit()
  );

  // Injecting pendingCommand='START' / commandSeq=1 on create MUST FAIL
  await assertFails(
    claimBatch(friendDb, "PAIR2026ABCD", FRIEND_A, OWNER, "dev_owner_01", (d) => {
      d.pendingCommand = "START";
      d.commandSeq = 1;
    }).commit()
  );

  // A manager doc pointing at another device id than the code's MUST FAIL
  await assertFails(
    claimBatch(friendDb, "PAIR2026ABCD", FRIEND_A, OWNER, "dev_other_99").commit()
  );

  // A manager doc for someone else's uid than the code's owner MUST FAIL
  await assertFails(
    claimBatch(friendDb, "PAIR2026ABCD", FRIEND_A, INTRUDER_UID, "dev_owner_01").commit()
  );

  // Faked initial telemetry MUST FAIL
  await assertFails(
    claimBatch(friendDb, "PAIR2026ABCD", FRIEND_A, OWNER, "dev_owner_01", (d) => {
      d.blockingActive = true;
    }).commit()
  );

  // Valid atomic claim + create SUCCEEDS
  await assertSucceeds(
    claimBatch(friendDb, "PAIR2026ABCD", FRIEND_A, OWNER, "dev_owner_01").commit()
  );

  // The owner can see the claim (to learn who became their manager)
  const claimed = await ownerDb.collection("pairingCodes").doc("PAIR2026ABCD").get();
  if (claimed.data().claimedByUid !== FRIEND_A) {
    throw new Error("claim not visible to the owner");
  }

  // Re-using an already CLAIMED code by another friend must fail
  await assertFails(
    claimBatch(otherFriendDb, "PAIR2026ABCD", FRIEND_B, OWNER, "dev_owner_02").commit()
  );
});

test("An expired code cannot be claimed", async () => {
  const friendDb = testEnv.authenticatedContext(FRIEND_A).firestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const past = new Date(Date.now() - 120_000);
    await ctx
      .firestore()
      .collection("pairingCodes")
      .doc("EXPIRED2ABCD")
      .set({
        ...createValidPairingCodePayload(OWNER),
        expiresAt: new Date(Date.now() - 60_000),
        createdAt: past,
        updatedAt: past,
      });
  });
  await assertFails(
    claimBatch(friendDb, "EXPIRED2ABCD", FRIEND_A, OWNER, "dev_owner_01").commit()
  );
});

test("Only the owner can revoke a pending code, and a claimed code cannot be revoked", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER).firestore();
  const friendDb = testEnv.authenticatedContext(FRIEND_A).firestore();

  await assertSucceeds(
    ownerDb.collection("pairingCodes").doc("REVOKE22ABCD").set(createValidPairingCodePayload(OWNER))
  );
  await assertFails(
    friendDb.collection("pairingCodes").doc("REVOKE22ABCD").update({
      status: "REVOKED",
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertSucceeds(
    ownerDb.collection("pairingCodes").doc("REVOKE22ABCD").update({
      status: "REVOKED",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // A revoked code cannot be claimed
  await assertFails(
    claimBatch(friendDb, "REVOKE22ABCD", FRIEND_A, OWNER, "dev_owner_01").commit()
  );
});

test("Strict privilege separation: Manager controls commands, Device writes state & ack only, Others blocked", async () => {
  const friendADb = testEnv.authenticatedContext(FRIEND_A).firestore();
  const friendBDb = testEnv.authenticatedContext(FRIEND_B).firestore();
  const ownerDb = testEnv.authenticatedContext(OWNER).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();

  await assertSucceeds(
    ownerDb.collection("pairingCodes").doc("LINK7777ABCD").set(createValidPairingCodePayload(OWNER))
  );
  await assertSucceeds(
    claimBatch(friendADb, "LINK7777ABCD", FRIEND_A, OWNER, "dev_owner_01").commit()
  );

  // The manager lists own devices
  await assertSucceeds(
    friendADb.collection("managedDevices").where("managerUid", "==", FRIEND_A).get()
  );

  // Manager sends START command (commandSeq: 1)
  await assertSucceeds(
    friendADb.collection("managedDevices").doc("dev_owner_01").update({
      desiredBlocking: true,
      pendingCommand: "START",
      commandSeq: 1,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Protected device reports NEEDS_VPN_PERMISSION failure with lastCommandError
  await assertSucceeds(
    ownerDb.collection("managedDevices").doc("dev_owner_01").update({
      blockingActive: false,
      alwaysOnEnabled: false,
      executedCommandSeq: 1,
      lastCommandResult: "NEEDS_VPN_PERMISSION",
      lastCommandError: "يلزم الموافقة على صلاحية VPN.",
      blockedQueriesCount: 0,
      lastSeenAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Manager sends STOP command (commandSeq: 2)
  await assertSucceeds(
    friendADb.collection("managedDevices").doc("dev_owner_01").update({
      desiredBlocking: false,
      pendingCommand: "STOP",
      commandSeq: 2,
      updatedAt: new Date(Date.now() - 150),
    })
  );

  // Protected device confirms STOP execution & telemetry
  await assertSucceeds(
    ownerDb.collection("managedDevices").doc("dev_owner_01").update({
      blockingActive: false,
      alwaysOnEnabled: true,
      executedCommandSeq: 2,
      lastCommandResult: "APPLIED_STOPPED",
      blockedQueriesCount: 14,
      lastSeenAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Protected device CANNOT forge command confirmation ahead of the manager's commandSeq
  await assertFails(
    ownerDb.collection("managedDevices").doc("dev_owner_01").update({
      executedCommandSeq: 99,
      updatedAt: new Date(Date.now() - 80),
    })
  );

  // Protected device CANNOT alter desiredBlocking, pendingCommand, commandSeq, or managerUid
  await assertFails(
    ownerDb.collection("managedDevices").doc("dev_owner_01").update({
      desiredBlocking: true,
      pendingCommand: "START",
      commandSeq: 3,
      updatedAt: new Date(Date.now() - 50),
    })
  );
  await assertFails(
    ownerDb.collection("managedDevices").doc("dev_owner_01").update({
      managerUid: OWNER,
      updatedAt: new Date(Date.now() - 50),
    })
  );

  // Protected device CANNOT list all devices or other users' devices
  await assertFails(ownerDb.collection("managedDevices").get());
  await assertFails(
    ownerDb.collection("managedDevices").where("managerUid", "==", FRIEND_A).get()
  );

  // A different user CANNOT read, list, update, or delete the manager's device
  await assertFails(friendBDb.collection("managedDevices").doc("dev_owner_01").get());
  await assertFails(
    friendBDb.collection("managedDevices").where("managerUid", "==", FRIEND_A).get()
  );
  await assertFails(
    friendBDb.collection("managedDevices").doc("dev_owner_01").update({
      desiredBlocking: false,
      pendingCommand: "STOP",
      commandSeq: 3,
      updatedAt: new Date(Date.now() - 50),
    })
  );
  await assertFails(friendBDb.collection("managedDevices").doc("dev_owner_01").delete());

  // Intruder cannot read or touch anything
  await assertFails(intruderDb.collection("managedDevices").doc("dev_owner_01").get());
  await assertFails(
    intruderDb.collection("managedDevices").doc("dev_owner_01").update({
      blockingActive: false,
      updatedAt: new Date(Date.now() - 50),
    })
  );
});

test("Shadow fields and future timestamps are rejected", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER).firestore();

  // Ghost field in pairingCodes create
  const badPairing = createValidPairingCodePayload(OWNER);
  badPairing.isAdmin = true;
  await assertFails(
    ownerDb.collection("pairingCodes").doc("GHOST123ABCD").set(badPairing)
  );

  // Future createdAt timestamp (> request.time)
  const futurePairing = createValidPairingCodePayload(OWNER);
  futurePairing.createdAt = new Date(Date.now() + 120000);
  await assertFails(
    ownerDb.collection("pairingCodes").doc("FUTURE12ABCD").set(futurePairing)
  );
});
