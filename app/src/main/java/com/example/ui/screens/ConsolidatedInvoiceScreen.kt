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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.util.PersianNumberUtils
import com.example.data.export.PrintableInvoiceDocument
import com.example.data.local.ConsolidatedInvoiceWithItems
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.FactorYarTopBar
import com.example.ui.components.InvoicePreviewDialog
import com.example.ui.components.JalaliDateField
import com.example.ui.viewmodel.ConsolidatedViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsolidatedInvoiceScreen(
    preselectedCustomerId: Long?,
    viewModel: ConsolidatedViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var customerDropdownExpanded by remember { mutableStateOf(false) }
    var showPreviewDialog by remember { mutableStateOf(false) }
    var viewingSaved by remember { mutableStateOf<ConsolidatedInvoiceWithItems?>(null) }
    var deletingSaved by remember { mutableStateOf<ConsolidatedInvoiceWithItems?>(null) }

    LaunchedEffect(preselectedCustomerId, state.customers) {
        viewModel.preselectCustomerIfNeeded(preselectedCustomerId)
    }

    LaunchedEffect(state.message) {
        state.message?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    state.lastSavedConsolidated?.let { saved ->
        val doc = remember(saved, state.settings) {
            PrintableInvoiceDocument.fromConsolidated(saved, state.settings)
        }
        InvoicePreviewDialog(
            document = doc,
            isPreSaveConfirmation = false,
            onDismiss = { viewModel.clearLastSaved() },
            onExportPdf = { viewModel.exportAndShare(doc, asPdf = true, shareAfter = false) },
            onExportPng = { viewModel.exportAndShare(doc, asPdf = false, shareAfter = false) },
            onPrint = { viewModel.renderer.printDocument(context, doc) },
            onSharePdf = { viewModel.exportAndShare(doc, asPdf = true, shareAfter = true) },
            onSharePng = { viewModel.exportAndShare(doc, asPdf = false, shareAfter = true) }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            FactorYarTopBar(title = "فاکتور تجمیعی مشتریان", onBack = onBack)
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
                // Builder Card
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
                            Text("ساخت صورت‌حساب تجمیعی جدید", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "فاکتورهای ثبت‌شده مشتری در بازه انتخابی تجمیع می‌شوند بدون آنکه فاکتورهای اصلی تغییر کنند یا حذف شوند.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            ExposedDropdownMenuBox(
                                expanded = customerDropdownExpanded,
                                onExpandedChange = { customerDropdownExpanded = !customerDropdownExpanded }
                            ) {
                                OutlinedTextField(
                                    value = state.selectedCustomer?.name ?: "انتخاب مشتری",
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("مشتری") },
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = customerDropdownExpanded)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                        .testTag("consolidated_customer_dropdown")
                                )
                                ExposedDropdownMenu(
                                    expanded = customerDropdownExpanded,
                                    onDismissRequest = { customerDropdownExpanded = false }
                                ) {
                                    state.customers.forEach { customer ->
                                        DropdownMenuItem(
                                            text = { Text(customer.name) },
                                            onClick = {
                                                viewModel.selectCustomer(customer)
                                                customerDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                JalaliDateField(
                                    label = "از تاریخ (شمسی)",
                                    date = state.startDate,
                                    onDateSelected = viewModel::setStartDate,
                                    modifier = Modifier.weight(1f)
                                )
                                JalaliDateField(
                                    label = "تا تاریخ (شمسی)",
                                    date = state.endDate,
                                    onDateSelected = viewModel::setEndDate,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            OutlinedTextField(
                                value = state.printableNotes,
                                onValueChange = viewModel::setPrintableNotes,
                                label = { Text("توضیحات قابل چاپ روی سند تجمیعی") },
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Live Preview Result
                if (state.selectedCustomer != null) {
                    val preview = state.previewData
                    if (preview == null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "برای این مشتری در بازه انتخاب‌شده فاکتوری یافت نشد.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "تعداد فاکتورهای مبنا: ${PersianNumberUtils.formatLong(preview.sourceInvoices.size.toLong())}",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            "جمع تجمیعی: ${PersianNumberUtils.formatRial(preview.totalAmount)}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "فاکتورهای مبنا: ${preview.sourceInvoices.joinToString("، ") { PersianNumberUtils.formatInvoiceNumber(it.invoice.invoiceNumber) }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    HorizontalDivider()
                                    preview.aggregatedLines.forEach { line ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(line.productName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    "${PersianNumberUtils.formatQuantity(line.quantity)} ${line.unit.persianLabel} × ${PersianNumberUtils.formatRial(line.unitPrice)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                PersianNumberUtils.formatRial(line.lineTotal),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { showPreviewDialog = true },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.Preview, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("پیش‌نمایش")
                                        }
                                        Button(
                                            onClick = viewModel::saveConsolidatedInvoice,
                                            modifier = Modifier
                                                .weight(1.3f)
                                                .testTag("save_consolidated_button")
                                        ) {
                                            Icon(Icons.Default.Save, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("ثبت سند تجمیعی")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Saved Consolidated Invoices List
                if (state.savedConsolidatedList.isNotEmpty()) {
                    item {
                        Text(
                            "اسناد تجمیعی ثبت‌شده (${PersianNumberUtils.formatLong(state.savedConsolidatedList.size.toLong())})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(state.savedConsolidatedList, key = { it.consolidatedInvoice.id }) { item ->
                        val ci = item.consolidatedInvoice
                        Surface(
                            onClick = { viewingSaved = item },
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
                                Icon(
                                    Icons.Default.Layers,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "سند تجمیعی ${PersianNumberUtils.formatInvoiceNumber(ci.consolidatedNumber)} • ${ci.customerNameSnapshot}",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        "بازه: ${PersianNumberUtils.toPersianDigits(ci.startJalali)} تا ${PersianNumberUtils.toPersianDigits(ci.endJalali)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        PersianNumberUtils.formatRial(ci.totalAmount),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = { viewingSaved = item }) {
                                    Icon(Icons.Default.Visibility, contentDescription = "مشاهده و خروجی")
                                }
                                IconButton(onClick = { deletingSaved = item }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "حذف سند تجمیعی",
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

    if (showPreviewDialog) {
        val doc = viewModel.buildPreviewDocument()
        if (doc != null) {
            InvoicePreviewDialog(
                document = doc,
                isPreSaveConfirmation = true,
                onDismiss = { showPreviewDialog = false },
                onConfirmSave = {
                    showPreviewDialog = false
                    viewModel.saveConsolidatedInvoice()
                }
            )
        }
    }

    viewingSaved?.let { saved ->
        val doc = remember(saved, state.settings) {
            PrintableInvoiceDocument.fromConsolidated(saved, state.settings)
        }
        InvoicePreviewDialog(
            document = doc,
            isPreSaveConfirmation = false,
            onDismiss = { viewingSaved = null },
            onExportPdf = { viewModel.exportAndShare(doc, asPdf = true, shareAfter = false) },
            onExportPng = { viewModel.exportAndShare(doc, asPdf = false, shareAfter = false) },
            onPrint = { viewModel.renderer.printDocument(context, doc) },
            onSharePdf = { viewModel.exportAndShare(doc, asPdf = true, shareAfter = true) },
            onSharePng = { viewModel.exportAndShare(doc, asPdf = false, shareAfter = true) }
        )
    }

    deletingSaved?.let { item ->
        ConfirmDeleteDialog(
            title = "حذف سند تجمیعی",
            message = "سند تجمیعی حذف شود؟ فاکتورهای اصلی مشتری بدون تغییر باقی می‌مانند.",
            onConfirm = {
                viewModel.deleteConsolidated(item.consolidatedInvoice.id)
                deletingSaved = null
            },
            onDismiss = { deletingSaved = null }
        )
    }
}
