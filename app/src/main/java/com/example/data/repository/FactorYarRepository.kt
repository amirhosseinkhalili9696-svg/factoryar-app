package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.util.InvoiceLineDraft
import com.example.core.util.JalaliCalendar
import com.example.core.util.JalaliDate
import com.example.core.util.PersianNumberUtils
import com.example.core.util.PriceCalculator
import com.example.core.util.SaleUnit
import com.example.data.backup.BackupManager
import com.example.data.local.AppSettingsEntity
import com.example.data.local.BackupHistoryEntity
import com.example.data.local.BackupType
import com.example.data.local.CategoryEntity
import com.example.data.local.ConsolidatedInvoiceEntity
import com.example.data.local.ConsolidatedInvoiceItemEntity
import com.example.data.local.ConsolidatedInvoiceWithItems
import com.example.data.local.CustomerEntity
import com.example.data.local.FactorYarDatabase
import com.example.data.local.InvoiceEntity
import com.example.data.local.InvoiceItemEntity
import com.example.data.local.InvoiceWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ProductWithCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class FactorYarRepository(
    private val database: FactorYarDatabase,
    val backupManager: BackupManager
) {
    private val categoryDao = database.categoryDao()
    private val productDao = database.productDao()
    private val customerDao = database.customerDao()
    private val invoiceDao = database.invoiceDao()
    private val consolidatedDao = database.consolidatedInvoiceDao()
    private val settingsDao = database.appSettingsDao()
    private val backupHistoryDao = database.backupHistoryDao()

    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val allProducts: Flow<List<ProductWithCategory>> = productDao.observeAllProducts()
    val activeProducts: Flow<List<ProductWithCategory>> = productDao.observeActiveProducts()
    val customers: Flow<List<CustomerEntity>> = customerDao.observeAllCustomers()
    val invoices: Flow<List<InvoiceWithItems>> = invoiceDao.observeAllInvoicesWithItems()
    val consolidatedInvoices: Flow<List<ConsolidatedInvoiceWithItems>> = consolidatedDao.observeAll()
    val backupHistory: Flow<List<BackupHistoryEntity>> = backupHistoryDao.observeAll()

    val settings: Flow<AppSettingsEntity> = settingsDao.observeSettings()
        .map { it ?: AppSettingsEntity() }

    suspend fun ensureSettings(): AppSettingsEntity {
        val existing = settingsDao.getSettings()
        if (existing != null) return existing
        val initial = AppSettingsEntity()
        settingsDao.upsert(initial)
        return initial
    }

    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        database.withTransaction {
            val current = ensureSettings()
            settingsDao.upsert(transform(current))
        }
    }

    // --- Categories ---

    suspend fun addCategory(name: String): Result<Long> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("نام دسته‌بندی را وارد کنید."))
        return runCatching { categoryDao.insert(CategoryEntity(name = trimmed)) }
    }

    suspend fun updateCategory(category: CategoryEntity, newName: String): Result<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("نام دسته‌بندی نمی‌تواند خالی باشد."))
        return runCatching { categoryDao.update(category.copy(name = trimmed)) }
    }

    suspend fun deleteCategory(category: CategoryEntity): Result<Unit> {
        val dependentCount = productDao.countNonDeletedByCategory(category.id)
        if (dependentCount > 0) {
            return Result.failure(
                IllegalStateException(
                    "این دسته‌بندی دارای ${PersianNumberUtils.formatLong(dependentCount.toLong())} محصول است و قابل حذف نیست."
                )
            )
        }
        return runCatching {
            database.withTransaction {
                productDao.detachDeletedFromCategory(category.id)
                categoryDao.delete(category)
            }
        }
    }

    // --- Products ---

    suspend fun addProduct(
        name: String,
        categoryId: Long?,
        unit: SaleUnit,
        defaultPrice: Long,
        isActive: Boolean
    ): Result<Long> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("نام محصول را وارد کنید."))
        if (defaultPrice < 0L) return Result.failure(IllegalArgumentException("قیمت محصول نمی‌تواند منفی باشد."))
        return runCatching {
            productDao.insert(
                ProductEntity(
                    name = trimmed,
                    categoryId = categoryId,
                    unit = unit,
                    defaultPrice = defaultPrice,
                    isActive = isActive
                )
            )
        }
    }

    suspend fun updateProduct(
        product: ProductEntity,
        name: String,
        categoryId: Long?,
        unit: SaleUnit,
        defaultPrice: Long,
        isActive: Boolean
    ): Result<Unit> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("نام محصول را وارد کنید."))
        if (defaultPrice < 0L) return Result.failure(IllegalArgumentException("قیمت محصول نمی‌تواند منفی باشد."))
        return runCatching {
            productDao.update(
                product.copy(
                    name = trimmed,
                    categoryId = categoryId,
                    unit = unit,
                    defaultPrice = defaultPrice,
                    isActive = isActive,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun setProductActive(productId: Long, isActive: Boolean) {
        productDao.setActive(productId, isActive)
    }

    suspend fun deleteProduct(productId: Long) {
        // Soft delete preserves all historical invoice references
        productDao.softDelete(productId)
    }

    // --- Customers ---

    suspend fun addCustomer(name: String, phone: String, notes: String): Result<CustomerEntity> {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return Result.failure(IllegalArgumentException("نام مشتری را وارد کنید."))
        val entity = CustomerEntity(
            name = trimmedName,
            phone = phone.trim(),
            notes = notes.trim()
        )
        return runCatching {
            val id = customerDao.insert(entity)
            entity.copy(id = id)
        }
    }

    suspend fun updateCustomer(
        customer: CustomerEntity,
        name: String,
        phone: String,
        notes: String
    ): Result<Unit> {
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) return Result.failure(IllegalArgumentException("نام مشتری را وارد کنید."))
        return runCatching {
            customerDao.update(
                customer.copy(
                    name = trimmedName,
                    phone = phone.trim(),
                    notes = notes.trim(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun deleteCustomer(customerId: Long) {
        // Soft delete preserves historical invoice snapshots
        customerDao.softDelete(customerId)
    }

    fun observeCustomerInvoices(customerId: Long): Flow<List<InvoiceWithItems>> =
        invoiceDao.observeCustomerInvoices(customerId)

    // --- Invoices ---

    suspend fun getInvoiceWithItems(invoiceId: Long): InvoiceWithItems? =
        invoiceDao.getInvoiceWithItems(invoiceId)

    fun observeInvoiceWithItems(invoiceId: Long): Flow<InvoiceWithItems?> =
        invoiceDao.observeInvoiceWithItems(invoiceId)

    suspend fun saveNewInvoice(
        customer: CustomerEntity,
        date: JalaliDate,
        lines: List<InvoiceLineDraft>,
        printableNotes: String,
        internalNotes: String
    ): Result<InvoiceWithItems> {
        if (lines.isEmpty()) {
            return Result.failure(IllegalArgumentException("حداقل یک محصول به فاکتور اضافه کنید."))
        }

        val saved = runCatching {
            val mergedLines = normalizeAndMergeLines(lines)
            val total = PriceCalculator.sumLineTotals(mergedLines.map { it.lineTotal })

            database.withTransaction {
                val settings = ensureSettings()
                val assignedNumber = settings.nextInvoiceNumber
                settingsDao.incrementNextInvoiceNumber()

                val invoiceEntity = InvoiceEntity(
                    invoiceNumber = assignedNumber,
                    customerId = customer.id,
                    customerNameSnapshot = customer.name,
                    customerPhoneSnapshot = customer.phone,
                    jalaliYear = date.year,
                    jalaliMonth = date.month,
                    jalaliDay = date.day,
                    epochDay = date.toEpochDay(),
                    totalAmount = total,
                    printableNotes = printableNotes.trim(),
                    internalNotes = internalNotes.trim()
                )
                val invoiceId = invoiceDao.insertInvoice(invoiceEntity)
                val itemEntities = mergedLines.mapIndexed { idx, line ->
                    InvoiceItemEntity(
                        invoiceId = invoiceId,
                        productId = line.productId,
                        productNameSnapshot = line.productName,
                        unit = line.unit,
                        quantity = line.quantity,
                        unitPrice = line.unitPrice,
                        lineTotal = line.lineTotal,
                        sortOrder = idx
                    )
                }
                invoiceDao.insertItems(itemEntities)
                InvoiceWithItems(
                    invoice = invoiceEntity.copy(id = invoiceId),
                    items = itemEntities
                )
            }
        }

        if (saved.isSuccess) {
            val autoEnabled = settingsDao.getSettings()?.autoBackupEnabled ?: true
            if (autoEnabled) {
                backupManager.createBackup(BackupType.AUTO)
            }
        }
        return saved
    }

    suspend fun updateExistingInvoice(
        invoiceId: Long,
        customer: CustomerEntity,
        date: JalaliDate,
        lines: List<InvoiceLineDraft>,
        printableNotes: String,
        internalNotes: String
    ): Result<InvoiceWithItems> {
        if (lines.isEmpty()) {
            return Result.failure(IllegalArgumentException("فاکتور باید حداقل یک ردیف داشته باشد."))
        }

        val updated = runCatching {
            val mergedLines = normalizeAndMergeLines(lines)
            val total = PriceCalculator.sumLineTotals(mergedLines.map { it.lineTotal })

            database.withTransaction {
                val existing = invoiceDao.getInvoiceWithItems(invoiceId)
                    ?: throw IllegalStateException("فاکتور مورد نظر یافت نشد.")
                val updatedInvoice = existing.invoice.copy(
                    customerId = customer.id,
                    customerNameSnapshot = customer.name,
                    customerPhoneSnapshot = customer.phone,
                    jalaliYear = date.year,
                    jalaliMonth = date.month,
                    jalaliDay = date.day,
                    epochDay = date.toEpochDay(),
                    totalAmount = total,
                    printableNotes = printableNotes.trim(),
                    internalNotes = internalNotes.trim(),
                    updatedAt = System.currentTimeMillis()
                )
                invoiceDao.updateInvoice(updatedInvoice)
                invoiceDao.deleteItemsByInvoiceId(invoiceId)
                val itemEntities = mergedLines.mapIndexed { idx, line ->
                    InvoiceItemEntity(
                        invoiceId = invoiceId,
                        productId = line.productId,
                        productNameSnapshot = line.productName,
                        unit = line.unit,
                        quantity = line.quantity,
                        unitPrice = line.unitPrice,
                        lineTotal = line.lineTotal,
                        sortOrder = idx
                    )
                }
                invoiceDao.insertItems(itemEntities)
                InvoiceWithItems(invoice = updatedInvoice, items = itemEntities)
            }
        }

        if (updated.isSuccess) {
            val autoEnabled = settingsDao.getSettings()?.autoBackupEnabled ?: true
            if (autoEnabled) {
                backupManager.createBackup(BackupType.AUTO)
            }
        }
        return updated
    }

    suspend fun deleteInvoice(invoiceId: Long) {
        // Invoice number in AppSettings.nextInvoiceNumber is never decremented or reused
        invoiceDao.deleteInvoiceById(invoiceId)
    }

    // --- Consolidated Invoices ---

    suspend fun previewConsolidatedInvoiceResult(
        customerId: Long,
        startDate: JalaliDate,
        endDate: JalaliDate
    ): Result<ConsolidatedPreviewData?> = runCatching {
        val startEpoch = startDate.toEpochDay()
        val endEpoch = endDate.toEpochDay()
        if (endEpoch < startEpoch) return@runCatching null

        val sourceInvoices = invoiceDao.getCustomerInvoicesInRange(
            customerId = customerId,
            startEpochDay = startEpoch,
            endEpochDay = endEpoch
        )
        if (sourceInvoices.isEmpty()) return@runCatching null

        val allItems = sourceInvoices.flatMap { inv ->
            inv.items.map { item ->
                PriceCalculator.AggregatableItem(
                    productId = item.productId,
                    productName = item.productNameSnapshot,
                    unit = item.unit,
                    quantity = item.quantity,
                    unitPrice = item.unitPrice
                )
            }
        }
        val aggregated = PriceCalculator.aggregateItems(allItems)
        val total = PriceCalculator.sumLineTotals(aggregated.map { it.lineTotal })
        ConsolidatedPreviewData(
            sourceInvoices = sourceInvoices,
            aggregatedLines = aggregated,
            totalAmount = total
        )
    }

    suspend fun previewConsolidatedInvoice(
        customerId: Long,
        startDate: JalaliDate,
        endDate: JalaliDate
    ): ConsolidatedPreviewData? = previewConsolidatedInvoiceResult(customerId, startDate, endDate).getOrThrow()

    suspend fun saveConsolidatedInvoice(
        customer: CustomerEntity,
        startDate: JalaliDate,
        endDate: JalaliDate,
        printableNotes: String
    ): Result<ConsolidatedInvoiceWithItems> {
        val previewRes = previewConsolidatedInvoiceResult(customer.id, startDate, endDate)
        val preview = previewRes.getOrElse { err ->
            return Result.failure(err)
        } ?: return Result.failure(
            IllegalStateException("در بازه زمانی انتخاب‌شده فاکتوری برای این مشتری ثبت نشده است.")
        )

        val saved = runCatching {
            database.withTransaction {
                val settings = ensureSettings()
                val assignedNumber = settings.nextConsolidatedNumber
                settingsDao.incrementNextConsolidatedNumber()
                val today = JalaliCalendar.today()

                val entity = ConsolidatedInvoiceEntity(
                    consolidatedNumber = assignedNumber,
                    customerId = customer.id,
                    customerNameSnapshot = customer.name,
                    customerPhoneSnapshot = customer.phone,
                    startEpochDay = startDate.toEpochDay(),
                    endEpochDay = endDate.toEpochDay(),
                    startJalali = startDate.toStandardString(),
                    endJalali = endDate.toStandardString(),
                    issueEpochDay = today.toEpochDay(),
                    issueJalali = today.toStandardString(),
                    sourceInvoiceIds = preview.sourceInvoices.joinToString(",") { it.invoice.id.toString() },
                    sourceInvoiceNumbers = preview.sourceInvoices.joinToString(",") { it.invoice.invoiceNumber.toString() },
                    totalAmount = preview.totalAmount,
                    printableNotes = printableNotes.trim()
                )
                val id = consolidatedDao.insertConsolidated(entity)
                val items = preview.aggregatedLines.mapIndexed { idx, line ->
                    ConsolidatedInvoiceItemEntity(
                        consolidatedInvoiceId = id,
                        productId = line.productId,
                        productNameSnapshot = line.productName,
                        unit = line.unit,
                        quantity = line.quantity,
                        unitPrice = line.unitPrice,
                        lineTotal = line.lineTotal,
                        sortOrder = idx
                    )
                }
                consolidatedDao.insertItems(items)
                ConsolidatedInvoiceWithItems(
                    consolidatedInvoice = entity.copy(id = id),
                    items = items
                )
            }
        }

        if (saved.isSuccess) {
            val autoEnabled = settingsDao.getSettings()?.autoBackupEnabled ?: true
            if (autoEnabled) {
                backupManager.createBackup(BackupType.AUTO)
            }
        }
        return saved
    }

    suspend fun deleteConsolidatedInvoice(id: Long) {
        consolidatedDao.deleteById(id)
    }

    private fun normalizeAndMergeLines(lines: List<InvoiceLineDraft>): List<InvoiceLineDraft> {
        var result = emptyList<InvoiceLineDraft>()
        for (line in lines) {
            result = PriceCalculator.addOrMergeItem(
                currentLines = result,
                productId = line.productId,
                productName = line.productName,
                unit = line.unit,
                quantityToAdd = line.quantity,
                unitPrice = line.unitPrice,
                newKeyProvider = { line.localKey }
            )
        }
        return result
    }

    data class ConsolidatedPreviewData(
        val sourceInvoices: List<InvoiceWithItems>,
        val aggregatedLines: List<PriceCalculator.AggregatedLine>,
        val totalAmount: Long
    )
}
