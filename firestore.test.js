const { describe, it, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");

const PROJECT_ID = "demo-no-project";
const DATABASE_ID = "ai-studio-android-mungfali-65c2625d-8405-4202-abc6-137a9e6484f6";

let testEnv;

function nowTs() {
  return new Date();
}

function futureTs() {
  return new Date(Date.now() + 3600_000);
}

function makeBusinessDoc(ownerUid, memberUids = [ownerUid], adminUids = [ownerUid]) {
  return {
    name: "Sharma Mungfali Bhandar",
    address: "Mandi Yard, Bikaner",
    phone: "9876543210",
    ownerUid,
    memberUids,
    adminUids,
    defaultWeightUnit: "KG",
    costingMethod: "FIFO",
    gstEnabled: false,
    gstin: "",
    defaultGstBasisPoints: 500,
    openingRawStockGrams: 0,
    openingRawStockValuePaise: 0,
    openingCashPaise: 0,
    openingBankPaise: 0,
    allowNegativeStockOverride: false,
    language: "EN",
    expenseCategories: ["Transportation", "Labour"],
    sheetsWebhookUrl: "",
    sheetsSpreadsheetId: "",
    activeSeasonId: "sea_1",
    overdueDaysThreshold: 15,
    createdAt: nowTs(),
    updatedAt: nowTs(),
  };
}

function makePurchaseDoc(bizId, uid, memberUids) {
  return {
    businessId: bizId,
    memberUids,
    billNumber: "B-101",
    supplierId: "sup_1",
    supplierName: "Kisan Traders",
    dateMillis: Date.now(),
    grossGrams: 500000,
    deductionGrams: 0,
    acceptedGrams: 500000,
    inputUnit: "KG",
    rateBasis: "PER_KG",
    rateInputPaise: 9000,
    ratePerKgPaise: 9000,
    bagCount: 10,
    basicAmountPaise: 4500000,
    additionalCostPaise: 0,
    discountPaise: 0,
    finalAmountPaise: 4500000,
    landedCostPaise: 4500000,
    paidNowPaise: 1500000,
    paymentMode: "CASH",
    notes: "",
    status: "POSTED",
    reversalReason: "",
    createdByUid: uid,
    createdByMemberId: "mem_owner",
    createdByMemberName: "Ramesh Ji",
    updatedByMemberId: "mem_owner",
    updatedByMemberName: "Ramesh Ji",
    deviceId: "dev_1",
    createdAt: nowTs(),
    updatedAt: nowTs(),
  };
}

describe("Mungfali Khata Firestore Security Rules", () => {
  before(async () => {
    const [host, portStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host,
        port: Number(portStr),
        rules: fs.readFileSync("firestore.rules", "utf8"),
      },
    });
  });

  after(async () => {
    await testEnv.cleanup();
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  it("blocks unauthenticated reads and writes completely", async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore(DATABASE_ID);
    await assertFails(anonDb.collection("businesses").doc("biz_1").get());
    await assertFails(
      anonDb.collection("businesses").doc("biz_1").set(makeBusinessDoc("owner_1"))
    );
    await assertFails(anonDb.collection("pairingCodes").doc("MK123456").get());
  });

  it("allows owner to create business and query via memberUids; blocks outsider", async () => {
    const ownerDb = testEnv.authenticatedContext("owner_1").firestore(DATABASE_ID);
    const outsiderDb = testEnv.authenticatedContext("outsider_9").firestore(DATABASE_ID);

    await assertSucceeds(
      ownerDb.collection("businesses").doc("biz_1").set(makeBusinessDoc("owner_1"))
    );
    await assertSucceeds(
      ownerDb.collection("businesses").where("memberUids", "array-contains", "owner_1").get()
    );
    await assertFails(outsiderDb.collection("businesses").doc("biz_1").get());
    await assertFails(
      outsiderDb.collection("businesses").doc("biz_1").update({ name: "Hacked", updatedAt: nowTs() })
    );
  });

  it("enforces append-only purchases, forbids deletion, and restricts reversals to Admin/Owner", async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore(DATABASE_ID);
      await db.collection("businesses").doc("biz_1").set(
        makeBusinessDoc("owner_1", ["owner_1", "op_2"], ["owner_1"])
      );
    });

    const ownerDb = testEnv.authenticatedContext("owner_1").firestore(DATABASE_ID);
    const opDb = testEnv.authenticatedContext("op_2").firestore(DATABASE_ID);
    const outsiderDb = testEnv.authenticatedContext("outsider_9").firestore(DATABASE_ID);

    // Operator can create a purchase and list purchases via memberUids filter
    await assertSucceeds(
      opDb.collection("businesses").doc("biz_1").collection("purchases").doc("pur_1")
        .set(makePurchaseDoc("biz_1", "op_2", ["owner_1", "op_2"]))
    );
    await assertSucceeds(
      opDb.collection("businesses").doc("biz_1").collection("purchases")
        .where("memberUids", "array-contains", "op_2").get()
    );

    // Outsider cannot read or create
    await assertFails(
      outsiderDb.collection("businesses").doc("biz_1").collection("purchases").doc("pur_1").get()
    );

    // Nobody (not even Owner) can delete financial records
    await assertFails(
      ownerDb.collection("businesses").doc("biz_1").collection("purchases").doc("pur_1").delete()
    );

    // Non-admin operator CANNOT reverse a posted purchase
    await assertFails(
      opDb.collection("businesses").doc("biz_1").collection("purchases").doc("pur_1").update({
        status: "REVERSED",
        reversalReason: "Wrong qty",
        updatedByMemberId: "mem_op",
        updatedByMemberName: "Operator",
        updatedAt: nowTs(),
      })
    );

    // Owner CAN reverse a posted purchase with a reason
    await assertSucceeds(
      ownerDb.collection("businesses").doc("biz_1").collection("purchases").doc("pur_1").update({
        status: "REVERSED",
        reversalReason: "Duplicate entry",
        updatedByMemberId: "mem_owner",
        updatedByMemberName: "Ramesh Ji",
        updatedAt: nowTs(),
      })
    );
  });

  it("enforces pairing code exact-get only, blocks list enumeration, and allows valid joinRequest", async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore(DATABASE_ID);
      await db.collection("businesses").doc("biz_1").set(makeBusinessDoc("owner_1"));
    });

    const ownerDb = testEnv.authenticatedContext("owner_1").firestore(DATABASE_ID);
    const joinerDb = testEnv.authenticatedContext("phone_2").firestore(DATABASE_ID);

    // Owner creates pairing code
    await assertSucceeds(
      ownerDb.collection("pairingCodes").doc("MK7A92BC").set({
        businessId: "biz_1",
        businessName: "Sharma Mungfali Bhandar",
        createdByUid: "owner_1",
        status: "ACTIVE",
        expiresAtMillis: Date.now() + 86400_000,
        createdAt: nowTs(),
        updatedAt: nowTs(),
      })
    );

    // Exact lookup succeeds; collection list is denied
    await assertSucceeds(joinerDb.collection("pairingCodes").doc("MK7A92BC").get());
    await assertFails(joinerDb.collection("pairingCodes").get());

    // Valid join request for self succeeds
    await assertSucceeds(
      joinerDb.collection("businesses").doc("biz_1").collection("joinRequests").doc("phone_2").set({
        businessId: "biz_1",
        requesterUid: "phone_2",
        requesterEmail: "staff@example.com",
        deviceName: "Redmi Note",
        deviceId: "dev_2",
        code: "MK7A92BC",
        status: "PENDING",
        memberUids: ["owner_1", "phone_2"],
        createdAt: nowTs(),
        updatedAt: nowTs(),
      })
    );
  });

  it("rejects future timestamps and injected id field inside document body", async () => {
    const ownerDb = testEnv.authenticatedContext("owner_1").firestore(DATABASE_ID);
    const badFuture = makeBusinessDoc("owner_1");
    badFuture.createdAt = futureTs();
    await assertFails(ownerDb.collection("businesses").doc("biz_future").set(badFuture));

    const badWithId = makeBusinessDoc("owner_1");
    badWithId.id = "biz_injected";
    await assertFails(ownerDb.collection("businesses").doc("biz_injected").set(badWithId));
  });

  it("restricts member creation and season closing to Business Admin/Owner", async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore(DATABASE_ID);
      await db.collection("businesses").doc("biz_1").set(
        makeBusinessDoc("owner_1", ["owner_1", "op_2"], ["owner_1"])
      );
    });

    const ownerDb = testEnv.authenticatedContext("owner_1").firestore(DATABASE_ID);
    const opDb = testEnv.authenticatedContext("op_2").firestore(DATABASE_ID);

    const memberPayload = {
      businessId: "biz_1",
      memberUids: ["owner_1", "op_2"],
      name: "New Staff",
      role: "OPERATOR",
      pinHash: "",
      active: true,
      linkedUid: "",
      registeredDevices: [],
      createdByUid: "op_2",
      createdAt: nowTs(),
      updatedAt: nowTs(),
    };

    // Non-admin operator cannot create member
    await assertFails(
      opDb.collection("businesses").doc("biz_1").collection("members").doc("mem_3").set(memberPayload)
    );

    // Owner can create member
    await assertSucceeds(
      ownerDb.collection("businesses").doc("biz_1").collection("members").doc("mem_3").set({
        ...memberPayload,
        createdByUid: "owner_1",
      })
    );
  });
});
