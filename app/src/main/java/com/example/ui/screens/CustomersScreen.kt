package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.util.JalaliDate
import com.example.core.util.PersianNumberUtils
import com.example.data.local.CustomerEntity
import com.example.data.local.InvoiceWithItems
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FactorYarTopBar
import com.example.ui.components.JalaliDateField
import com.example.ui.viewmodel.CustomerSummary
import com.example.ui.viewmodel.CustomersViewModel

@Composable
fun CustomersScreen(
    viewModel: CustomersViewModel,
    onBack: () -> Unit,
    onOpenConsolidatedForCustomer: (Long) -> Unit,
    onEditInvoice: (Long) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showFormDialog by remember { mutableStateOf(false) }
    var editingCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var deletingCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var selectedSummary by remember { mutableStateOf<CustomerSummary?>(null) }

    LaunchedEffect(state.message) {
        state.message?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            FactorYarTopBar(title = "مدیریت مشتریان", onBack = onBack)
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingCustomer = null
                    showFormDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_customer_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "افزودن مشتری")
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
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("جست‌وجو نام یا شماره تماس مشتری...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("customer_search_input")
                )

                if (state.customers.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Default.People,
                        title = "هنوز مشتری ثبت نشده است",
                        subtitle = "مشتریان خود را اضافه کنید تا سوابق فاکتور و خریدهای هر مشتری را یکجا ببینید.",
                        actionLabel = "ثبت اولین مشتری",
                        onAction = {
                            editingCustomer = null
                            showFormDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.customers, key = { it.customer.id }) { summary ->
                            val c = summary.customer
                            Surface(
                                onClick = { selectedSummary = summary },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("customer_card_${c.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(c.name, style = MaterialTheme.typography.titleMedium)
                                        if (c.phone.isNotBlank()) {
                                            Text(
                                                PersianNumberUtils.toPersianDigits(c.phone),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "تعداد فاکتور: ${PersianNumberUtils.formatLong(summary.invoiceCount.toLong())} • مجموع خرید: ${PersianNumberUtils.formatRial(summary.totalPurchases, state.settings.compactNumbersInCards)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = {
                                        editingCustomer = c
                                        showFormDialog = true
                                    }) {
                                        Icon(Icons.Default.Edit, contentDescription = "ویرایش مشتری")
                                    }
                                    IconButton(onClick = { deletingCustomer = c }) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "حذف مشتری",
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

    if (showFormDialog) {
        CustomerFormDialog(
            editing = editingCustomer,
            onSave = { name, phone, notes ->
                viewModel.saveCustomer(editingCustomer, name, phone, notes)
                showFormDialog = false
            },
            onDismiss = { showFormDialog = false }
        )
    }

    deletingCustomer?.let { c ->
        ConfirmDeleteDialog(
            title = "حذف مشتری",
            message = "آیا از حذف «${c.name}» مطمئن هستید؟ فاکتورهای ثبت‌شده قبلی این مشتری حفظ می‌شوند.",
            onConfirm = {
                viewModel.deleteCustomer(c)
                deletingCustomer = null
            },
            onDismiss = { deletingCustomer = null }
        )
    }

    selectedSummary?.let { summary ->
        val customerInvoices = state.allInvoices.filter { it.invoice.customerId == summary.customer.id }
        CustomerDetailDialog(
            summary = summary,
            invoices = customerInvoices,
            onDismiss = { selectedSummary = null },
            onConsolidated = {
                selectedSummary = null
                onOpenConsolidatedForCustomer(summary.customer.id)
            },
            onEditInvoice = { invId ->
                selectedSummary = null
                onEditInvoice(invId)
            }
        )
    }
}

@Composable
fun CustomerFormDialog(
    editing: CustomerEntity?,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(editing?.name ?: "") }
    var phone by remember { mutableStateOf(editing?.phone ?: "") }
    var notes by remember { mutableStateOf(editing?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "ثبت مشتری جدید" else "ویرایش مشتری") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("نام مشتری") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_name_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("شماره تماس") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_phone_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("توضیحات اختیاری") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_notes_input")
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.trim().isEmpty()) {
                        error = "نام مشتری را وارد کنید."
                    } else {
                        onSave(name.trim(), phone.trim(), notes.trim())
                    }
                },
                modifier = Modifier.testTag("save_customer_button")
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
private fun CustomerDetailDialog(
    summary: CustomerSummary,
    invoices: List<InvoiceWithItems>,
    onDismiss: () -> Unit,
    onConsolidated: () -> Unit,
    onEditInvoice: (Long) -> Unit
) {
    var startDate by remember { mutableStateOf<JalaliDate?>(null) }
    var endDate by remember { mutableStateOf<JalaliDate?>(null) }

    val filteredInvoices = remember(invoices, startDate, endDate) {
        val sEpoch = startDate?.toEpochDay()
        val eEpoch = endDate?.toEpochDay()
        invoices.filter { inv ->
            val okStart = sEpoch == null || inv.invoice.epochDay >= sEpoch
            val okEnd = eEpoch == null || inv.invoice.epochDay <= eEpoch
            okStart && okEnd
        }
    }
    val filteredTotal = filteredInvoices.sumOf { it.invoice.totalAmount }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .widthIn(max = 580.dp)
                .heightIn(max = 700.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(summary.customer.name, style = MaterialTheme.typography.headlineSmall)
                if (summary.customer.phone.isNotBlank()) {
                    Text(
                        "شماره تماس: ${PersianNumberUtils.toPersianDigits(summary.customer.phone)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (summary.customer.notes.isNotBlank()) {
                    Text(
                        "توضیحات: ${summary.customer.notes}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Period Filter
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JalaliDateField(
                        label = "از تاریخ",
                        date = startDate,
                        onDateSelected = { startDate = it },
                        modifier = Modifier.weight(1f)
                    )
                    JalaliDateField(
                        label = "تا تاریخ",
                        date = endDate,
                        onDateSelected = { endDate = it },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (startDate != null || endDate != null) {
                    TextButton(onClick = { startDate = null; endDate = null }) {
                        Text("پاک کردن فیلتر تاریخ")
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "تعداد فاکتور: ${PersianNumberUtils.formatLong(filteredInvoices.size.toLong())}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "مجموع خرید: ${PersianNumberUtils.formatRial(filteredTotal)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Button(
                    onClick = onConsolidated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("صدور فاکتور تجمیعی برای این مشتری")
                }

                HorizontalDivider()

                if (filteredInvoices.isEmpty()) {
                    Text(
                        "فاکتوری در این بازه ثبت نشده است.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    filteredInvoices.forEach { item ->
                        val inv = item.invoice
                        val jDate = JalaliDate(inv.jalaliYear, inv.jalaliMonth, inv.jalaliDay)
                        Surface(
                            onClick = { onEditInvoice(inv.id) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        "فاکتور ${PersianNumberUtils.formatInvoiceNumber(inv.invoiceNumber)}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        jDate.toPersianString(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    PersianNumberUtils.formatRial(inv.totalAmount),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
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
