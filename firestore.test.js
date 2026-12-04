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

  it("allows expensePayments CRUD/reversal rules, expense paymentStatus updates, RAW sales, and multi-variant packing batches", async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore(DATABASE_ID);
      await db.collection("businesses").doc("biz_1").set(
        makeBusinessDoc("owner_1", ["owner_1", "op_2"], ["owner_1"])
      );
    });

    const ownerDb = testEnv.authenticatedContext("owner_1").firestore(DATABASE_ID);
    const opDb = testEnv.authenticatedContext("op_2").firestore(DATABASE_ID);
    const outsiderDb = testEnv.authenticatedContext("outsider_9").firestore(DATABASE_ID);

    // 1. Operator creates an UNPAID expense and then records a partial ExpensePayment + updates paymentStatus
    const expRef = opDb.collection("businesses").doc("biz_1").collection("expenses").doc("exp_1");
    await assertSucceeds(
      expRef.set({
        businessId: "biz_1",
        memberUids: ["owner_1", "op_2"],
        dateMillis: Date.now(),
        category: "Shop Rent",
        costBucket: "OPERATING",
        amountPaise: 500000,
        mode: "CASH",
        paymentStatus: "UNPAID",
        paidAmountPaise: 0,
        description: "October rent",
        partyId: "",
        partyName: "Landlord",
        linkedRecordId: "",
        includedInBatchCost: false,
        status: "POSTED",
        reversalReason: "",
        createdByUid: "op_2",
        createdByMemberId: "mem_op",
        createdByMemberName: "Staff",
        updatedByMemberId: "mem_op",
        updatedByMemberName: "Staff",
        deviceId: "dev_2",
        createdAt: nowTs(),
        updatedAt: nowTs(),
      })
    );

    const epRef = opDb.collection("businesses").doc("biz_1").collection("expensePayments").doc("ep_1");
    await assertSucceeds(
      epRef.set({
        businessId: "biz_1",
        memberUids: ["owner_1", "op_2"],
        expenseId: "exp_1",
        expenseCategory: "Shop Rent",
        partyId: "",
        partyName: "Landlord",
        dateMillis: Date.now(),
        amountPaise: 200000,
        mode: "UPI",
        account: "BANK",
        referenceNumber: "UPI1234",
        description: "Part 1",
        status: "POSTED",
        reversalReason: "",
        createdByUid: "op_2",
        createdByMemberId: "mem_op",
        createdByMemberName: "Staff",
        updatedByMemberId: "mem_op",
        updatedByMemberName: "Staff",
        deviceId: "dev_2",
        createdAt: nowTs(),
        updatedAt: nowTs(),
      })
    );

    await assertSucceeds(
      expRef.update({
        paymentStatus: "PARTIALLY_PAID",
        paidAmountPaise: 200000,
        updatedByMemberId: "mem_op",
        updatedByMemberName: "Staff",
        updatedAt: nowTs(),
      })
    );

    // Outsider cannot read expensePayments; nobody can delete; only admin can reverse
    await assertFails(
      outsiderDb.collection("businesses").doc("biz_1").collection("expensePayments").doc("ep_1").get()
    );
    await assertFails(
      ownerDb.collection("businesses").doc("biz_1").collection("expensePayments").doc("ep_1").delete()
    );
    await assertFails(
      epRef.update({
        status: "REVERSED",
        reversalReason: "Mistake",
        updatedByMemberId: "mem_op",
        updatedByMemberName: "Staff",
        updatedAt: nowTs(),
      })
    );
    await assertSucceeds(
      ownerDb.collection("businesses").doc("biz_1").collection("expensePayments").doc("ep_1").update({
        status: "REVERSED",
        reversalReason: "Reversed parent expense",
        updatedByMemberId: "mem_owner",
        updatedByMemberName: "Ramesh Ji",
        updatedAt: nowTs(),
      })
    );

    // 2. Direct Raw Mungfali Sale (saleType: "RAW", empty items list, rawQuantityGrams > 0)
    await assertSucceeds(
      opDb.collection("businesses").doc("biz_1").collection("sales").doc("sal_raw_1").set({
        businessId: "biz_1",
        memberUids: ["owner_1", "op_2"],
        invoiceNumber: "INV-2026-0001",
        saleType: "RAW",
        retailerId: "ret_1",
        retailerName: "Trader Ji",
        dateMillis: Date.now(),
        items: [],
        rawQuantityGrams: 100000,
        rawRateBasis: "PER_KG",
        rawRateInputPaise: 12000,
        rawRatePerKgPaise: 12000,
        totalPackets: 0,
        totalWeightGrams: 100000,
        grossAmountPaise: 1200000,
        discountPaise: 0,
        deliveryChargePaise: 0,
        netSaleAmountPaise: 1200000,
        taxPaise: 0,
        grandTotalPaise: 1200000,
        receivedNowPaise: 500000,
        paymentMode: "CASH",
        cogsPaise: 1000000,
        negativeStockOverride: false,
        notes: "Loose raw sale",
        status: "POSTED",
        reversalReason: "",
        createdByUid: "op_2",
        createdByMemberId: "mem_op",
        createdByMemberName: "Staff",
        updatedByMemberId: "mem_op",
        updatedByMemberName: "Staff",
        deviceId: "dev_2",
        createdAt: nowTs(),
        updatedAt: nowTs(),
      })
    );

    // 3. Smart Multi-Variant Packing Batch
    await assertSucceeds(
      opDb.collection("businesses").doc("biz_1").collection("packingBatches").doc("pck_multi_1").set({
        businessId: "biz_1",
        memberUids: ["owner_1", "op_2"],
        batchCode: "PK-2026-001",
        dateMillis: Date.now(),
        rawLotPurchaseId: "",
        rawConsumedGrams: 105000,
        productId: "MULTI",
        productName: "500g + 1kg",
        packetWeightGrams: 0,
        packetsProduced: 150,
        finishedNetGrams: 100000,
        wastageGrams: 5000,
        rawMaterialCostPaise: 1050000,
        packagingCostPaise: 35000,
        labourCostPaise: 100000,
        otherPackingCostPaise: 0,
        totalBatchCostPaise: 1185000,
        costPerPacketPaise: 7900,
        variants: [
          {
            productId: "p1",
            productName: "Mungfali 500g",
            packetWeightGrams: 500,
            packetsProduced: 100,
            defectivePackets: 2,
            expectedRawGrams: 50000,
            packagingCostPaise: 20000,
            allocatedRawCostPaise: 525000,
            allocatedTotalCostPaise: 595000,
            costPerPacketPaise: 5950,
          },
        ],
        expectedRawGrams: 100000,
        extraRawUsageGrams: 5000,
        recoverableUnusedRawGrams: 15000,
        spillageLossGrams: 5000,
        otherLossGrams: 0,
        defectivePacketsTotal: 2,
        varianceGrams: 0,
        varianceReason: "",
        editedFromBatchId: "",
        notes: "",
        status: "POSTED",
        reversalReason: "",
        createdByUid: "op_2",
        createdByMemberId: "mem_op",
        createdByMemberName: "Staff",
        updatedByMemberId: "mem_op",
        updatedByMemberName: "Staff",
        deviceId: "dev_2",
        createdAt: nowTs(),
        updatedAt: nowTs(),
      })
    );

    // 4. Business update with openingBalancesAsOfMillis
    await assertSucceeds(
      ownerDb.collection("businesses").doc("biz_1").update({
        openingCashPaise: 1000000,
        openingBankPaise: 2500000,
        openingBalancesAsOfMillis: Date.now(),
        updatedAt: nowTs(),
      })
    );
  });
});

