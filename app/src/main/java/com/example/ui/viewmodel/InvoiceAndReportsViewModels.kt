package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.util.InvoiceLineDraft
import com.example.core.util.JalaliCalendar
import com.example.core.util.JalaliDate
import com.example.core.util.PersianNumberUtils
import com.example.core.util.PriceCalculator
import com.example.core.util.SaleUnit
import com.example.core.util.normalized
import com.example.data.export.InvoiceDocumentRenderer
import com.example.data.export.PrintableInvoiceDocument
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ConsolidatedInvoiceWithItems
import com.example.data.local.CustomerEntity
import com.example.data.local.InvoiceWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ProductWithCategory
import com.example.data.repository.FactorYarRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

// --- Invoice Editor ---

data class InvoiceEditorUiState(
    val editingInvoiceId: Long? = null,
    val editingInvoiceNumber: Int? = null,
    val selectedCustomer: CustomerEntity? = null,
    val date: JalaliDate = JalaliCalendar.today(),
    val lines: List<InvoiceLineDraft> = emptyList(),
    val printableNotes: String = "",
    val internalNotes: String = "",
    val productSearchQuery: String = "",
    val selectedCategoryId: Long? = null,
    val customers: List<CustomerEntity> = emptyList(),
    val activeProducts: List<ProductWithCategory> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val isSaving: Boolean = false,
    val savedInvoice: InvoiceWithItems? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null
) {
    val totalAmountResult: Result<Long>
        get() = runCatching { PriceCalculator.sumLineTotals(lines.map { it.lineTotal }) }

    val totalAmount: Long
        get() = totalAmountResult.getOrDefault(0L)
}

class InvoiceEditorViewModel(
    private val repository: FactorYarRepository,
    val renderer: InvoiceDocumentRenderer
) : ViewModel() {

    private data class DraftState(
        val editingInvoiceId: Long? = null,
        val editingInvoiceNumber: Int? = null,
        val selectedCustomer: CustomerEntity? = null,
        val date: JalaliDate = JalaliCalendar.today(),
        val lines: List<InvoiceLineDraft> = emptyList(),
        val printableNotes: String = "",
        val internalNotes: String = "",
        val productSearchQuery: String = "",
        val selectedCategoryId: Long? = null,
        val isSaving: Boolean = false,
        val savedInvoice: InvoiceWithItems? = null,
        val errorMessage: String? = null,
        val statusMessage: String? = null,
        val loadedForId: Long? = null
    )

    private val draft = MutableStateFlow(DraftState())

    val uiState: StateFlow<InvoiceEditorUiState> = combine(
        draft,
        repository.customers,
        repository.activeProducts,
        repository.categories,
        repository.settings
    ) { d, customers, products, categories, settings ->
        val q = d.productSearchQuery.trim()
        val filteredProducts = products.filter { item ->
            val matchesQuery = q.isEmpty() || item.product.name.contains(q, ignoreCase = true)
            val matchesCat = d.selectedCategoryId == null || item.product.categoryId == d.selectedCategoryId
            matchesQuery && matchesCat
        }
        InvoiceEditorUiState(
            editingInvoiceId = d.editingInvoiceId,
            editingInvoiceNumber = d.editingInvoiceNumber,
            selectedCustomer = d.selectedCustomer,
            date = d.date,
            lines = d.lines,
            printableNotes = d.printableNotes,
            internalNotes = d.internalNotes,
            productSearchQuery = d.productSearchQuery,
            selectedCategoryId = d.selectedCategoryId,
            customers = customers,
            activeProducts = filteredProducts,
            categories = categories,
            settings = settings,
            isSaving = d.isSaving,
            savedInvoice = d.savedInvoice,
            errorMessage = d.errorMessage,
            statusMessage = d.statusMessage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InvoiceEditorUiState())

    fun loadForEditIfNeeded(invoiceId: Long?) {
        if (invoiceId == null || invoiceId <= 0L) {
            if (draft.value.editingInvoiceId != null) {
                resetForNewInvoice()
            }
            return
        }
        if (draft.value.loadedForId == invoiceId) return
        viewModelScope.launch {
            val existing = repository.getInvoiceWithItems(invoiceId) ?: return@launch
            val inv = existing.invoice
            val customer = CustomerEntity(
                id = inv.customerId ?: 0L,
                name = inv.customerNameSnapshot,
                phone = inv.customerPhoneSnapshot
            )
            val loadedLines = existing.items.sortedBy { it.sortOrder }.map { item ->
                InvoiceLineDraft(
                    localKey = UUID.randomUUID().toString(),
                    productId = item.productId,
                    productName = item.productNameSnapshot,
                    unit = item.unit,
                    quantity = item.quantity,
                    unitPrice = item.unitPrice
                )
            }
            draft.value = DraftState(
                editingInvoiceId = inv.id,
                editingInvoiceNumber = inv.invoiceNumber,
                selectedCustomer = customer,
                date = JalaliDate(inv.jalaliYear, inv.jalaliMonth, inv.jalaliDay),
                lines = loadedLines,
                printableNotes = inv.printableNotes,
                internalNotes = inv.internalNotes,
                loadedForId = invoiceId
            )
        }
    }

    fun resetForNewInvoice() {
        draft.value = DraftState()
    }

    fun selectCustomer(customer: CustomerEntity) {
        draft.update { it.copy(selectedCustomer = customer, errorMessage = null) }
    }

    fun createAndSelectCustomer(name: String, phone: String, notes: String) {
        viewModelScope.launch {
            repository.addCustomer(name, phone, notes)
                .onSuccess { created ->
                    draft.update {
                        it.copy(
                            selectedCustomer = created,
                            statusMessage = "مشتری جدید ثبت و انتخاب شد.",
                            errorMessage = null
                        )
                    }
                }
                .onFailure { err ->
                    draft.update { it.copy(errorMessage = err.message) }
                }
        }
    }

    fun setDate(date: JalaliDate) {
        draft.update { it.copy(date = date) }
    }

    fun setProductSearch(query: String) {
        draft.update { it.copy(productSearchQuery = query) }
    }

    fun setSelectedCategory(categoryId: Long?) {
        draft.update { it.copy(selectedCategoryId = categoryId) }
    }

    fun setPrintableNotes(notes: String) {
        draft.update { it.copy(printableNotes = notes) }
    }

    fun setInternalNotes(notes: String) {
        draft.update { it.copy(internalNotes = notes) }
    }

    fun addProductLine(product: ProductEntity, quantity: BigDecimal, unitPrice: Long) {
        draft.update { state ->
            val result = runCatching {
                PriceCalculator.addOrMergeItem(
                    currentLines = state.lines,
                    productId = product.id,
                    productName = product.name,
                    unit = product.unit,
                    quantityToAdd = quantity,
                    unitPrice = unitPrice,
                    newKeyProvider = { UUID.randomUUID().toString() }
                )
            }
            result.fold(
                onSuccess = { updated -> state.copy(lines = updated, errorMessage = null) },
                onFailure = { err ->
                    state.copy(errorMessage = err.message ?: "خطا در محاسبه مبلغ ردیف.")
                }
            )
        }
    }

    fun updateLine(localKey: String, newQuantity: BigDecimal, newUnitPrice: Long) {
        draft.update { state ->
            val result = runCatching {
                if (newQuantity <= BigDecimal.ZERO) {
                    throw IllegalArgumentException("مقدار کالا باید بزرگ‌تر از صفر باشد.")
                }
                if (newUnitPrice < 0L) {
                    throw IllegalArgumentException("قیمت نمی‌تواند منفی باشد.")
                }
                val modified = state.lines.map { line ->
                    if (line.localKey == localKey) {
                        line.copy(quantity = newQuantity.normalized(), unitPrice = newUnitPrice)
                    } else line
                }
                // Re-run merge in case price edit made two rows identical
                var merged = emptyList<InvoiceLineDraft>()
                for (line in modified) {
                    merged = PriceCalculator.addOrMergeItem(
                        currentLines = merged,
                        productId = line.productId,
                        productName = line.productName,
                        unit = line.unit,
                        quantityToAdd = line.quantity,
                        unitPrice = line.unitPrice,
                        newKeyProvider = { line.localKey }
                    )
                }
                merged
            }
            result.fold(
                onSuccess = { merged -> state.copy(lines = merged, errorMessage = null) },
                onFailure = { err ->
                    state.copy(errorMessage = err.message ?: "خطا در ویرایش مبلغ ردیف.")
                }
            )
        }
    }

    fun removeLine(localKey: String) {
        draft.update { state ->
            state.copy(lines = state.lines.filterNot { it.localKey == localKey })
        }
    }

    fun clearMessages() {
        draft.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun buildPreviewDocument(): PrintableInvoiceDocument? {
        val s = uiState.value
        val customer = s.selectedCustomer ?: return null
        val previewNum = s.editingInvoiceNumber ?: s.settings.nextInvoiceNumber
        return PrintableInvoiceDocument(
            isConsolidated = false,
            documentNumber = previewNum,
            dateLabel = s.date.toPersianString(),
            periodLabel = null,
            sourceInvoicesLabel = null,
            customerName = customer.name,
            customerPhone = customer.phone,
            businessName = s.settings.businessName.ifBlank { "مزه‌باز" },
            businessPhone = s.settings.businessPhone,
            showBusinessPhone = s.settings.showPhoneOnInvoice,
            logoPath = s.settings.logoPath,
            rows = s.lines.mapIndexed { idx, line ->
                com.example.data.export.PrintableInvoiceRow(
                    rowNumber = idx + 1,
                    productName = line.productName,
                    quantity = line.quantity,
                    unit = line.unit,
                    unitPrice = line.unitPrice,
                    lineTotal = line.lineTotal
                )
            },
            totalAmount = s.totalAmount,
            printableNotes = s.printableNotes.trim()
        )
    }

    fun saveInvoice() {
        val current = draft.value
        if (current.isSaving) return
        val customer = current.selectedCustomer
        if (customer == null) {
            draft.update { it.copy(errorMessage = "ابتدا مشتری را انتخاب یا ثبت کنید.") }
            return
        }
        if (current.lines.isEmpty()) {
            draft.update { it.copy(errorMessage = "حداقل یک محصول به فاکتور اضافه کنید.") }
            return
        }

        draft.update { it.copy(isSaving = true, errorMessage = null) }
        viewModelScope.launch {
            val res = if (current.editingInvoiceId != null) {
                repository.updateExistingInvoice(
                    invoiceId = current.editingInvoiceId,
                    customer = customer,
                    date = current.date,
                    lines = current.lines,
                    printableNotes = current.printableNotes,
                    internalNotes = current.internalNotes
                )
            } else {
                repository.saveNewInvoice(
                    customer = customer,
                    date = current.date,
                    lines = current.lines,
                    printableNotes = current.printableNotes,
                    internalNotes = current.internalNotes
                )
            }

            res.onSuccess { saved ->
                draft.update {
                    it.copy(
                        isSaving = false,
                        savedInvoice = saved,
                        statusMessage = "فاکتور با موفقیت ثبت شد."
                    )
                }
            }.onFailure { err ->
                draft.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = err.message ?: "خطا در ثبت فاکتور."
                    )
                }
            }
        }
    }

    fun exportAndShare(context: Context, doc: PrintableInvoiceDocument, asPdf: Boolean, shareAfter: Boolean) {
        viewModelScope.launch {
            val res = if (asPdf) renderer.exportPdf(doc) else renderer.exportPng(doc)
            res.onSuccess { file ->
                if (shareAfter) {
                    val mime = if (asPdf) "application/pdf" else "image/png"
                    renderer.shareFile(file, mime, "اشتراک‌گذاری فاکتور")
                } else {
                    val label = if (asPdf) "PDF" else "PNG"
                    draft.update { it.copy(statusMessage = "فایل $label با نام ${file.name} ذخیره شد.") }
                }
            }.onFailure { err ->
                draft.update { it.copy(errorMessage = err.message ?: "خطا در ایجاد خروجی.") }
            }
        }
    }

    fun printDocument(activityContext: Context, doc: PrintableInvoiceDocument) {
        renderer.printDocument(activityContext, doc)
    }
}

// --- Invoice History ---

data class InvoiceHistoryUiState(
    val invoices: List<InvoiceWithItems> = emptyList(),
    val searchQuery: String = "",
    val startDate: JalaliDate? = null,
    val endDate: JalaliDate? = null,
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val message: String? = null
)

class InvoiceHistoryViewModel(
    private val repository: FactorYarRepository,
    val renderer: InvoiceDocumentRenderer
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val startDate = MutableStateFlow<JalaliDate?>(null)
    private val endDate = MutableStateFlow<JalaliDate?>(null)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<InvoiceHistoryUiState> = combine(
        repository.invoices,
        searchQuery,
        startDate,
        endDate,
        repository.settings,
        message
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val all = values[0] as List<InvoiceWithItems>
        val query = values[1] as String
        val start = values[2] as JalaliDate?
        val end = values[3] as JalaliDate?
        val settings = values[4] as AppSettingsEntity
        val msg = values[5] as String?

        val q = com.example.core.util.PersianNumberUtils.toEnglishDigits(query).trim()
        val startEpoch = start?.toEpochDay()
        val endEpoch = end?.toEpochDay()

        val filtered = all.filter { item ->
            val inv = item.invoice
            val matchesQuery = q.isEmpty() ||
                inv.invoiceNumber.toString().contains(q) ||
                inv.customerNameSnapshot.contains(query.trim(), ignoreCase = true)
            val matchesStart = startEpoch == null || inv.epochDay >= startEpoch
            val matchesEnd = endEpoch == null || inv.epochDay <= endEpoch
            matchesQuery && matchesStart && matchesEnd
        }

        InvoiceHistoryUiState(
            invoices = filtered,
            searchQuery = query,
            startDate = start,
            endDate = end,
            settings = settings,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), InvoiceHistoryUiState())

    fun setSearchQuery(q: String) { searchQuery.value = q }
    fun setStartDate(date: JalaliDate?) { startDate.value = date }
    fun setEndDate(date: JalaliDate?) { endDate.value = date }
    fun clearDateFilter() { startDate.value = null; endDate.value = null }
    fun clearMessage() { message.value = null }

    fun deleteInvoice(invoiceId: Long) {
        viewModelScope.launch {
            repository.deleteInvoice(invoiceId)
            message.value = "فاکتور حذف شد (شماره فاکتور مجدداً استفاده نخواهد شد)."
        }
    }

    fun exportAndShare(doc: PrintableInvoiceDocument, asPdf: Boolean, shareAfter: Boolean) {
        viewModelScope.launch {
            val res = if (asPdf) renderer.exportPdf(doc) else renderer.exportPng(doc)
            res.onSuccess { file ->
                if (shareAfter) {
                    val mime = if (asPdf) "application/pdf" else "image/png"
                    renderer.shareFile(file, mime, "اشتراک‌گذاری فاکتور")
                } else {
                    val label = if (asPdf) "PDF" else "PNG"
                    message.value = "فایل $label با نام ${file.name} ذخیره شد."
                }
            }.onFailure { err ->
                message.value = err.message ?: "خطا در ایجاد خروجی."
            }
        }
    }
}

// --- Consolidated Invoices ---

data class ConsolidatedUiState(
    val customers: List<CustomerEntity> = emptyList(),
    val selectedCustomer: CustomerEntity? = null,
    val startDate: JalaliDate = JalaliCalendar.epochDayToJalali(JalaliCalendar.startOfCurrentMonthEpochDay()),
    val endDate: JalaliDate = JalaliCalendar.today(),
    val printableNotes: String = "",
    val previewData: FactorYarRepository.ConsolidatedPreviewData? = null,
    val savedConsolidatedList: List<ConsolidatedInvoiceWithItems> = emptyList(),
    val lastSavedConsolidated: ConsolidatedInvoiceWithItems? = null,
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val isLoading: Boolean = false,
    val message: String? = null
)

class ConsolidatedViewModel(
    private val repository: FactorYarRepository,
    val renderer: InvoiceDocumentRenderer
) : ViewModel() {

    private data class FormState(
        val selectedCustomer: CustomerEntity? = null,
        val startDate: JalaliDate = JalaliCalendar.epochDayToJalali(JalaliCalendar.startOfCurrentMonthEpochDay()),
        val endDate: JalaliDate = JalaliCalendar.today(),
        val printableNotes: String = "",
        val previewData: FactorYarRepository.ConsolidatedPreviewData? = null,
        val lastSavedConsolidated: ConsolidatedInvoiceWithItems? = null,
        val isLoading: Boolean = false,
        val message: String? = null,
        val preselectedCustomerId: Long? = null
    )

    private val form = MutableStateFlow(FormState())

    val uiState: StateFlow<ConsolidatedUiState> = combine(
        form,
        repository.customers,
        repository.consolidatedInvoices,
        repository.settings
    ) { f, customers, savedList, settings ->
        ConsolidatedUiState(
            customers = customers,
            selectedCustomer = f.selectedCustomer,
            startDate = f.startDate,
            endDate = f.endDate,
            printableNotes = f.printableNotes,
            previewData = f.previewData,
            savedConsolidatedList = savedList,
            lastSavedConsolidated = f.lastSavedConsolidated,
            settings = settings,
            isLoading = f.isLoading,
            message = f.message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ConsolidatedUiState())

    fun preselectCustomerIfNeeded(customerId: Long?) {
        if (customerId == null || customerId <= 0L) return
        if (form.value.preselectedCustomerId == customerId) return
        viewModelScope.launch {
            val found = uiState.value.customers.firstOrNull { it.id == customerId }
            if (found != null) {
                form.update { it.copy(selectedCustomer = found, preselectedCustomerId = customerId) }
                refreshPreview()
            }
        }
    }

    fun selectCustomer(customer: CustomerEntity) {
        form.update { it.copy(selectedCustomer = customer, previewData = null, lastSavedConsolidated = null) }
        refreshPreview()
    }

    fun setStartDate(date: JalaliDate) {
        form.update { it.copy(startDate = date, previewData = null, lastSavedConsolidated = null) }
        refreshPreview()
    }

    fun setEndDate(date: JalaliDate) {
        form.update { it.copy(endDate = date, previewData = null, lastSavedConsolidated = null) }
        refreshPreview()
    }

    fun setPrintableNotes(notes: String) {
        form.update { it.copy(printableNotes = notes) }
    }

    fun clearMessage() {
        form.update { it.copy(message = null) }
    }

    fun clearLastSaved() {
        form.update { it.copy(lastSavedConsolidated = null) }
    }

    fun refreshPreview() {
        val f = form.value
        val customer = f.selectedCustomer ?: return
        viewModelScope.launch {
            form.update { it.copy(isLoading = true) }
            repository.previewConsolidatedInvoiceResult(customer.id, f.startDate, f.endDate)
                .onSuccess { preview ->
                    form.update { it.copy(isLoading = false, previewData = preview) }
                }
                .onFailure { err ->
                    form.update {
                        it.copy(
                            isLoading = false,
                            previewData = null,
                            message = err.message ?: "خطا در محاسبه فاکتور تجمیعی."
                        )
                    }
                }
        }
    }

    fun buildPreviewDocument(): PrintableInvoiceDocument? {
        val s = uiState.value
        val customer = s.selectedCustomer ?: return null
        val preview = s.previewData ?: return null
        val sourceNums = preview.sourceInvoices
            .joinToString("، ") { com.example.core.util.PersianNumberUtils.formatInvoiceNumber(it.invoice.invoiceNumber) }
        return PrintableInvoiceDocument(
            isConsolidated = true,
            documentNumber = s.settings.nextConsolidatedNumber,
            dateLabel = JalaliCalendar.today().toPersianString(),
            periodLabel = "از ${s.startDate.toPersianString()} تا ${s.endDate.toPersianString()}",
            sourceInvoicesLabel = "فاکتورهای مبنا: $sourceNums",
            customerName = customer.name,
            customerPhone = customer.phone,
            businessName = s.settings.businessName.ifBlank { "مزه‌باز" },
            businessPhone = s.settings.businessPhone,
            showBusinessPhone = s.settings.showPhoneOnInvoice,
            logoPath = s.settings.logoPath,
            rows = preview.aggregatedLines.mapIndexed { idx, line ->
                com.example.data.export.PrintableInvoiceRow(
                    rowNumber = idx + 1,
                    productName = line.productName,
                    quantity = line.quantity,
                    unit = line.unit,
                    unitPrice = line.unitPrice,
                    lineTotal = line.lineTotal
                )
            },
            totalAmount = preview.totalAmount,
            printableNotes = s.printableNotes.trim()
        )
    }

    fun saveConsolidatedInvoice() {
        val f = form.value
        val customer = f.selectedCustomer
        if (customer == null) {
            form.update { it.copy(message = "ابتدا مشتری را انتخاب کنید.") }
            return
        }
        viewModelScope.launch {
            form.update { it.copy(isLoading = true) }
            repository.saveConsolidatedInvoice(customer, f.startDate, f.endDate, f.printableNotes)
                .onSuccess { saved ->
                    form.update {
                        it.copy(
                            isLoading = false,
                            lastSavedConsolidated = saved,
                            message = "فاکتور تجمیعی با موفقیت ثبت شد (فاکتورهای مبنا بدون تغییر حفظ شدند)."
                        )
                    }
                }
                .onFailure { err ->
                    form.update { it.copy(isLoading = false, message = err.message ?: "خطا در ثبت فاکتور تجمیعی.") }
                }
        }
    }

    fun deleteConsolidated(id: Long) {
        viewModelScope.launch {
            repository.deleteConsolidatedInvoice(id)
            form.update { it.copy(message = "سند تجمیعی حذف شد.") }
        }
    }

    fun exportAndShare(doc: PrintableInvoiceDocument, asPdf: Boolean, shareAfter: Boolean) {
        viewModelScope.launch {
            val res = if (asPdf) renderer.exportPdf(doc) else renderer.exportPng(doc)
            res.onSuccess { file ->
                if (shareAfter) {
                    val mime = if (asPdf) "application/pdf" else "image/png"
                    renderer.shareFile(file, mime, "اشتراک‌گذاری فاکتور تجمیعی")
                } else {
                    val label = if (asPdf) "PDF" else "PNG"
                    form.update { it.copy(message = "فایل $label با نام ${file.name} ذخیره شد.") }
                }
            }.onFailure { err ->
                form.update { it.copy(message = err.message ?: "خطا در ایجاد خروجی.") }
            }
        }
    }
}

// --- Reports ---

enum class ReportPeriodPreset(val label: String) {
    TODAY("امروز"),
    THIS_WEEK("این هفته"),
    THIS_MONTH("این ماه"),
    ALL("همه"),
    CUSTOM("بازه دلخواه")
}

data class CustomerSalesStat(
    val customerName: String,
    val invoiceCount: Int,
    val totalAmount: Long
)

data class ProductSalesStat(
    val productName: String,
    val unit: SaleUnit,
    val totalQuantity: BigDecimal,
    val totalAmount: Long
)

data class ReportsUiState(
    val preset: ReportPeriodPreset = ReportPeriodPreset.THIS_MONTH,
    val startDate: JalaliDate = JalaliCalendar.epochDayToJalali(JalaliCalendar.startOfCurrentMonthEpochDay()),
    val endDate: JalaliDate = JalaliCalendar.today(),
    val dailySales: Long = 0L,
    val weeklySales: Long = 0L,
    val monthlySales: Long = 0L,
    val rangeSales: Long = 0L,
    val rangeInvoiceCount: Int = 0,
    val customerStats: List<CustomerSalesStat> = emptyList(),
    val topProductsByAmount: List<ProductSalesStat> = emptyList(),
    val topProductsByQuantity: List<ProductSalesStat> = emptyList(),
    val totalKgSold: BigDecimal = BigDecimal.ZERO,
    val totalGramsSold: BigDecimal = BigDecimal.ZERO,
    val totalPiecesSold: BigDecimal = BigDecimal.ZERO,
    val compactNumbers: Boolean = false,
    val overflowWarning: String? = null
)

class ReportsViewModel(repository: FactorYarRepository) : ViewModel() {

    private val preset = MutableStateFlow(ReportPeriodPreset.THIS_MONTH)
    private val customStart = MutableStateFlow(JalaliCalendar.epochDayToJalali(JalaliCalendar.startOfCurrentMonthEpochDay()))
    private val customEnd = MutableStateFlow(JalaliCalendar.today())

    val uiState: StateFlow<ReportsUiState> = combine(
        repository.invoices,
        repository.settings,
        preset,
        customStart,
        customEnd
    ) { invoices, settings, p, cStart, cEnd ->
        val today = JalaliCalendar.today()
        val todayEpoch = today.toEpochDay()
        val weekStartEpoch = JalaliCalendar.startOfCurrentWeekEpochDay(today)
        val monthStartEpoch = JalaliCalendar.startOfCurrentMonthEpochDay(today)

        var overflowMsg: String? = null
        fun safeTotal(amounts: Iterable<Long>): Long {
            return runCatching { PersianNumberUtils.safeSum(amounts) }
                .onFailure { overflowMsg = it.message ?: "خطای سرریز در جمع مبالغ گزارش." }
                .getOrDefault(0L)
        }

        val dailySales = safeTotal(invoices.filter { it.invoice.epochDay == todayEpoch }.map { it.invoice.totalAmount })
        val weeklySales = safeTotal(invoices.filter { it.invoice.epochDay in weekStartEpoch..todayEpoch }.map { it.invoice.totalAmount })
        val monthlySales = safeTotal(invoices.filter { it.invoice.epochDay in monthStartEpoch..todayEpoch }.map { it.invoice.totalAmount })

        val (activeStart, activeEnd) = when (p) {
            ReportPeriodPreset.TODAY -> today to today
            ReportPeriodPreset.THIS_WEEK -> JalaliCalendar.epochDayToJalali(weekStartEpoch) to today
            ReportPeriodPreset.THIS_MONTH -> JalaliCalendar.epochDayToJalali(monthStartEpoch) to today
            ReportPeriodPreset.ALL -> {
                val minEpoch = invoices.minOfOrNull { it.invoice.epochDay } ?: todayEpoch
                val maxEpoch = invoices.maxOfOrNull { it.invoice.epochDay } ?: todayEpoch
                JalaliCalendar.epochDayToJalali(minEpoch) to JalaliCalendar.epochDayToJalali(maxEpoch)
            }
            ReportPeriodPreset.CUSTOM -> cStart to cEnd
        }
        val sEpoch = activeStart.toEpochDay()
        val eEpoch = activeEnd.toEpochDay()

        val filtered = invoices.filter { it.invoice.epochDay in sEpoch..eEpoch }

        val customerStats = filtered
            .groupBy { it.invoice.customerNameSnapshot }
            .map { (name, list) ->
                CustomerSalesStat(
                    customerName = name,
                    invoiceCount = list.size,
                    totalAmount = safeTotal(list.map { it.invoice.totalAmount })
                )
            }
            .sortedByDescending { it.totalAmount }

        data class ProdKey(val name: String, val unit: SaleUnit)
        val prodMap = linkedMapOf<ProdKey, Pair<BigDecimal, Long>>()
        var totalKg = BigDecimal.ZERO
        var totalGram = BigDecimal.ZERO
        var totalPiece = BigDecimal.ZERO

        for (inv in filtered) {
            for (item in inv.items) {
                val key = ProdKey(item.productNameSnapshot, item.unit)
                val qtyBd = item.quantity.normalized()
                val prev = prodMap[key] ?: (BigDecimal.ZERO to 0L)
                val nextAmount = runCatching { PersianNumberUtils.safeAdd(prev.second, item.lineTotal) }
                    .onFailure { overflowMsg = it.message ?: "خطای سرریز در جمع مبالغ محصول." }
                    .getOrDefault(prev.second)
                prodMap[key] = prev.first.add(qtyBd).normalized() to nextAmount

                when (item.unit) {
                    SaleUnit.KILOGRAM -> totalKg = totalKg.add(qtyBd)
                    SaleUnit.GRAM -> totalGram = totalGram.add(qtyBd)
                    SaleUnit.PIECE -> totalPiece = totalPiece.add(qtyBd)
                }
            }
        }

        val prodStats = prodMap.entries.map { (k, v) ->
            ProductSalesStat(
                productName = k.name,
                unit = k.unit,
                totalQuantity = v.first.normalized(),
                totalAmount = v.second
            )
        }

        val thousand = BigDecimal.valueOf(1000L)
        ReportsUiState(
            preset = p,
            startDate = activeStart,
            endDate = activeEnd,
            dailySales = dailySales,
            weeklySales = weeklySales,
            monthlySales = monthlySales,
            rangeSales = safeTotal(filtered.map { it.invoice.totalAmount }),
            rangeInvoiceCount = filtered.size,
            customerStats = customerStats,
            topProductsByAmount = prodStats.sortedByDescending { it.totalAmount },
            topProductsByQuantity = prodStats.sortedByDescending { stat ->
                when (stat.unit) {
                    SaleUnit.GRAM -> stat.totalQuantity.divide(thousand, 9, RoundingMode.HALF_UP)
                    else -> stat.totalQuantity
                }
            },
            totalKgSold = totalKg.normalized(),
            totalGramsSold = totalGram.normalized(),
            totalPiecesSold = totalPiece.normalized(),
            compactNumbers = settings.compactNumbersInCards,
            overflowWarning = overflowMsg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReportsUiState())

    fun selectPreset(p: ReportPeriodPreset) { preset.value = p }
    fun setCustomStart(d: JalaliDate) { customStart.value = d; preset.value = ReportPeriodPreset.CUSTOM }
    fun setCustomEnd(d: JalaliDate) { customEnd.value = d; preset.value = ReportPeriodPreset.CUSTOM }
}
