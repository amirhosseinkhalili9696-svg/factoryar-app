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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.util.InvoiceLineDraft
import com.example.core.util.PersianNumberUtils
import com.example.core.util.PriceCalculator
import com.example.core.util.SaleUnit
import com.example.core.util.normalized
import com.example.data.export.PrintableInvoiceDocument
import com.example.data.local.CustomerEntity
import com.example.data.local.ProductEntity
import com.example.ui.components.FactorYarTopBar
import com.example.ui.components.InvoicePreviewDialog
import com.example.ui.components.JalaliDateField
import com.example.ui.viewmodel.InvoiceEditorViewModel
import java.math.BigDecimal

@Composable
fun InvoiceEditorScreen(
    invoiceId: Long?,
    viewModel: InvoiceEditorViewModel,
    onBack: () -> Unit,
    onSavedDone: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showCustomerPicker by remember { mutableStateOf(false) }
    var showNewCustomerDialog by remember { mutableStateOf(false) }
    var addingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var editingLine by remember { mutableStateOf<InvoiceLineDraft?>(null) }
    var showPreSavePreview by remember { mutableStateOf(false) }

    LaunchedEffect(invoiceId) {
        viewModel.loadForEditIfNeeded(invoiceId)
    }

    LaunchedEffect(state.errorMessage, state.statusMessage) {
        val msg = state.errorMessage ?: state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    // Post-save export dialog
    state.savedInvoice?.let { saved ->
        val doc = remember(saved, state.settings) {
            PrintableInvoiceDocument.fromInvoice(saved, state.settings)
        }
        InvoicePreviewDialog(
            document = doc,
            isPreSaveConfirmation = false,
            onDismiss = {
                viewModel.resetForNewInvoice()
                onSavedDone()
            },
            onExportPdf = { viewModel.exportAndShare(context, doc, asPdf = true, shareAfter = false) },
            onExportPng = { viewModel.exportAndShare(context, doc, asPdf = false, shareAfter = false) },
            onPrint = { viewModel.printDocument(context, doc) },
            onSharePdf = { viewModel.exportAndShare(context, doc, asPdf = true, shareAfter = true) },
            onSharePng = { viewModel.exportAndShare(context, doc, asPdf = false, shareAfter = true) }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            val title = if (state.editingInvoiceNumber != null) {
                "ویرایش فاکتور ${PersianNumberUtils.formatInvoiceNumber(state.editingInvoiceNumber!!)}"
            } else {
                "صدور فاکتور جدید (${PersianNumberUtils.formatInvoiceNumber(state.settings.nextInvoiceNumber)})"
            }
            FactorYarTopBar(title = title, onBack = onBack)
        },
        bottomBar = {
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "جمع کل فاکتور (${PersianNumberUtils.formatLong(state.lines.size.toLong())} ردیف)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = PersianNumberUtils.formatRial(state.totalAmount),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("invoice_total_text")
                        )
                    }
                    Button(
                        onClick = {
                            if (state.selectedCustomer == null || state.lines.isEmpty()) {
                                viewModel.saveInvoice() // triggers clear validation message
                            } else {
                                showPreSavePreview = true
                            }
                        },
                        enabled = !state.isSaving,
                        modifier = Modifier.testTag("preview_and_save_button")
                    ) {
                        Icon(Icons.Default.Preview, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("پیش‌نمایش و ثبت")
                    }
                }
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Customer & Date Card
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("۱. مشخصات مشتری و تاریخ", style = MaterialTheme.typography.titleSmall)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showCustomerPicker = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("select_customer_button")
                                ) {
                                    Icon(Icons.Default.PersonSearch, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(state.selectedCustomer?.name ?: "انتخاب مشتری")
                                }
                                Button(
                                    onClick = { showNewCustomerDialog = true },
                                    modifier = Modifier.testTag("inline_new_customer_button")
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = "مشتری جدید")
                                    Spacer(Modifier.width(4.dp))
                                    Text("مشتری جدید")
                                }
                            }

                            state.selectedCustomer?.let { cust ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "مشتری: ${cust.name}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (cust.phone.isNotBlank()) {
                                            Text(
                                                text = PersianNumberUtils.toPersianDigits(cust.phone),
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }
                            }

                            JalaliDateField(
                                label = "تاریخ فاکتور (شمسی)",
                                date = state.date,
                                onDateSelected = viewModel::setDate,
                                modifier = Modifier.testTag("invoice_date_field")
                            )
                        }
                    }
                }

                // 2. Categorized Product Browser & Search
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("۲. انتخاب سریع محصولات", style = MaterialTheme.typography.titleSmall)

                            OutlinedTextField(
                                value = state.productSearchQuery,
                                onValueChange = viewModel::setProductSearch,
                                placeholder = { Text("جست‌وجوی سریع محصول...") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("invoice_product_search_input")
                            )

                            if (state.categories.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = state.selectedCategoryId == null,
                                        onClick = { viewModel.setSelectedCategory(null) },
                                        label = { Text("همه") }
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

                            if (state.activeProducts.isEmpty()) {
                                Text(
                                    text = "محصول فعالی یافت نشد. ابتدا در بخش محصولات، کالاهای خود را ثبت کنید.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    state.activeProducts.forEach { item ->
                                        val p = item.product
                                        Surface(
                                            onClick = { addingProduct = p },
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("pick_product_${p.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                                    val unitPriceLabel = if (p.unit == SaleUnit.GRAM) "کیلو" else p.unit.persianLabel
                                                    Text(
                                                        "${item.category?.name ?: "عمومی"} • ${p.unit.persianLabel} • ${PersianNumberUtils.formatRial(p.defaultPrice)} / $unitPriceLabel",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.Default.AddShoppingCart,
                                                    contentDescription = "افزودن به فاکتور",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Added Invoice Lines
                item {
                    Text(
                        text = "۳. اقلام فاکتور (${PersianNumberUtils.formatLong(state.lines.size.toLong())})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                if (state.lines.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "هنوز محصولی به فاکتور اضافه نشده است.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                } else {
                    items(state.lines, key = { it.localKey }) { line ->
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
                                    Text(line.productName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "مقدار: ${PersianNumberUtils.formatQuantity(line.quantity)} ${line.unit.persianLabel} • فی: ${PersianNumberUtils.formatRial(line.unitPrice)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "مبلغ ردیف: ${PersianNumberUtils.formatRial(line.lineTotal)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = { editingLine = line }) {
                                    Icon(Icons.Default.Edit, contentDescription = "ویرایش ردیف")
                                }
                                IconButton(onClick = { viewModel.removeLine(line.localKey) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "حذف ردیف",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Printable & Internal Notes
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("۴. توضیحات و یادداشت", style = MaterialTheme.typography.titleSmall)
                            OutlinedTextField(
                                value = state.printableNotes,
                                onValueChange = viewModel::setPrintableNotes,
                                label = { Text("توضیحات قابل چاپ (روی فاکتور نمایش داده می‌شود)") },
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("printable_notes_input")
                            )
                            OutlinedTextField(
                                value = state.internalNotes,
                                onValueChange = viewModel::setInternalNotes,
                                label = { Text("یادداشت داخلی (محرمانه - هرگز چاپ نمی‌شود)") },
                                maxLines = 3,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("internal_notes_input")
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomerPicker) {
        CustomerPickerDialog(
            customers = state.customers,
            onSelect = {
                viewModel.selectCustomer(it)
                showCustomerPicker = false
            },
            onCreateNew = {
                showCustomerPicker = false
                showNewCustomerDialog = true
            },
            onDismiss = { showCustomerPicker = false }
        )
    }

    if (showNewCustomerDialog) {
        CustomerFormDialog(
            editing = null,
            onSave = { name, phone, notes ->
                viewModel.createAndSelectCustomer(name, phone, notes)
                showNewCustomerDialog = false
            },
            onDismiss = { showNewCustomerDialog = false }
        )
    }

    addingProduct?.let { prod ->
        AddOrEditLineDialog(
            productName = prod.name,
            unit = prod.unit,
            initialQuantity = "",
            initialUnitPrice = prod.defaultPrice,
            onConfirm = { qty, price ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.addProductLine(prod, qty, price)
                addingProduct = null
            },
            onDismiss = { addingProduct = null }
        )
    }

    editingLine?.let { line ->
        AddOrEditLineDialog(
            productName = line.productName,
            unit = line.unit,
            initialQuantity = line.quantity.normalized().toPlainString(),
            initialUnitPrice = line.unitPrice,
            onConfirm = { qty, price ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.updateLine(line.localKey, qty, price)
                editingLine = null
            },
            onDismiss = { editingLine = null }
        )
    }

    if (showPreSavePreview) {
        val previewDoc = viewModel.buildPreviewDocument()
        if (previewDoc != null) {
            InvoicePreviewDialog(
                document = previewDoc,
                isPreSaveConfirmation = true,
                onDismiss = { showPreSavePreview = false },
                onConfirmSave = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    showPreSavePreview = false
                    viewModel.saveInvoice()
                }
            )
        }
    }
}

@Composable
private fun CustomerPickerDialog(
    customers: List<CustomerEntity>,
    onSelect: (CustomerEntity) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(customers, query) {
        val q = query.trim()
        if (q.isEmpty()) customers
        else customers.filter { it.name.contains(q, ignoreCase = true) || it.phone.contains(q, ignoreCase = true) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .widthIn(max = 520.dp)
                .heightIn(max = 580.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("انتخاب مشتری", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onCreateNew) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("مشتری جدید")
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("جست‌وجو نام یا تلفن...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider()
                if (filtered.isEmpty()) {
                    Text(
                        "مشتری یافت نشد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.id }) { c ->
                            Surface(
                                onClick = { onSelect(c) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("pick_customer_${c.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(c.name, style = MaterialTheme.typography.bodyLarge)
                                    if (c.phone.isNotBlank()) {
                                        Text(
                                            PersianNumberUtils.toPersianDigits(c.phone),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("بستن")
                }
            }
        }
    }
}

@Composable
private fun AddOrEditLineDialog(
    productName: String,
    unit: SaleUnit,
    initialQuantity: String,
    initialUnitPrice: Long,
    onConfirm: (BigDecimal, Long) -> Unit,
    onDismiss: () -> Unit
) {
    var qtyText by remember { mutableStateOf(initialQuantity) }
    var priceText by remember { mutableStateOf(initialUnitPrice.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    val qtyResult = PersianNumberUtils.parsePositiveQuantity(qtyText)
    val priceResult = PersianNumberUtils.parseNonNegativeLong(priceText)
    val parsedQty = qtyResult.getOrNull()
    val parsedPrice = priceResult.getOrNull()
    val previewTotalResult = if (parsedQty != null && parsedPrice != null) {
        PriceCalculator.calculateLineTotalResult(unit, parsedQty, parsedPrice)
    } else null
    val previewTotal = previewTotalResult?.getOrNull()
    val liveCalcError = previewTotalResult?.exceptionOrNull()?.message

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(productName) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it; error = null },
                    label = { Text("مقدار (${unit.persianLabel})") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("line_quantity_input")
                )

                val presets = when (unit) {
                    SaleUnit.GRAM -> listOf("100" to "۱۰۰ گرم", "250" to "۲۵۰ گرم", "500" to "۵۰۰ گرم", "750" to "۷۵۰ گرم")
                    SaleUnit.KILOGRAM -> listOf("0.5" to "۰٫۵ کیلو", "1" to "۱ کیلو", "2" to "۲ کیلو", "5" to "۵ کیلو")
                    SaleUnit.PIECE -> listOf("1" to "۱ عدد", "2" to "۲ عدد", "5" to "۵ عدد", "10" to "۱۰ عدد")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (value, label) ->
                        FilterChip(
                            selected = parsedQty?.compareTo(BigDecimal(value)) == 0,
                            onClick = { qtyText = value; error = null },
                            label = { Text(label) }
                        )
                    }
                }

                val priceLabel = if (unit == SaleUnit.GRAM) {
                    "قیمت هر کیلوگرم در این فاکتور (ریال)"
                } else {
                    "قیمت هر ${unit.persianLabel} در این فاکتور (ریال)"
                }
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it; error = null },
                    label = { Text(priceLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    supportingText = {
                        if (parsedPrice != null) {
                            Text("${PersianNumberUtils.formatRial(parsedPrice)} (قیمت پیش‌فرض محصول تغییر نمی‌کند)")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("line_unit_price_input")
                )

                if (previewTotal != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("مبلغ ردیف:", style = MaterialTheme.typography.labelLarge)
                            Text(
                                PersianNumberUtils.formatRial(previewTotal),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                val shownError = error ?: liveCalcError
                shownError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = qtyResult.getOrElse { err ->
                        error = err.message ?: "مقدار معتبر بزرگ‌تر از صفر وارد کنید."
                        return@Button
                    }
                    val price = priceResult.getOrElse { err ->
                        error = err.message ?: "قیمت معتبر وارد کنید."
                        return@Button
                    }
                    val calc = PriceCalculator.calculateLineTotalResult(unit, qty, price)
                    if (calc.isFailure) {
                        error = calc.exceptionOrNull()?.message ?: "خطا در محاسبه مبلغ ردیف."
                    } else {
                        onConfirm(qty, price)
                    }
                },
                modifier = Modifier.testTag("confirm_line_button")
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("افزودن به فاکتور")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}
