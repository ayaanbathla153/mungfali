package com.example.data

import android.content.Context
import com.example.R
import com.example.domain.DashboardPanelConfig
import com.example.domain.DashboardPreferenceManager
import com.example.domain.Formatters
import com.example.model.*
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class SyncSnapshotMeta(
    val hasPendingWrites: Boolean = false,
    val fromCache: Boolean = false
)

class BusinessRepository(
    val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        createConfiguredFirestore(context.applicationContext)
    )

    companion object {
        fun createConfiguredFirestore(context: Context): FirebaseFirestore {
            val dbId = context.getString(R.string.firestore_database_id)
            val instance = FirebaseFirestore.getInstance(dbId)
            try {
                instance.firestoreSettings = firestoreSettings {
                    setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                }
            } catch (_: IllegalStateException) {
                // Settings already configured on this instance
            }
            return instance
        }
    }

    fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun requireBusinessOwner(business: Business): String {
        val uid = requireUserId()
        require(business.ownerUid == uid) {
            "Only the authenticated business owner can perform this action."
        }
        return uid
    }

    private fun <T> observeCollection(
        businessId: String,
        collectionName: String,
        clazz: Class<T>
    ): Flow<List<T>> = flow {
        val uid = requireUserId()
        val path = "businesses/$businessId/$collectionName"
        emitAll(
            db.collection("businesses").document(businessId).collection(collectionName)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeUserBusinesses(): Flow<List<Business>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("businesses")
                .whereEqualTo("ownerUid", uid)
                .snapshots()
                .map { snap -> snap.toObjects(Business::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, "businesses")
                    }
                    throw error
                }
        )
    }

    fun observeBusinessSyncMeta(businessId: String): Flow<SyncSnapshotMeta> = flow {
        requireUserId()
        emitAll(
            db.collection("businesses").document(businessId).collection("purchases")
                .snapshots()
                .map { snap ->
                    SyncSnapshotMeta(
                        hasPendingWrites = snap.metadata.hasPendingWrites(),
                        fromCache = snap.metadata.isFromCache
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(SyncSnapshotMeta(hasPendingWrites = false, fromCache = true))
                }
        )
    }

    fun observeMembers(businessId: String) = observeCollection(businessId, "members", MemberProfile::class.java)
    fun observeDevices(businessId: String) = observeCollection(businessId, "devices", DeviceRecord::class.java)
    fun observeJoinRequests(businessId: String) = observeCollection(businessId, "joinRequests", JoinRequest::class.java)
    fun observeSuppliers(businessId: String) = observeCollection(businessId, "suppliers", PartyRecord::class.java)
    fun observeRetailers(businessId: String) = observeCollection(businessId, "retailers", PartyRecord::class.java)
    fun observeProducts(businessId: String) = observeCollection(businessId, "products", ProductRecord::class.java)
    fun observeRawVariants(businessId: String) = observeCollection(businessId, "rawVariants", RawMaterialVariantRecord::class.java)
    fun observePurchases(businessId: String) = observeCollection(businessId, "purchases", PurchaseRecord::class.java)
    fun observePackingBatches(businessId: String) = observeCollection(businessId, "packingBatches", PackingBatchRecord::class.java)
    fun observeSales(businessId: String) = observeCollection(businessId, "sales", SaleRecord::class.java)
    fun observePayments(businessId: String) = observeCollection(businessId, "payments", PaymentRecord::class.java)
    fun observeExpenses(businessId: String) = observeCollection(businessId, "expenses", ExpenseRecord::class.java)
    fun observeExpensePayments(businessId: String) = observeCollection(businessId, "expensePayments", ExpensePaymentRecord::class.java)
    fun observeInventoryMovements(businessId: String) = observeCollection(businessId, "inventoryMovements", InventoryMovementRecord::class.java)
    fun observeReturns(businessId: String) = observeCollection(businessId, "returns", ReturnRecord::class.java)
    fun observeCashFlows(businessId: String) = observeCollection(businessId, "cashFlows", CashFlowRecord::class.java)
    fun observeSeasons(businessId: String) = observeCollection(businessId, "seasons", SeasonRecord::class.java)
    fun observeSeasonReports(businessId: String) = observeCollection(businessId, "seasonReports", SeasonReportSnapshot::class.java)
    fun observeAuditLogs(businessId: String) = observeCollection(businessId, "auditLogs", AuditLogRecord::class.java)
    fun observeSyncQueue(businessId: String) = observeCollection(businessId, "syncQueue", SyncQueueEvent::class.java)

    fun observeDashboardPreferences(businessId: String): Flow<List<DashboardPanelConfig>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("businesses").document(businessId)
                .collection("dashboardPreferences").document(uid)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) {
                        DashboardPreferenceManager.DEFAULT_PANELS
                    } else {
                        val rec = snap.toObject(DashboardPreferenceRecord::class.java)
                        DashboardPreferenceManager.sanitize(rec?.panelOrder, rec?.hiddenPanels)
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(DashboardPreferenceManager.DEFAULT_PANELS)
                }
        )
    }

    suspend fun saveDashboardPreferences(businessId: String, panels: List<DashboardPanelConfig>): Result<Unit> {
        return try {
            val uid = requireUserId()
            val path = "businesses/$businessId/dashboardPreferences/$uid"
            val sanitized = DashboardPreferenceManager.sanitize(
                DashboardPreferenceManager.toOrderStrings(panels),
                DashboardPreferenceManager.toHiddenStrings(panels)
            )
            db.collection("businesses").document(businessId)
                .collection("dashboardPreferences").document(uid)
                .set(
                    mapOf(
                        "businessId" to businessId,
                        "uid" to uid,
                        "panelOrder" to DashboardPreferenceManager.toOrderStrings(sanitized),
                        "hiddenPanels" to DashboardPreferenceManager.toHiddenStrings(sanitized),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "businesses/$businessId/dashboardPreferences")
            Result.failure(e)
        }
    }

    /**
     * Creates a brand new business, initial Owner member profile, default season,
     * starter packet products (250g, 500g, 1kg), and registers the current device atomically.
     */
    suspend fun createBusiness(
        businessName: String,
        ownerName: String,
        phone: String,
        address: String,
        language: AppLanguage,
        deviceId: String,
        deviceName: String,
        ownerPin: String
    ): Result<String> {
        val businessId = Formatters.generateId("biz")
        val path = "businesses/$businessId"
        return try {
            val uid = requireUserId()
            require(businessName.trim().length in 1..120) { "Business name is required (max 120 chars)." }
            require(ownerName.trim().length in 1..80) { "Owner name is required." }

            val memberId = Formatters.generateId("mem")
            val seasonId = Formatters.generateId("sea")
            val now = System.currentTimeMillis()
            val memberUids = listOf(uid)

            val batch = db.batch()
            val bizRef = db.collection("businesses").document(businessId)
            batch.set(
                bizRef,
                mapOf(
                    "name" to businessName.trim(),
                    "address" to address.trim().take(300),
                    "phone" to phone.trim().take(30),
                    "ownerUid" to uid,
                    "memberUids" to memberUids,
                    "adminUids" to listOf(uid),
                    "defaultWeightUnit" to WeightUnit.KG.name,
                    "costingMethod" to CostingMethod.FIFO.name,
                    "gstEnabled" to false,
                    "gstin" to "",
                    "defaultGstBasisPoints" to 500L,
                    "openingRawStockGrams" to 0L,
                    "openingRawStockValuePaise" to 0L,
                    "openingCashPaise" to 0L,
                    "openingBankPaise" to 0L,
                    "allowNegativeStockOverride" to false,
                    "language" to language.name,
                    "expenseCategories" to DEFAULT_EXPENSE_CATEGORIES,
                    "sheetsWebhookUrl" to "",
                    "sheetsSpreadsheetId" to "",
                    "activeSeasonId" to seasonId,
                    "overdueDaysThreshold" to 15L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            // Subcollections depend on parent business doc existing in rules
            val subBatch = db.batch()
            val memberRef = bizRef.collection("members").document(memberId)
            subBatch.set(
                memberRef,
                mapOf(
                    "businessId" to businessId,
                    "memberUids" to memberUids,
                    "name" to ownerName.trim(),
                    "role" to MemberRole.OWNER.name,
                    "pinHash" to Formatters.hashPin(ownerPin),
                    "active" to true,
                    "linkedUid" to uid,
                    "registeredDevices" to listOf(deviceId),
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val devRef = bizRef.collection("devices").document(deviceId)
            subBatch.set(
                devRef,
                mapOf(
                    "businessId" to businessId,
                    "memberUids" to memberUids,
                    "deviceName" to deviceName.take(120),
                    "linkedUid" to uid,
                    "lastMemberId" to memberId,
                    "lastMemberName" to ownerName.trim(),
                    "active" to true,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val seasonRef = bizRef.collection("seasons").document(seasonId)
            subBatch.set(
                seasonRef,
                mapOf(
                    "businessId" to businessId,
                    "memberUids" to memberUids,
                    "name" to "Current Season",
                    "startDateMillis" to Formatters.startOfMonthMillis(now),
                    "endDateMillis" to (now + 180L * 86_400_000L),
                    "closed" to false,
                    "closedAtMillis" to 0L,
                    "closedByMemberName" to "",
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Starter common mungfali packet sizes (owner can edit/add any custom size!)
            val starterProducts = listOf(
                Triple("Mungfali 500g", 500L, 0L),
                Triple("Mungfali 1kg", 1000L, 0L),
                Triple("Mungfali 250g", 250L, 0L)
            )
            for ((prodName, weightG, rate) in starterProducts) {
                val prodId = Formatters.generateId("prd")
                subBatch.set(
                    bizRef.collection("products").document(prodId),
                    mapOf(
                        "businessId" to businessId,
                        "memberUids" to memberUids,
                        "name" to prodName,
                        "category" to "Mungfali",
                        "packetWeightGrams" to weightG,
                        "packagingType" to "Pouch",
                        "defaultRawMaterialCostPerPacketPaise" to 0L,
                        "packagingCostPerPacketPaise" to 0L,
                        "defaultLabourCostPerPacketPaise" to 0L,
                        "defaultSellingRatePaise" to rate,
                        "openingPackets" to 0L,
                        "openingCostPerPacketPaise" to 0L,
                        "active" to true,
                        "createdByUid" to uid,
                        "createdByMemberId" to memberId,
                        "createdByMemberName" to ownerName.trim(),
                        "deviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            subBatch.commit().await()
            Result.success(businessId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateBusinessSettings(businessId: String, updates: Map<String, Any>): Result<Unit> {
        val path = "businesses/$businessId"
        return try {
            requireUserId()
            val payload = updates.toMutableMap()
            payload["updatedAt"] = FieldValue.serverTimestamp()
            db.collection("businesses").document(businessId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun generatePairingCode(business: Business): Result<String> {
        val code = Formatters.generatePairingCode()
        val path = "pairingCodes/$code"
        return try {
            val uid = requireUserId()
            val expiresAt = System.currentTimeMillis() + 24L * 3600_000L
            db.collection("pairingCodes").document(code).set(
                mapOf(
                    "businessId" to business.id,
                    "businessName" to business.name,
                    "createdByUid" to uid,
                    "status" to "ACTIVE",
                    "expiresAtMillis" to expiresAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun submitPairingCodeRequest(
        codeRaw: String,
        deviceId: String,
        deviceName: String
    ): Result<String> {
        val code = codeRaw.trim().uppercase()
        return try {
            val uid = requireUserId()
            val email = auth.currentUser?.email.orEmpty()
            require(code.length in 4..32) { "Enter a valid pairing code." }
            val codeSnap = db.collection("pairingCodes").document(code).get().await()
            if (!codeSnap.exists()) return Result.failure(IllegalArgumentException("Pairing code not found."))
            val pairing = codeSnap.toObject(PairingCode::class.java)
                ?: return Result.failure(IllegalArgumentException("Invalid pairing code."))
            if (pairing.status != "ACTIVE" || pairing.expiresAtMillis < System.currentTimeMillis()) {
                return Result.failure(IllegalArgumentException("Pairing code expired or already used."))
            }
            val reqPath = "businesses/${pairing.businessId}/joinRequests/$uid"
            db.collection("businesses").document(pairing.businessId)
                .collection("joinRequests").document(uid)
                .set(
                    mapOf(
                        "businessId" to pairing.businessId,
                        "requesterUid" to uid,
                        "requesterEmail" to email.take(120),
                        "deviceName" to deviceName.take(120),
                        "deviceId" to deviceId,
                        "code" to code,
                        "status" to "PENDING",
                        "memberUids" to listOf(pairing.createdByUid, uid).distinct(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(pairing.businessName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "pairingCodes/$code")
            Result.failure(e)
        }
    }

    /**
     * Owner approves a paired phone: adds requesterUid to business.memberUids, marks joinRequest APPROVED,
     * registers device, and propagates memberUids across existing business subcollections so the new
     * device has instant real-time read/list access.
     */
    suspend fun approveJoinRequest(business: Business, request: JoinRequest): Result<Unit> {
        val path = "businesses/${business.id}/joinRequests/${request.requesterUid}"
        return try {
            val uid = requireUserId()
            val updatedMemberUids = (business.memberUids + request.requesterUid).distinct()
            val bizRef = db.collection("businesses").document(business.id)

            // 1. Update business root + joinRequest + pairingCode + device
            val batch = db.batch()
            batch.update(
                bizRef,
                mapOf(
                    "memberUids" to updatedMemberUids,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                bizRef.collection("joinRequests").document(request.requesterUid),
                mapOf(
                    "status" to "APPROVED",
                    "memberUids" to updatedMemberUids,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                bizRef.collection("devices").document(request.deviceId),
                mapOf(
                    "businessId" to business.id,
                    "memberUids" to updatedMemberUids,
                    "deviceName" to request.deviceName,
                    "linkedUid" to request.requesterUid,
                    "lastMemberId" to "",
                    "lastMemberName" to "",
                    "active" to true,
                    "createdByUid" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            // 2. Propagate updated memberUids to existing subcollection documents in chunks
            val subCollections = listOf(
                "members", "devices", "suppliers", "retailers", "products",
                "purchases", "packingBatches", "sales", "payments", "expenses",
                "expensePayments", "inventoryMovements", "returns", "cashFlows",
                "seasons", "seasonReports", "auditLogs", "syncQueue"
            )
            for (col in subCollections) {
                val snap = bizRef.collection(col).whereArrayContains("memberUids", uid).get().await()
                val chunks = snap.documents.chunked(400)
                for (chunk in chunks) {
                    val syncBatch = db.batch()
                    for (doc in chunk) {
                        syncBatch.update(
                            doc.reference,
                            mapOf(
                                "memberUids" to updatedMemberUids,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    syncBatch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveMember(
        business: Business,
        existingId: String?,
        name: String,
        role: MemberRole,
        pin: String,
        active: Boolean
    ): Result<String> {
        val memberId = existingId?.takeIf { it.isNotBlank() } ?: Formatters.generateId("mem")
        val path = "businesses/${business.id}/members/$memberId"
        return try {
            val uid = requireUserId()
            require(name.trim().length in 1..80) { "Member name is required." }
            val ref = db.collection("businesses").document(business.id).collection("members").document(memberId)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "businessId" to business.id,
                        "memberUids" to business.memberUids,
                        "name" to name.trim(),
                        "role" to role.name,
                        "pinHash" to Formatters.hashPin(pin),
                        "active" to active,
                        "linkedUid" to "",
                        "registeredDevices" to emptyList<String>(),
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val map = mutableMapOf<String, Any>(
                    "name" to name.trim(),
                    "role" to role.name,
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (pin.isNotBlank()) {
                    map["pinHash"] = Formatters.hashPin(pin)
                }
                ref.update(map).await()
            }
            Result.success(memberId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertDeviceSession(
        business: Business,
        deviceId: String,
        deviceName: String,
        member: MemberProfile
    ): Result<Unit> {
        val path = "businesses/${business.id}/devices/$deviceId"
        return try {
            val uid = requireUserId()
            val ref = db.collection("businesses").document(business.id).collection("devices").document(deviceId)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "deviceName" to deviceName.take(120),
                        "lastMemberId" to member.id,
                        "lastMemberName" to member.name.take(80),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "businessId" to business.id,
                        "memberUids" to business.memberUids,
                        "deviceName" to deviceName.take(120),
                        "linkedUid" to uid,
                        "lastMemberId" to member.id,
                        "lastMemberName" to member.name.take(80),
                        "active" to true,
                        "createdByUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveParty(
        business: Business,
        isSupplier: Boolean,
        existingId: String?,
        name: String,
        phone: String,
        address: String,
        location: String,
        gstin: String,
        openingBalancePaise: Long,
        notes: String,
        active: Boolean,
        operator: MemberProfile,
        deviceId: String
    ): Result<String> {
        val col = if (isSupplier) "suppliers" else "retailers"
        val partyId = existingId?.takeIf { it.isNotBlank() } ?: Formatters.generateId(if (isSupplier) "sup" else "ret")
        val path = "businesses/${business.id}/$col/$partyId"
        return try {
            val uid = requireUserId()
            require(name.trim().length in 1..120) { "Party name is required." }
            val bizRef = db.collection("businesses").document(business.id)
            val ref = bizRef.collection(col).document(partyId)
            val batch = db.batch()
            if (existingId.isNullOrBlank()) {
                batch.set(
                    ref,
                    mapOf(
                        "businessId" to business.id,
                        "memberUids" to business.memberUids,
                        "name" to name.trim(),
                        "phone" to phone.trim().take(30),
                        "address" to address.trim().take(300),
                        "location" to location.trim().take(120),
                        "gstin" to gstin.trim().take(30),
                        "openingBalancePaise" to openingBalancePaise,
                        "notes" to notes.trim().take(500),
                        "active" to active,
                        "createdByUid" to uid,
                        "createdByMemberId" to operator.id,
                        "createdByMemberName" to operator.name,
                        "deviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    ref,
                    mapOf(
                        "name" to name.trim(),
                        "phone" to phone.trim().take(30),
                        "address" to address.trim().take(300),
                        "location" to location.trim().take(120),
                        "gstin" to gstin.trim().take(30),
                        "openingBalancePaise" to openingBalancePaise,
                        "notes" to notes.trim().take(500),
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            val syncId = if (existingId.isNullOrBlank()) {
                "${col}_$partyId"
            } else {
                "${col}_${partyId}_${Formatters.generateId("u")}".take(120)
            }
            batch.set(
                bizRef.collection("syncQueue").document(syncId),
                mapOf(
                    "businessId" to business.id,
                    "memberUids" to business.memberUids,
                    "tabName" to if (isSupplier) "Suppliers" else "Retailers",
                    "entityType" to col,
                    "entityId" to partyId,
                    "syncStatus" to SyncStatus.PENDING.name,
                    "retryCount" to 0L,
                    "lastError" to "",
                    "lastSyncedAtMillis" to 0L,
                    "payloadSummary" to "${name.trim()} | Phone: ${phone.trim()} | Opening: ${Formatters.formatRupees(openingBalancePaise)}",
                    "createdByUid" to uid,
                    "deviceId" to deviceId,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(partyId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveProduct(
        business: Business,
        existingId: String?,
        name: String,
        category: String,
        packetWeightGrams: Long,
        packagingType: String,
        packagingCostPerPacketPaise: Long,
        defaultSellingRatePaise: Long,
        openingPackets: Long,
        openingCostPerPacketPaise: Long,
        active: Boolean,
        operator: MemberProfile,
        deviceId: String,
        defaultRawMaterialCostPerPacketPaise: Long = 0L,
        defaultLabourCostPerPacketPaise: Long = 0L
    ): Result<String> {
        val prodId = existingId?.takeIf { it.isNotBlank() } ?: Formatters.generateId("prd")
        val path = "businesses/${business.id}/products/$prodId"
        return try {
            val uid = requireUserId()
            require(name.trim().length in 1..120) { "Product name is required." }
            require(packetWeightGrams in 1..1_000_000) { "Packet weight must be between 1g and 1000kg." }
            val ref = db.collection("businesses").document(business.id).collection("products").document(prodId)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "businessId" to business.id,
                        "memberUids" to business.memberUids,
                        "name" to name.trim(),
                        "category" to category.trim().ifBlank { "Mungfali" }.take(80),
                        "packetWeightGrams" to packetWeightGrams,
                        "packagingType" to packagingType.trim().ifBlank { "Pouch" }.take(80),
                        "defaultRawMaterialCostPerPacketPaise" to maxOf(0L, defaultRawMaterialCostPerPacketPaise),
                        "packagingCostPerPacketPaise" to maxOf(0L, packagingCostPerPacketPaise),
                        "defaultLabourCostPerPacketPaise" to maxOf(0L, defaultLabourCostPerPacketPaise),
                        "defaultSellingRatePaise" to maxOf(0L, defaultSellingRatePaise),
                        "openingPackets" to maxOf(0L, openingPackets),
                        "openingCostPerPacketPaise" to maxOf(0L, openingCostPerPacketPaise),
                        "active" to active,
                        "createdByUid" to uid,
                        "createdByMemberId" to operator.id,
                        "createdByMemberName" to operator.name,
                        "deviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "name" to name.trim(),
                        "category" to category.trim().ifBlank { "Mungfali" }.take(80),
                        "packetWeightGrams" to packetWeightGrams,
                        "packagingType" to packagingType.trim().ifBlank { "Pouch" }.take(80),
                        "defaultRawMaterialCostPerPacketPaise" to maxOf(0L, defaultRawMaterialCostPerPacketPaise),
                        "packagingCostPerPacketPaise" to maxOf(0L, packagingCostPerPacketPaise),
                        "defaultLabourCostPerPacketPaise" to maxOf(0L, defaultLabourCostPerPacketPaise),
                        "defaultSellingRatePaise" to maxOf(0L, defaultSellingRatePaise),
                        "openingPackets" to maxOf(0L, openingPackets),
                        "openingCostPerPacketPaise" to maxOf(0L, openingCostPerPacketPaise),
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(prodId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveRawVariant(
        business: Business,
        existingId: String?,
        name: String,
        defaultUnit: WeightUnit,
        openingStockGrams: Long,
        openingStockValuePaise: Long,
        notes: String,
        active: Boolean,
        operator: MemberProfile,
        deviceId: String,
        isDefault: Boolean = false
    ): Result<String> {
        val variantId = existingId?.takeIf { it.isNotBlank() } ?: Formatters.generateId("raw")
        val path = "businesses/${business.id}/rawVariants/$variantId"
        return try {
            val uid = requireBusinessOwner(business)
            require(name.trim().length in 1..120) { "Variant name is required." }
            val ref = db.collection("businesses").document(business.id).collection("rawVariants").document(variantId)
            if (existingId.isNullOrBlank()) {
                ref.set(
                    mapOf(
                        "businessId" to business.id,
                        "memberUids" to business.memberUids,
                        "name" to name.trim().take(120),
                        "defaultUnit" to defaultUnit.name,
                        "openingStockGrams" to maxOf(0L, openingStockGrams),
                        "openingStockValuePaise" to maxOf(0L, openingStockValuePaise),
                        "notes" to notes.trim().take(300),
                        "active" to active,
                        "isDefault" to isDefault,
                        "createdByUid" to uid,
                        "createdByMemberId" to operator.id,
                        "createdByMemberName" to operator.name,
                        "deviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "name" to name.trim().take(120),
                        "defaultUnit" to defaultUnit.name,
                        "openingStockGrams" to maxOf(0L, openingStockGrams),
                        "openingStockValuePaise" to maxOf(0L, openingStockValuePaise),
                        "notes" to notes.trim().take(300),
                        "active" to active,
                        "isDefault" to isDefault,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(variantId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
