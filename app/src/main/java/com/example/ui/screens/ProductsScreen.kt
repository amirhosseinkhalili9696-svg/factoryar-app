package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.util.PersianNumberUtils
import com.example.core.util.SaleUnit
import com.example.data.local.CategoryEntity
import com.example.data.local.ProductEntity
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FactorYarTopBar
import com.example.ui.viewmodel.ProductStatusFilter
import com.example.ui.viewmodel.ProductsViewModel

@Composable
fun ProductsScreen(
    viewModel: ProductsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showProductDialog by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var deletingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var showCategoriesDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            FactorYarTopBar(
                title = "مدیریت محصولات",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { showCategoriesDialog = true },
                        modifier = Modifier.testTag("manage_categories_button")
                    ) {
                        Icon(Icons.Default.Category, contentDescription = "مدیریت دسته‌بندی‌ها")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingProduct = null
                    showProductDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_product_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "افزودن محصول")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                // Search Bar
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("جست‌وجوی نام محصول...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("product_search_input")
                )

                // Status Filter Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProductStatusFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = state.statusFilter == filter,
                            onClick = { viewModel.setStatusFilter(filter) },
                            label = { Text(filter.label) }
                        )
                    }
                    if (state.categories.isNotEmpty()) {
                        Spacer(Modifier.width(4.dp))
                        FilterChip(
                            selected = state.selectedCategoryId == null,
                            onClick = { viewModel.setSelectedCategory(null) },
                            label = { Text("همه دسته‌ها") }
                        )
                        state.categories.forEach { cat ->
                            FilterChip(
                                selected = state.selectedCategoryId == cat.id,
                                onClick = { viewModel.setSelectedCategory(cat.id) },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (state.products.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Default.Inventory2,
                        title = "هنوز محصولی ثبت نشده است",
                        subtitle = "با دکمه + محصولات خود را همراه با واحد فروش و قیمت پیش‌فرض اضافه کنید.",
                        actionLabel = "افزودن اولین محصول",
                        onAction = {
                            editingProduct = null
                            showProductDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.products, key = { it.product.id }) { item ->
                            val product = item.product
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = product.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (product.isActive) MaterialTheme.colorScheme.onSurface
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (product.isActive) MaterialTheme.colorScheme.tertiaryContainer
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            ) {
                                                Text(
                                                    text = if (product.isActive) "فعال" else "غیرفعال",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (product.isActive) MaterialTheme.colorScheme.onTertiaryContainer
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        val catName = item.category?.name ?: "بدون دسته‌بندی"
                                        val unitNote = if (product.unit == SaleUnit.GRAM) "بر اساس هر کیلوگرم" else "هر ${product.unit.persianLabel}"
                                        Text(
                                            text = "$catName • واحد: ${product.unit.persianLabel}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${PersianNumberUtils.formatRial(product.defaultPrice)} ($unitNote)",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Switch(
                                        checked = product.isActive,
                                        onCheckedChange = { viewModel.toggleProductActive(product) }
                                    )
                                    IconButton(
                                        onClick = {
                                            editingProduct = product
                                            showProductDialog = true
                                        },
                                        modifier = Modifier.testTag("edit_product_${product.id}")
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "ویرایش محصول")
                                    }
                                    IconButton(
                                        onClick = { deletingProduct = product },
                                        modifier = Modifier.testTag("delete_product_${product.id}")
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "حذف محصول",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProductDialog) {
        ProductFormDialog(
            editing = editingProduct,
            categories = state.categories,
            onSave = { name, catId, unit, price, isActive ->
                viewModel.saveProduct(editingProduct, name, catId, unit, price, isActive)
                showProductDialog = false
            },
            onDismiss = { showProductDialog = false }
        )
    }

    deletingProduct?.let { prod ->
        ConfirmDeleteDialog(
            title = "حذف محصول",
            message = "آیا از حذف «${prod.name}» مطمئن هستید؟ اطلاعات فاکتورهای قبلی این محصول حفظ خواهد شد.",
            onConfirm = {
                viewModel.deleteProduct(prod)
                deletingProduct = null
            },
            onDismiss = { deletingProduct = null }
        )
    }

    if (showCategoriesDialog) {
        CategoryManagementDialog(
            categories = state.categories,
            onAdd = viewModel::addCategory,
            onUpdate = viewModel::updateCategory,
            onDelete = viewModel::deleteCategory,
            onDismiss = { showCategoriesDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductFormDialog(
    editing: ProductEntity?,
    categories: List<CategoryEntity>,
    onSave: (String, Long?, SaleUnit, Long, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(editing?.name ?: "") }
    var selectedCatId by remember { mutableStateOf(editing?.categoryId) }
    var selectedUnit by remember { mutableStateOf(editing?.unit ?: SaleUnit.KILOGRAM) }
    var priceText by remember { mutableStateOf(editing?.defaultPrice?.toString() ?: "") }
    var isActive by remember { mutableStateOf(editing?.isActive ?: true) }
    var catMenuExpanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "افزودن محصول جدید" else "ویرایش محصول") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("نام محصول") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_name_input")
                )

                ExposedDropdownMenuBox(
                    expanded = catMenuExpanded,
                    onExpandedChange = { catMenuExpanded = !catMenuExpanded }
                ) {
                    val selectedCatName = categories.firstOrNull { it.id == selectedCatId }?.name ?: "بدون دسته‌بندی"
                    OutlinedTextField(
                        value = selectedCatName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("دسته‌بندی") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catMenuExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = catMenuExpanded,
                        onDismissRequest = { catMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("بدون دسته‌بندی") },
                            onClick = { selectedCatId = null; catMenuExpanded = false }
                        )
                        categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.name) },
                                onClick = { selectedCatId = cat.id; catMenuExpanded = false }
                            )
                        }
                    }
                }

                Text("واحد فروش اصلی:", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SaleUnit.entries.forEach { unit ->
                        FilterChip(
                            selected = selectedUnit == unit,
                            onClick = { selectedUnit = unit },
                            label = { Text(unit.persianLabel) },
                            modifier = Modifier.testTag("unit_chip_${unit.name}")
                        )
                    }
                }

                val priceLabel = if (selectedUnit == SaleUnit.GRAM) {
                    "قیمت پیش‌فرض هر کیلوگرم (ریال)"
                } else {
                    "قیمت پیش‌فرض هر ${selectedUnit.persianLabel} (ریال)"
                }
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it; error = null },
                    label = { Text(priceLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    supportingText = {
                        val parsed = PersianNumberUtils.parseLongOrNull(priceText)
                        if (parsed != null) {
                            Text(PersianNumberUtils.formatRial(parsed))
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_price_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("وضعیت محصول فعال باشد")
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }

                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) {
                        error = "نام محصول را وارد کنید."
                        return@Button
                    }
                    val parsedPrice = PersianNumberUtils.parseNonNegativeLong(priceText).getOrElse { err ->
                        error = err.message ?: "قیمت معتبر به ریال وارد کنید."
                        return@Button
                    }
                    onSave(trimmed, selectedCatId, selectedUnit, parsedPrice, isActive)
                },
                modifier = Modifier.testTag("save_product_button")
            ) {
                Text("ذخیره")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}

@Composable
private fun CategoryManagementDialog(
    categories: List<CategoryEntity>,
    onAdd: (String) -> Unit,
    onUpdate: (CategoryEntity, String) -> Unit,
    onDelete: (CategoryEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var editingCat by remember { mutableStateOf<CategoryEntity?>(null) }
    var editName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مدیریت دسته‌بندی‌ها") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("نام دسته‌بندی جدید") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("new_category_input")
                    )
                    Button(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onAdd(newName)
                                newName = ""
                            }
                        },
                        modifier = Modifier.testTag("add_category_button")
                    ) {
                        Text("افزودن")
                    }
                }

                HorizontalDivider()

                if (categories.isEmpty()) {
                    Text(
                        "دسته‌بندی ثبت نشده است.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    categories.forEach { cat ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (editingCat?.id == cat.id) {
                                OutlinedTextField(
                                    value = editName,
                                    onValueChange = { editName = it },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    onUpdate(cat, editName)
                                    editingCat = null
                                }) {
                                    Text("ثبت")
                                }
                            } else {
                                Text(cat.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                IconButton(onClick = {
                                    editingCat = cat
                                    editName = cat.name
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "ویرایش دسته‌بندی")
                                }
                                IconButton(onClick = { onDelete(cat) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "حذف دسته‌بندی",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("بستن") }
        }
    )
}
