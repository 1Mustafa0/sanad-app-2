const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const MANAGER_A = "manager_alice_123";
const MANAGER_B = "manager_bob_456";
const CHILD_DEVICE_UID = "child_device_789";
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

function createValidPairingCodePayload(managerUid, offsetMs = 600000) {
  const now = new Date(Date.now() - 1000);
  return {
    managerUid,
    managerDisplayName: "ولي الأمر",
    deviceLabel: "هاتف الابن",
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
    deviceName: "Samsung A54",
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

test("Unauthenticated users cannot read or write pairingCodes or managedDevices", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("pairingCodes").doc("ABCD2345EFGH").get());
  await assertFails(unauthDb.collection("managedDevices").get());
  await assertFails(
    unauthDb
      .collection("pairingCodes")
      .doc("ABCD2345EFGH")
      .set(createValidPairingCodePayload(MANAGER_A))
  );
  await assertFails(
    unauthDb
      .collection("managedDevices")
      .doc("dev_12345")
      .set(createValidDevicePayload(MANAGER_A, CHILD_DEVICE_UID, "ABCD2345EFGH"))
  );
});

test("Pairing codes enforce 10+ char IDs, 10-min TTL cap, anti-listing, and anti-forgery", async () => {
  const managerADb = testEnv.authenticatedContext(MANAGER_A).firestore();
  const managerBDb = testEnv.authenticatedContext(MANAGER_B).firestore();

  // Short/guessable code (< 10 chars) MUST FAIL
  await assertFails(
    managerADb
      .collection("pairingCodes")
      .doc("CODE9876")
      .set(createValidPairingCodePayload(MANAGER_A))
  );

  // Excessive TTL (> 11 minutes) MUST FAIL
  await assertFails(
    managerADb
      .collection("pairingCodes")
      .doc("LONGTTL23456")
      .set(createValidPairingCodePayload(MANAGER_A, 15 * 60_000))
  );

  // Valid 12-char high-entropy code with 10-minute TTL SUCCEEDS
  await assertSucceeds(
    managerADb
      .collection("pairingCodes")
      .doc("CODE9876ABCD")
      .set(createValidPairingCodePayload(MANAGER_A, 600_000))
  );

  // Direct single-doc get by owning manager succeeds
  await assertSucceeds(
    managerADb.collection("pairingCodes").doc("CODE9876ABCD").get()
  );

  // Listing pairingCodes collection is FORBIDDEN even for owning manager (prevents code enumeration)
  await assertFails(managerADb.collection("pairingCodes").get());
  await assertFails(
    managerADb.collection("pairingCodes").where("managerUid", "==", MANAGER_A).get()
  );
  await assertFails(managerBDb.collection("pairingCodes").get());

  // Manager B cannot forge a pairing code on behalf of Manager A
  await assertFails(
    managerBDb
      .collection("pairingCodes")
      .doc("FORGED12ABCD")
      .set(createValidPairingCodePayload(MANAGER_A))
  );
});

test("Atomic pairing enforces single-use, unexpired code, consent, and zero initial command injection", async () => {
  const managerADb = testEnv.authenticatedContext(MANAGER_A).firestore();
  const childDb = testEnv.authenticatedContext(CHILD_DEVICE_UID).firestore();

  await assertSucceeds(
    managerADb
      .collection("pairingCodes")
      .doc("PAIR2026ABCD")
      .set(createValidPairingCodePayload(MANAGER_A))
  );

  // Direct device creation WITHOUT claiming code in same batch must fail
  await assertFails(
    childDb
      .collection("managedDevices")
      .doc("dev_child_01")
      .set(createValidDevicePayload(MANAGER_A, CHILD_DEVICE_UID, "PAIR2026ABCD"))
  );

  // Batch trying to inject pendingCommand='START' or commandSeq=1 on create MUST FAIL
  const maliciousBatch = childDb.batch();
  maliciousBatch.update(childDb.collection("pairingCodes").doc("PAIR2026ABCD"), {
    status: "CLAIMED",
    claimedByUid: CHILD_DEVICE_UID,
    claimedDeviceId: "dev_child_01",
    updatedAt: new Date(Date.now() - 500),
  });
  const injectedDevice = createValidDevicePayload(MANAGER_A, CHILD_DEVICE_UID, "PAIR2026ABCD");
  injectedDevice.pendingCommand = "START";
  injectedDevice.commandSeq = 1;
  maliciousBatch.set(
    childDb.collection("managedDevices").doc("dev_child_01"),
    injectedDevice
  );
  await assertFails(maliciousBatch.commit());

  // Valid atomic batch claim + create with consentApproved == true succeeds
  const batch = childDb.batch();
  batch.update(childDb.collection("pairingCodes").doc("PAIR2026ABCD"), {
    status: "CLAIMED",
    claimedByUid: CHILD_DEVICE_UID,
    claimedDeviceId: "dev_child_01",
    updatedAt: new Date(Date.now() - 500),
  });
  batch.set(
    childDb.collection("managedDevices").doc("dev_child_01"),
    createValidDevicePayload(MANAGER_A, CHILD_DEVICE_UID, "PAIR2026ABCD")
  );
  await assertSucceeds(batch.commit());

  // Re-using an already CLAIMED code must fail
  const replayBatch = childDb.batch();
  replayBatch.update(childDb.collection("pairingCodes").doc("PAIR2026ABCD"), {
    status: "CLAIMED",
    claimedByUid: CHILD_DEVICE_UID,
    claimedDeviceId: "dev_child_02",
    updatedAt: new Date(Date.now() - 200),
  });
  replayBatch.set(
    childDb.collection("managedDevices").doc("dev_child_02"),
    createValidDevicePayload(MANAGER_A, CHILD_DEVICE_UID, "PAIR2026ABCD")
  );
  await assertFails(replayBatch.commit());
});

test("Strict privilege separation: Manager controls commands, Device writes state & ack only, Others blocked", async () => {
  const managerADb = testEnv.authenticatedContext(MANAGER_A).firestore();
  const managerBDb = testEnv.authenticatedContext(MANAGER_B).firestore();
  const childDb = testEnv.authenticatedContext(CHILD_DEVICE_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();

  await assertSucceeds(
    managerADb
      .collection("pairingCodes")
      .doc("LINK7777ABCD")
      .set(createValidPairingCodePayload(MANAGER_A))
  );

  const batch = childDb.batch();
  batch.update(childDb.collection("pairingCodes").doc("LINK7777ABCD"), {
    status: "CLAIMED",
    claimedByUid: CHILD_DEVICE_UID,
    claimedDeviceId: "dev_tablet_1",
    updatedAt: new Date(Date.now() - 500),
  });
  batch.set(
    childDb.collection("managedDevices").doc("dev_tablet_1"),
    createValidDevicePayload(MANAGER_A, CHILD_DEVICE_UID, "LINK7777ABCD")
  );
  await assertSucceeds(batch.commit());

  // Manager A lists own devices
  await assertSucceeds(
    managerADb.collection("managedDevices").where("managerUid", "==", MANAGER_A).get()
  );

  // Manager A sends START command (commandSeq: 1)
  await assertSucceeds(
    managerADb.collection("managedDevices").doc("dev_tablet_1").update({
      desiredBlocking: true,
      pendingCommand: "START",
      commandSeq: 1,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Protected device reports NEEDS_VPN_PERMISSION failure with lastCommandError
  await assertSucceeds(
    childDb.collection("managedDevices").doc("dev_tablet_1").update({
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

  // Manager A sends STOP command (commandSeq: 2)
  await assertSucceeds(
    managerADb.collection("managedDevices").doc("dev_tablet_1").update({
      desiredBlocking: false,
      pendingCommand: "STOP",
      commandSeq: 2,
      updatedAt: new Date(Date.now() - 150),
    })
  );

  // Protected device confirms STOP execution & telemetry
  await assertSucceeds(
    childDb.collection("managedDevices").doc("dev_tablet_1").update({
      blockingActive: false,
      alwaysOnEnabled: true,
      executedCommandSeq: 2,
      lastCommandResult: "APPLIED_STOPPED",
      blockedQueriesCount: 14,
      lastSeenAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Protected device CANNOT forge command confirmation ahead of Manager's commandSeq
  await assertFails(
    childDb.collection("managedDevices").doc("dev_tablet_1").update({
      executedCommandSeq: 99,
      updatedAt: new Date(Date.now() - 80),
    })
  );

  // Protected device CANNOT alter desiredBlocking, pendingCommand, commandSeq, or managerUid
  await assertFails(
    childDb.collection("managedDevices").doc("dev_tablet_1").update({
      desiredBlocking: true,
      pendingCommand: "START",
      commandSeq: 3,
      updatedAt: new Date(Date.now() - 50),
    })
  );
  await assertFails(
    childDb.collection("managedDevices").doc("dev_tablet_1").update({
      managerUid: CHILD_DEVICE_UID,
      updatedAt: new Date(Date.now() - 50),
    })
  );

  // Protected device CANNOT list all manager devices or other users' devices
  await assertFails(childDb.collection("managedDevices").get());
  await assertFails(
    childDb.collection("managedDevices").where("managerUid", "==", MANAGER_A).get()
  );

  // Manager B (different user) CANNOT read, list, update, or delete Manager A's device
  await assertFails(managerBDb.collection("managedDevices").doc("dev_tablet_1").get());
  await assertFails(
    managerBDb.collection("managedDevices").where("managerUid", "==", MANAGER_A).get()
  );
  await assertFails(
    managerBDb.collection("managedDevices").doc("dev_tablet_1").update({
      desiredBlocking: false,
      pendingCommand: "STOP",
      commandSeq: 3,
      updatedAt: new Date(Date.now() - 50),
    })
  );
  await assertFails(managerBDb.collection("managedDevices").doc("dev_tablet_1").delete());

  // Intruder cannot read or touch anything
  await assertFails(intruderDb.collection("managedDevices").doc("dev_tablet_1").get());
  await assertFails(
    intruderDb.collection("managedDevices").doc("dev_tablet_1").update({
      blockingActive: false,
      updatedAt: new Date(Date.now() - 50),
    })
  );
});

test("Shadow fields and future timestamps are rejected", async () => {
  const managerADb = testEnv.authenticatedContext(MANAGER_A).firestore();

  // Ghost field in pairingCodes create
  const badPairing = createValidPairingCodePayload(MANAGER_A);
  badPairing.isAdmin = true;
  await assertFails(
    managerADb.collection("pairingCodes").doc("GHOST123ABCD").set(badPairing)
  );

  // Future createdAt timestamp (> request.time)
  const futurePairing = createValidPairingCodePayload(MANAGER_A);
  futurePairing.createdAt = new Date(Date.now() + 120000);
  await assertFails(
    managerADb.collection("pairingCodes").doc("FUTURE12ABCD").set(futurePairing)
  );
});
