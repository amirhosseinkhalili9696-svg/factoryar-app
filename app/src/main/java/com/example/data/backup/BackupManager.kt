package com.example.data.backup

import android.content.Context
import android.util.Base64
import androidx.room.withTransaction
import com.example.core.util.JalaliCalendar
import com.example.core.util.PersianNumberUtils
import com.example.core.util.PriceCalculator
import com.example.core.util.SaleUnit
import com.example.core.util.normalized
import com.example.data.local.AppSettingsEntity
import com.example.data.local.BackupHistoryEntity
import com.example.data.local.BackupType
import com.example.data.local.CategoryEntity
import com.example.data.local.ConsolidatedInvoiceEntity
import com.example.data.local.ConsolidatedInvoiceItemEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.FactorYarDatabase
import com.example.data.local.InvoiceEntity
import com.example.data.local.InvoiceItemEntity
import com.example.data.local.ProductEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RestoreSummary(
    val categoriesCount: Int,
    val productsCount: Int,
    val customersCount: Int,
    val invoicesCount: Int,
    val consolidatedCount: Int
)

class BackupManager(
    private val context: Context,
    private val database: FactorYarDatabase
) {
    private val backupMutex = Mutex()

    private val backupsDir: File
        get() = File(context.filesDir, "backups").apply { mkdirs() }

    private val brandingDir: File
        get() = File(context.filesDir, "branding").apply { mkdirs() }

    suspend fun createBackup(type: BackupType): Result<BackupHistoryEntity> =
        backupMutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val payload = buildBackupJson()
                    val jsonBytes = payload.json.toString(2).toByteArray(Charsets.UTF_8)

                    val jDate = JalaliCalendar.today().toStandardString().replace("/", "")
                    val timePart = SimpleDateFormat("HHmmss_SSS", Locale.US).format(Date())
                    val prefix = when (type) {
                        BackupType.AUTO -> "Auto"
                        BackupType.MANUAL -> "Manual"
                        BackupType.PRE_RESTORE -> "PreRestore"
                    }
                    val fileName = "FactorYar_Backup_${prefix}_${jDate}_$timePart.json"
                    val targetFile = File(backupsDir, fileName)
                    val tempFile = File(backupsDir, "$fileName.tmp")

                    FileOutputStream(tempFile).use { fos ->
                        fos.write(jsonBytes)
                        fos.flush()
                        fos.fd.sync()
                    }

                    // Verify written file parses cleanly before promoting
                    val verifyText = tempFile.readText(Charsets.UTF_8)
                    validateBackupJson(JSONObject(verifyText))

                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }

                    val entry = BackupHistoryEntity(
                        fileName = fileName,
                        filePath = targetFile.absolutePath,
                        type = type,
                        createdAt = System.currentTimeMillis(),
                        sizeBytes = targetFile.length(),
                        invoiceCount = payload.invoiceCount,
                        customerCount = payload.customerCount,
                        productCount = payload.productCount
                    )
                    val id = database.backupHistoryDao().insert(entry)

                    if (type == BackupType.AUTO) {
                        pruneOldAutoBackups(maxKeep = 15)
                    }

                    entry.copy(id = id)
                }
            }
        }

    suspend fun exportBackupJsonString(): Result<String> =
        backupMutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    buildBackupJson().json.toString(2)
                }
            }
        }

    suspend fun restoreFromFile(file: File): Result<RestoreSummary> =
        withContext(Dispatchers.IO) {
            if (!file.exists() || !file.canRead()) {
                return@withContext Result.failure(IllegalArgumentException("فایل پشتیبان در دسترس نیست."))
            }
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrElse {
                return@withContext Result.failure(IllegalStateException("خواندن فایل پشتیبان ناموفق بود."))
            }
            restoreFromJsonString(text)
        }

    suspend fun restoreFromJsonString(rawJson: String): Result<RestoreSummary> {
        // First validate BEFORE creating pre-restore backup or touching DB
        val parsed = withContext(Dispatchers.Default) {
            runCatching {
                val root = JSONObject(rawJson)
                validateBackupJson(root)
                parseBackupPayload(root)
            }
        }.getOrElse { err ->
            return Result.failure(
                IllegalArgumentException(err.message ?: "فایل پشتیبان معتبر نیست یا ناقص است.")
            )
        }

        // Create safety pre-restore backup of current state
        val preRestore = createBackup(BackupType.PRE_RESTORE)
        if (preRestore.isFailure) {
            return Result.failure(
                IllegalStateException("امکان تهیه نسخه پشتیبان ایمن پیش از بازیابی وجود نداشت.")
            )
        }

        return backupMutex.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val restoredLogoPath = restoreLogoFile(parsed.logoBase64)
                    val finalSettings = parsed.settings.copy(logoPath = restoredLogoPath)
                    val existingHistory = database.backupHistoryDao().getAllSnapshot()

                    database.withTransaction {
                        database.consolidatedInvoiceDao().deleteAllItems()
                        database.consolidatedInvoiceDao().deleteAll()
                        database.invoiceDao().deleteAllItems()
                        database.invoiceDao().deleteAllInvoices()
                        database.productDao().deleteAll()
                        database.categoryDao().deleteAll()
                        database.customerDao().deleteAll()

                        if (parsed.categories.isNotEmpty()) {
                            database.categoryDao().insertAll(parsed.categories)
                        }
                        if (parsed.products.isNotEmpty()) {
                            database.productDao().insertAll(parsed.products)
                        }
                        if (parsed.customers.isNotEmpty()) {
                            database.customerDao().insertAll(parsed.customers)
                        }
                        if (parsed.invoices.isNotEmpty()) {
                            database.invoiceDao().insertAllInvoices(parsed.invoices)
                        }
                        if (parsed.invoiceItems.isNotEmpty()) {
                            database.invoiceDao().insertItems(parsed.invoiceItems)
                        }
                        if (parsed.consolidatedInvoices.isNotEmpty()) {
                            database.consolidatedInvoiceDao().insertAllConsolidated(parsed.consolidatedInvoices)
                        }
                        if (parsed.consolidatedItems.isNotEmpty()) {
                            database.consolidatedInvoiceDao().insertItems(parsed.consolidatedItems)
                        }
                        database.appSettingsDao().upsert(finalSettings)
                        if (existingHistory.isNotEmpty()) {
                            database.backupHistoryDao().insertAll(existingHistory)
                        }
                    }

                    RestoreSummary(
                        categoriesCount = parsed.categories.size,
                        productsCount = parsed.products.size,
                        customersCount = parsed.customers.size,
                        invoicesCount = parsed.invoices.size,
                        consolidatedCount = parsed.consolidatedInvoices.size
                    )
                }
            }
        }
    }

    private suspend fun pruneOldAutoBackups(maxKeep: Int) {
        val autoList = database.backupHistoryDao().getAutoBackupsDesc()
        if (autoList.size > maxKeep) {
            autoList.drop(maxKeep).forEach { old ->
                runCatching { File(old.filePath).delete() }
                database.backupHistoryDao().deleteById(old.id)
            }
        }
    }

    private fun restoreLogoFile(logoBase64: String?): String? {
        val logoFile = File(brandingDir, "business_logo.png")
        if (logoBase64.isNullOrBlank()) {
            if (logoFile.exists()) logoFile.delete()
            return null
        }
        val bytes = Base64.decode(logoBase64, Base64.DEFAULT)
        val tempLogo = File(brandingDir, "business_logo.png.tmp")
        FileOutputStream(tempLogo).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }
        if (!tempLogo.renameTo(logoFile)) {
            tempLogo.copyTo(logoFile, overwrite = true)
            tempLogo.delete()
        }
        return logoFile.absolutePath
    }

    private suspend fun buildBackupJson(): BuiltBackup {
        val categories = database.categoryDao().getAllSnapshot()
        val products = database.productDao().getAllRawSnapshot()
        val customers = database.customerDao().getAllRawSnapshot()
        val invoices = database.invoiceDao().getAllInvoicesSnapshot()
        val invoiceItems = database.invoiceDao().getAllInvoiceItemsSnapshot()
        val consolidated = database.consolidatedInvoiceDao().getAllSnapshot()
        val consolidatedItems = database.consolidatedInvoiceDao().getAllItemsSnapshot()
        val settings = database.appSettingsDao().getSettings() ?: AppSettingsEntity()

        val logoBase64 = settings.logoPath?.let { path ->
            val file = File(path)
            if (file.exists() && file.canRead()) {
                Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            } else null
        }

        val root = JSONObject().apply {
            put("app", "FactorYar")
            put("schemaVersion", SCHEMA_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("settings", JSONObject().apply {
                put("businessName", settings.businessName)
                put("businessPhone", settings.businessPhone)
                put("nextInvoiceNumber", settings.nextInvoiceNumber)
                put("nextConsolidatedNumber", settings.nextConsolidatedNumber)
                put("autoBackupEnabled", settings.autoBackupEnabled)
                put("showPhoneOnInvoice", settings.showPhoneOnInvoice)
                put("compactNumbersInCards", settings.compactNumbersInCards)
            })
            if (logoBase64 != null) {
                put("logoBase64", logoBase64)
            } else {
                put("logoBase64", JSONObject.NULL)
            }
            put("categories", JSONArray().apply {
                categories.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("createdAt", c.createdAt)
                    })
                }
            })
            put("products", JSONArray().apply {
                products.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("categoryId", p.categoryId ?: JSONObject.NULL)
                        put("unit", p.unit.name)
                        put("defaultPrice", p.defaultPrice)
                        put("isActive", p.isActive)
                        put("isDeleted", p.isDeleted)
                        put("createdAt", p.createdAt)
                        put("updatedAt", p.updatedAt)
                    })
                }
            })
            put("customers", JSONArray().apply {
                customers.forEach { cu ->
                    put(JSONObject().apply {
                        put("id", cu.id)
                        put("name", cu.name)
                        put("phone", cu.phone)
                        put("notes", cu.notes)
                        put("isDeleted", cu.isDeleted)
                        put("createdAt", cu.createdAt)
                        put("updatedAt", cu.updatedAt)
                    })
                }
            })
            put("invoices", JSONArray().apply {
                invoices.forEach { inv ->
                    put(JSONObject().apply {
                        put("id", inv.id)
                        put("invoiceNumber", inv.invoiceNumber)
                        put("customerId", inv.customerId ?: JSONObject.NULL)
                        put("customerNameSnapshot", inv.customerNameSnapshot)
                        put("customerPhoneSnapshot", inv.customerPhoneSnapshot)
                        put("jalaliYear", inv.jalaliYear)
                        put("jalaliMonth", inv.jalaliMonth)
                        put("jalaliDay", inv.jalaliDay)
                        put("epochDay", inv.epochDay)
                        put("totalAmount", inv.totalAmount)
                        put("printableNotes", inv.printableNotes)
                        put("internalNotes", inv.internalNotes)
                        put("createdAt", inv.createdAt)
                        put("updatedAt", inv.updatedAt)
                    })
                }
            })
            put("invoiceItems", JSONArray().apply {
                invoiceItems.forEach { item ->
                    put(JSONObject().apply {
                        put("id", item.id)
                        put("invoiceId", item.invoiceId)
                        put("productId", item.productId ?: JSONObject.NULL)
                        put("productNameSnapshot", item.productNameSnapshot)
                        put("unit", item.unit.name)
                        put("quantity", item.quantity.normalized().toPlainString())
                        put("unitPrice", item.unitPrice)
                        put("lineTotal", item.lineTotal)
                        put("sortOrder", item.sortOrder)
                    })
                }
            })
            put("consolidatedInvoices", JSONArray().apply {
                consolidated.forEach { ci ->
                    put(JSONObject().apply {
                        put("id", ci.id)
                        put("consolidatedNumber", ci.consolidatedNumber)
                        put("customerId", ci.customerId ?: JSONObject.NULL)
                        put("customerNameSnapshot", ci.customerNameSnapshot)
                        put("customerPhoneSnapshot", ci.customerPhoneSnapshot)
                        put("startEpochDay", ci.startEpochDay)
                        put("endEpochDay", ci.endEpochDay)
                        put("startJalali", ci.startJalali)
                        put("endJalali", ci.endJalali)
                        put("issueEpochDay", ci.issueEpochDay)
                        put("issueJalali", ci.issueJalali)
                        put("sourceInvoiceIds", ci.sourceInvoiceIds)
                        put("sourceInvoiceNumbers", ci.sourceInvoiceNumbers)
                        put("totalAmount", ci.totalAmount)
                        put("printableNotes", ci.printableNotes)
                        put("createdAt", ci.createdAt)
                    })
                }
            })
            put("consolidatedInvoiceItems", JSONArray().apply {
                consolidatedItems.forEach { item ->
                    put(JSONObject().apply {
                        put("id", item.id)
                        put("consolidatedInvoiceId", item.consolidatedInvoiceId)
                        put("productId", item.productId ?: JSONObject.NULL)
                        put("productNameSnapshot", item.productNameSnapshot)
                        put("unit", item.unit.name)
                        put("quantity", item.quantity.normalized().toPlainString())
                        put("unitPrice", item.unitPrice)
                        put("lineTotal", item.lineTotal)
                        put("sortOrder", item.sortOrder)
                    })
                }
            })
        }

        return BuiltBackup(
            json = root,
            invoiceCount = invoices.size,
            customerCount = customers.count { !it.isDeleted },
            productCount = products.count { !it.isDeleted }
        )
    }

    private fun validateBackupJson(root: JSONObject) {
        require(root.optString("app") == "FactorYar") {
            "این فایل متعلق به برنامه فاکتور یار نیست."
        }
        val version = root.optInt("schemaVersion", -1)
        require(version in 1..SCHEMA_VERSION) {
            "نسخه فایل پشتیبان سازگار نیست."
        }
        val requiredObjects = listOf("settings")
        val requiredArrays = listOf(
            "categories",
            "products",
            "customers",
            "invoices",
            "invoiceItems",
            "consolidatedInvoices",
            "consolidatedInvoiceItems"
        )
        requiredObjects.forEach { key ->
            require(root.has(key) && root.optJSONObject(key) != null) {
                "ساختار فایل پشتیبان ناقص است ($key)."
            }
        }
        requiredArrays.forEach { key ->
            require(root.has(key) && root.optJSONArray(key) != null) {
                "ساختار فایل پشتیبان ناقص است ($key)."
            }
        }
    }

    private fun parseBackupPayload(root: JSONObject): ParsedBackup {
        val settingsObj = root.getJSONObject("settings")
        val settings = AppSettingsEntity(
            id = 1,
            businessName = settingsObj.optString("businessName", "مزه‌باز").ifBlank { "مزه‌باز" },
            businessPhone = settingsObj.optString("businessPhone", ""),
            logoPath = null,
            nextInvoiceNumber = settingsObj.optInt("nextInvoiceNumber", 1).coerceAtLeast(1),
            nextConsolidatedNumber = settingsObj.optInt("nextConsolidatedNumber", 1).coerceAtLeast(1),
            autoBackupEnabled = settingsObj.optBoolean("autoBackupEnabled", true),
            showPhoneOnInvoice = settingsObj.optBoolean("showPhoneOnInvoice", true),
            compactNumbersInCards = settingsObj.optBoolean("compactNumbersInCards", false)
        )

        val logoBase64 = if (root.isNull("logoBase64")) null else root.optString("logoBase64", "").ifBlank { null }

        val categoriesArr = root.getJSONArray("categories")
        val categories = (0 until categoriesArr.length()).map { i ->
            val obj = categoriesArr.getJSONObject(i)
            CategoryEntity(
                id = obj.getLong("id"),
                name = obj.getString("name"),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }

        val productsArr = root.getJSONArray("products")
        val products = (0 until productsArr.length()).map { i ->
            val obj = productsArr.getJSONObject(i)
            ProductEntity(
                id = obj.getLong("id"),
                name = obj.getString("name"),
                categoryId = if (obj.isNull("categoryId")) null else obj.getLong("categoryId"),
                unit = SaleUnit.fromName(obj.getString("unit")),
                defaultPrice = obj.getLong("defaultPrice"),
                isActive = obj.optBoolean("isActive", true),
                isDeleted = obj.optBoolean("isDeleted", false),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }

        val customersArr = root.getJSONArray("customers")
        val customers = (0 until customersArr.length()).map { i ->
            val obj = customersArr.getJSONObject(i)
            CustomerEntity(
                id = obj.getLong("id"),
                name = obj.getString("name"),
                phone = obj.optString("phone", ""),
                notes = obj.optString("notes", ""),
                isDeleted = obj.optBoolean("isDeleted", false),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }

        val invoicesArr = root.getJSONArray("invoices")
        val invoices = (0 until invoicesArr.length()).map { i ->
            val obj = invoicesArr.getJSONObject(i)
            InvoiceEntity(
                id = obj.getLong("id"),
                invoiceNumber = obj.getInt("invoiceNumber"),
                customerId = if (obj.isNull("customerId")) null else obj.getLong("customerId"),
                customerNameSnapshot = obj.getString("customerNameSnapshot"),
                customerPhoneSnapshot = obj.optString("customerPhoneSnapshot", ""),
                jalaliYear = obj.getInt("jalaliYear"),
                jalaliMonth = obj.getInt("jalaliMonth"),
                jalaliDay = obj.getInt("jalaliDay"),
                epochDay = obj.getLong("epochDay"),
                totalAmount = obj.getLong("totalAmount"),
                printableNotes = obj.optString("printableNotes", ""),
                internalNotes = obj.optString("internalNotes", ""),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }

        val itemsArr = root.getJSONArray("invoiceItems")
        val invoiceItems = (0 until itemsArr.length()).map { i ->
            val obj = itemsArr.getJSONObject(i)
            val qty = parseBackupQuantity(obj)
            val unitPrice = obj.getLong("unitPrice")
            val lineTotal = obj.getLong("lineTotal")
            require(unitPrice >= 0L && lineTotal >= 0L) {
                "مبلغ نامعتبر در ردیف فاکتور فایل پشتیبان."
            }
            InvoiceItemEntity(
                id = obj.getLong("id"),
                invoiceId = obj.getLong("invoiceId"),
                productId = if (obj.isNull("productId")) null else obj.getLong("productId"),
                productNameSnapshot = obj.getString("productNameSnapshot"),
                unit = SaleUnit.fromName(obj.getString("unit")),
                quantity = qty,
                unitPrice = unitPrice,
                lineTotal = lineTotal,
                sortOrder = obj.optInt("sortOrder", i)
            )
        }

        val consolidatedArr = root.getJSONArray("consolidatedInvoices")
        val consolidatedInvoices = (0 until consolidatedArr.length()).map { i ->
            val obj = consolidatedArr.getJSONObject(i)
            ConsolidatedInvoiceEntity(
                id = obj.getLong("id"),
                consolidatedNumber = obj.getInt("consolidatedNumber"),
                customerId = if (obj.isNull("customerId")) null else obj.getLong("customerId"),
                customerNameSnapshot = obj.getString("customerNameSnapshot"),
                customerPhoneSnapshot = obj.optString("customerPhoneSnapshot", ""),
                startEpochDay = obj.getLong("startEpochDay"),
                endEpochDay = obj.getLong("endEpochDay"),
                startJalali = obj.getString("startJalali"),
                endJalali = obj.getString("endJalali"),
                issueEpochDay = obj.getLong("issueEpochDay"),
                issueJalali = obj.getString("issueJalali"),
                sourceInvoiceIds = obj.optString("sourceInvoiceIds", ""),
                sourceInvoiceNumbers = obj.optString("sourceInvoiceNumbers", ""),
                totalAmount = obj.getLong("totalAmount"),
                printableNotes = obj.optString("printableNotes", ""),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }

        val cItemsArr = root.getJSONArray("consolidatedInvoiceItems")
        val consolidatedItems = (0 until cItemsArr.length()).map { i ->
            val obj = cItemsArr.getJSONObject(i)
            val qty = parseBackupQuantity(obj)
            val unitPrice = obj.getLong("unitPrice")
            val lineTotal = obj.getLong("lineTotal")
            require(unitPrice >= 0L && lineTotal >= 0L) {
                "مبلغ نامعتبر در ردیف فاکتور تجمیعی فایل پشتیبان."
            }
            ConsolidatedInvoiceItemEntity(
                id = obj.getLong("id"),
                consolidatedInvoiceId = obj.getLong("consolidatedInvoiceId"),
                productId = if (obj.isNull("productId")) null else obj.getLong("productId"),
                productNameSnapshot = obj.getString("productNameSnapshot"),
                unit = SaleUnit.fromName(obj.getString("unit")),
                quantity = qty,
                unitPrice = unitPrice,
                lineTotal = lineTotal,
                sortOrder = obj.optInt("sortOrder", i)
            )
        }

        // Adjust sequence counters to be strictly above max existing invoice numbers
        val maxInvNum = invoices.maxOfOrNull { it.invoiceNumber } ?: 0
        val maxConsNum = consolidatedInvoices.maxOfOrNull { it.consolidatedNumber } ?: 0
        val safeSettings = settings.copy(
            nextInvoiceNumber = maxOf(settings.nextInvoiceNumber, maxInvNum + 1),
            nextConsolidatedNumber = maxOf(settings.nextConsolidatedNumber, maxConsNum + 1)
        )

        return ParsedBackup(
            settings = safeSettings,
            logoBase64 = logoBase64,
            categories = categories,
            products = products,
            customers = customers,
            invoices = invoices,
            invoiceItems = invoiceItems,
            consolidatedInvoices = consolidatedInvoices,
            consolidatedItems = consolidatedItems
        )
    }

    private fun parseBackupQuantity(obj: JSONObject): BigDecimal {
        val raw = obj.opt("quantity")
        if (raw == null || raw == JSONObject.NULL) {
            throw IllegalArgumentException("مقدار کالا در فایل پشتیبان موجود نیست.")
        }
        if ((raw is Double && !raw.isFinite()) || (raw is Float && !raw.isFinite())) {
            throw IllegalArgumentException("مقدار عددی نامعتبر در فایل پشتیبان.")
        }
        val text = raw.toString().trim()
        if (text.isEmpty() ||
            text.equals("NaN", ignoreCase = true) ||
            text.contains("Infinity", ignoreCase = true)
        ) {
            throw IllegalArgumentException("مقدار عددی نامعتبر در فایل پشتیبان.")
        }
        val bd = if (raw is Number) {
            runCatching { BigDecimal(text).normalized() }.getOrElse {
                throw IllegalArgumentException("فرمت مقدار در فایل پشتیبان نامعتبر است.")
            }
        } else {
            PersianNumberUtils.parsePositiveQuantity(text).getOrThrow()
        }
        if (bd <= BigDecimal.ZERO || bd > PriceCalculator.MAX_QUANTITY) {
            throw IllegalArgumentException("مقدار کالا در فایل پشتیبان خارج از محدوده مجاز است.")
        }
        return bd
    }

    private data class BuiltBackup(
        val json: JSONObject,
        val invoiceCount: Int,
        val customerCount: Int,
        val productCount: Int
    )

    private data class ParsedBackup(
        val settings: AppSettingsEntity,
        val logoBase64: String?,
        val categories: List<CategoryEntity>,
        val products: List<ProductEntity>,
        val customers: List<CustomerEntity>,
        val invoices: List<InvoiceEntity>,
        val invoiceItems: List<InvoiceItemEntity>,
        val consolidatedInvoices: List<ConsolidatedInvoiceEntity>,
        val consolidatedItems: List<ConsolidatedInvoiceItemEntity>
    )

    companion object {
        const val SCHEMA_VERSION = 2
    }
}
