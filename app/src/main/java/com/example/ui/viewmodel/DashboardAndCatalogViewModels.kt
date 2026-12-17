package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.util.JalaliCalendar
import com.example.core.util.PersianNumberUtils
import com.example.core.util.SaleUnit
import com.example.data.backup.RestoreSummary
import com.example.data.export.BrandLogoManager
import com.example.data.export.InvoiceDocumentRenderer
import com.example.data.local.AppSettingsEntity
import com.example.data.local.BackupHistoryEntity
import com.example.data.local.BackupType
import com.example.data.local.CategoryEntity
import com.example.data.local.CustomerEntity
import com.example.data.local.InvoiceWithItems
import com.example.data.local.ProductEntity
import com.example.data.local.ProductWithCategory
import com.example.data.repository.FactorYarRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FactorYarViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when (modelClass) {
            HomeViewModel::class.java -> HomeViewModel(container.repository) as T
            ProductsViewModel::class.java -> ProductsViewModel(container.repository) as T
            CustomersViewModel::class.java -> CustomersViewModel(container.repository) as T
            InvoiceEditorViewModel::class.java -> InvoiceEditorViewModel(container.repository, container.documentRenderer) as T
            InvoiceHistoryViewModel::class.java -> InvoiceHistoryViewModel(container.repository, container.documentRenderer) as T
            ConsolidatedViewModel::class.java -> ConsolidatedViewModel(container.repository, container.documentRenderer) as T
            ReportsViewModel::class.java -> ReportsViewModel(container.repository) as T
            SettingsViewModel::class.java -> SettingsViewModel(container.repository, container.brandLogoManager) as T
            else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
        }
    }
}

data class HomeUiState(
    val businessName: String = "مزه‌باز",
    val todayJalali: String = JalaliCalendar.today().toFullPersianString(),
    val todaySales: Long = 0L,
    val todayInvoiceCount: Int = 0,
    val totalInvoicesCount: Int = 0,
    val compactNumbers: Boolean = false,
    val salesOverflowWarning: String? = null
)

class HomeViewModel(repository: FactorYarRepository) : ViewModel() {
    val uiState: StateFlow<HomeUiState> = combine(
        repository.settings,
        repository.invoices
    ) { settings, invoices ->
        val today = JalaliCalendar.today()
        val todayEpoch = today.toEpochDay()
        val todayInvoices = invoices.filter { it.invoice.epochDay == todayEpoch }
        val todaySalesRes = runCatching {
            PersianNumberUtils.safeSum(todayInvoices.map { it.invoice.totalAmount })
        }
        HomeUiState(
            businessName = settings.businessName.ifBlank { "مزه‌باز" },
            todayJalali = today.toFullPersianString(),
            todaySales = todaySalesRes.getOrDefault(0L),
            todayInvoiceCount = todayInvoices.size,
            totalInvoicesCount = invoices.size,
            compactNumbers = settings.compactNumbersInCards,
            salesOverflowWarning = todaySalesRes.exceptionOrNull()?.message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())
}

enum class ProductStatusFilter(val label: String) {
    ALL("همه"),
    ACTIVE("فعال"),
    INACTIVE("غیرفعال")
}

data class ProductsUiState(
    val products: List<ProductWithCategory> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val searchQuery: String = "",
    val selectedCategoryId: Long? = null,
    val statusFilter: ProductStatusFilter = ProductStatusFilter.ALL,
    val message: String? = null
)

class ProductsViewModel(private val repository: FactorYarRepository) : ViewModel() {
    private val searchQuery = MutableStateFlow("")
    private val selectedCategoryId = MutableStateFlow<Long?>(null)
    private val statusFilter = MutableStateFlow(ProductStatusFilter.ALL)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProductsUiState> = combine(
        repository.allProducts,
        repository.categories,
        searchQuery,
        selectedCategoryId,
        statusFilter,
        message
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val all = values[0] as List<ProductWithCategory>
        @Suppress("UNCHECKED_CAST")
        val cats = values[1] as List<CategoryEntity>
        val query = values[2] as String
        val catId = values[3] as Long?
        val status = values[4] as ProductStatusFilter
        val msg = values[5] as String?

        val filtered = all.filter { item ->
            val matchesQuery = query.isBlank() || item.product.name.contains(query.trim(), ignoreCase = true)
            val matchesCat = catId == null || item.product.categoryId == catId
            val matchesStatus = when (status) {
                ProductStatusFilter.ALL -> true
                ProductStatusFilter.ACTIVE -> item.product.isActive
                ProductStatusFilter.INACTIVE -> !item.product.isActive
            }
            matchesQuery && matchesCat && matchesStatus
        }

        ProductsUiState(
            products = filtered,
            categories = cats,
            searchQuery = query,
            selectedCategoryId = catId,
            statusFilter = status,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProductsUiState())

    fun setSearchQuery(q: String) { searchQuery.value = q }
    fun setSelectedCategory(id: Long?) { selectedCategoryId.value = id }
    fun setStatusFilter(filter: ProductStatusFilter) { statusFilter.value = filter }
    fun clearMessage() { message.value = null }

    fun saveProduct(
        editing: ProductEntity?,
        name: String,
        categoryId: Long?,
        unit: SaleUnit,
        defaultPrice: Long,
        isActive: Boolean
    ) {
        viewModelScope.launch {
            val res = if (editing == null) {
                repository.addProduct(name, categoryId, unit, defaultPrice, isActive)
            } else {
                repository.updateProduct(editing, name, categoryId, unit, defaultPrice, isActive)
            }
            res.onSuccess {
                message.value = if (editing == null) "محصول با موفقیت ثبت شد." else "تغییرات محصول ذخیره شد."
            }.onFailure {
                message.value = it.message ?: "خطا در ذخیره محصول."
            }
        }
    }

    fun toggleProductActive(product: ProductEntity) {
        viewModelScope.launch {
            repository.setProductActive(product.id, !product.isActive)
        }
    }

    fun deleteProduct(product: ProductEntity) {
        viewModelScope.launch {
            repository.deleteProduct(product.id)
            message.value = "محصول حذف شد (سوابق فاکتورهای قبلی حفظ می‌شوند)."
        }
    }

    fun addCategory(name: String) {
        viewModelScope.launch {
            repository.addCategory(name)
                .onSuccess { message.value = "دسته‌بندی اضافه شد." }
                .onFailure { message.value = it.message }
        }
    }

    fun updateCategory(category: CategoryEntity, newName: String) {
        viewModelScope.launch {
            repository.updateCategory(category, newName)
                .onSuccess { message.value = "دسته‌بندی ویرایش شد." }
                .onFailure { message.value = it.message }
        }
    }

    fun deleteCategory(category: CategoryEntity) {
        viewModelScope.launch {
            repository.deleteCategory(category)
                .onSuccess { message.value = "دسته‌بندی حذف شد." }
                .onFailure { message.value = it.message }
        }
    }
}

data class CustomerSummary(
    val customer: CustomerEntity,
    val totalPurchases: Long,
    val invoiceCount: Int
)

data class CustomersUiState(
    val customers: List<CustomerSummary> = emptyList(),
    val allInvoices: List<InvoiceWithItems> = emptyList(),
    val searchQuery: String = "",
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val message: String? = null
)

class CustomersViewModel(private val repository: FactorYarRepository) : ViewModel() {
    private val searchQuery = MutableStateFlow("")
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CustomersUiState> = combine(
        repository.customers,
        repository.invoices,
        searchQuery,
        repository.settings,
        message
    ) { customers, invoices, query, settings, msg ->
        val q = query.trim()
        val summaries = customers
            .filter {
                q.isEmpty() ||
                    it.name.contains(q, ignoreCase = true) ||
                    it.phone.contains(q, ignoreCase = true)
            }
            .map { c ->
                val cInvoices = invoices.filter { it.invoice.customerId == c.id }
                val totalPurchases = runCatching {
                    PersianNumberUtils.safeSum(cInvoices.map { it.invoice.totalAmount })
                }.getOrDefault(Long.MAX_VALUE)
                CustomerSummary(
                    customer = c,
                    totalPurchases = totalPurchases,
                    invoiceCount = cInvoices.size
                )
            }

        CustomersUiState(
            customers = summaries,
            allInvoices = invoices,
            searchQuery = query,
            settings = settings,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CustomersUiState())

    fun setSearchQuery(q: String) { searchQuery.value = q }
    fun clearMessage() { message.value = null }

    fun saveCustomer(editing: CustomerEntity?, name: String, phone: String, notes: String) {
        viewModelScope.launch {
            val res = if (editing == null) {
                repository.addCustomer(name, phone, notes)
            } else {
                repository.updateCustomer(editing, name, phone, notes)
            }
            res.onSuccess {
                message.value = if (editing == null) "مشتری ثبت شد." else "اطلاعات مشتری به‌روزرسانی شد."
            }.onFailure {
                message.value = it.message ?: "خطا در ذخیره مشتری."
            }
        }
    }

    fun deleteCustomer(customer: CustomerEntity) {
        viewModelScope.launch {
            repository.deleteCustomer(customer.id)
            message.value = "مشتری حذف شد (سوابق فاکتورهای قبلی حفظ می‌شوند)."
        }
    }
}

data class SettingsUiState(
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val backupHistory: List<BackupHistoryEntity> = emptyList(),
    val isBusy: Boolean = false,
    val message: String? = null,
    val restoreSummary: RestoreSummary? = null
)

class SettingsViewModel(
    private val repository: FactorYarRepository,
    private val brandLogoManager: BrandLogoManager
) : ViewModel() {

    private val isBusy = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val restoreSummary = MutableStateFlow<RestoreSummary?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        repository.settings,
        repository.backupHistory,
        isBusy,
        message,
        restoreSummary
    ) { settings, history, busy, msg, summary ->
        SettingsUiState(
            settings = settings,
            backupHistory = history,
            isBusy = busy,
            message = msg,
            restoreSummary = summary
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun clearMessage() { message.value = null }
    fun clearRestoreSummary() { restoreSummary.value = null }

    fun saveBusinessInfo(name: String, phone: String) {
        val cleanName = name.trim().ifBlank { "مزه‌باز" }
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(businessName = cleanName, businessPhone = phone.trim())
            }
            message.value = "مشخصات کسب‌وکار ذخیره شد."
        }
    }

    fun updateDisplaySettings(autoBackup: Boolean, showPhone: Boolean, compactNumbers: Boolean) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    autoBackupEnabled = autoBackup,
                    showPhoneOnInvoice = showPhone,
                    compactNumbersInCards = compactNumbers
                )
            }
        }
    }

    fun setLogoFromUri(uri: Uri) {
        viewModelScope.launch {
            isBusy.value = true
            brandLogoManager.saveLogoFromUri(uri)
                .onSuccess { path ->
                    repository.updateSettings { it.copy(logoPath = path) }
                    message.value = "لوگوی کسب‌وکار ذخیره شد."
                }
                .onFailure {
                    message.value = it.message ?: "خطا در ذخیره لوگو."
                }
            isBusy.value = false
        }
    }

    fun removeLogo() {
        viewModelScope.launch {
            brandLogoManager.deleteLogo()
            repository.updateSettings { it.copy(logoPath = null) }
            message.value = "لوگو حذف شد."
        }
    }

    fun createManualBackup() {
        viewModelScope.launch {
            isBusy.value = true
            repository.backupManager.createBackup(BackupType.MANUAL)
                .onSuccess { entry ->
                    message.value = "نسخه پشتیبان با نام ${entry.fileName} ایجاد شد."
                }
                .onFailure {
                    message.value = it.message ?: "خطا در تهیه نسخه پشتیبان."
                }
            isBusy.value = false
        }
    }

    suspend fun getBackupJsonForExport(): Result<String> {
        return repository.backupManager.exportBackupJsonString()
    }

    fun restoreFromBackupFile(path: String) {
        viewModelScope.launch {
            isBusy.value = true
            repository.backupManager.restoreFromFile(java.io.File(path))
                .onSuccess { summary ->
                    restoreSummary.value = summary
                    message.value = "اطلاعات با موفقیت بازیابی شد."
                }
                .onFailure {
                    message.value = it.message ?: "بازیابی ناموفق بود."
                }
            isBusy.value = false
        }
    }

    fun restoreFromJsonString(json: String) {
        viewModelScope.launch {
            isBusy.value = true
            repository.backupManager.restoreFromJsonString(json)
                .onSuccess { summary ->
                    restoreSummary.value = summary
                    message.value = "اطلاعات با موفقیت از فایل انتخابی بازیابی شد."
                }
                .onFailure {
                    message.value = it.message ?: "فایل پشتیبان معتبر نیست."
                }
            isBusy.value = false
        }
    }
}
