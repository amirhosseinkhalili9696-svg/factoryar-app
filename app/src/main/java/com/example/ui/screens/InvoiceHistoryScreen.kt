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
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.util.JalaliDate
import com.example.core.util.PersianNumberUtils
import com.example.data.export.PrintableInvoiceDocument
import com.example.data.local.InvoiceWithItems
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FactorYarTopBar
import com.example.ui.components.InvoicePreviewDialog
import com.example.ui.components.JalaliDateField
import com.example.ui.viewmodel.InvoiceHistoryViewModel

@Composable
fun InvoiceHistoryScreen(
    viewModel: InvoiceHistoryViewModel,
    onBack: () -> Unit,
    onEditInvoice: (Long) -> Unit,
    onOpenConsolidated: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var previewingInvoice by remember { mutableStateOf<InvoiceWithItems?>(null) }
    var deletingInvoice by remember { mutableStateOf<InvoiceWithItems?>(null) }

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
                title = "سوابق فاکتورها",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = onOpenConsolidated,
                        modifier = Modifier.testTag("history_consolidated_button")
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = "فاکتور تجمیعی")
                    }
                }
            )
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
                    .widthIn(max = 760.dp)
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("جست‌وجو شماره فاکتور یا نام مشتری...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("history_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JalaliDateField(
                        label = "از تاریخ",
                        date = state.startDate,
                        onDateSelected = viewModel::setStartDate,
                        modifier = Modifier.weight(1f)
                    )
                    JalaliDateField(
                        label = "تا تاریخ",
                        date = state.endDate,
                        onDateSelected = viewModel::setEndDate,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (state.startDate != null || state.endDate != null) {
                    TextButton(
                        onClick = viewModel::clearDateFilter,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        Text("پاک کردن فیلتر تاریخ")
                    }
                }

                Spacer(Modifier.height(6.dp))

                if (state.invoices.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        title = "فاکتوری ثبت نشده است",
                        subtitle = "پس از صدور فاکتور جدید، سوابق فاکتورها در اینجا نمایش داده می‌شوند.",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.invoices, key = { it.invoice.id }) { item ->
                            val inv = item.invoice
                            val jDate = JalaliDate(inv.jalaliYear, inv.jalaliMonth, inv.jalaliDay)
                            Surface(
                                onClick = { previewingInvoice = item },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("invoice_card_${inv.invoiceNumber}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = "شماره ${PersianNumberUtils.formatInvoiceNumber(inv.invoiceNumber)}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                text = jDate.toPersianString(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(inv.customerNameSnapshot, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${PersianNumberUtils.formatLong(item.items.size.toLong())} قلم کالا • ${PersianNumberUtils.formatRial(inv.totalAmount, state.settings.compactNumbersInCards)}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        if (inv.internalNotes.isNotBlank()) {
                                            Text(
                                                text = "یادداشت داخلی: ${inv.internalNotes}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    IconButton(onClick = { previewingInvoice = item }) {
                                        Icon(Icons.Default.Visibility, contentDescription = "مشاهده فاکتور")
                                    }
                                    IconButton(
                                        onClick = { onEditInvoice(inv.id) },
                                        modifier = Modifier.testTag("edit_invoice_${inv.invoiceNumber}")
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "ویرایش فاکتور")
                                    }
                                    IconButton(
                                        onClick = { deletingInvoice = item },
                                        modifier = Modifier.testTag("delete_invoice_${inv.invoiceNumber}")
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "حذف فاکتور",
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

    previewingInvoice?.let { item ->
        val doc = remember(item, state.settings) {
            PrintableInvoiceDocument.fromInvoice(item, state.settings)
        }
        InvoicePreviewDialog(
            document = doc,
            isPreSaveConfirmation = false,
            onDismiss = { previewingInvoice = null },
            onExportPdf = { viewModel.exportAndShare(doc, asPdf = true, shareAfter = false) },
            onExportPng = { viewModel.exportAndShare(doc, asPdf = false, shareAfter = false) },
            onPrint = { viewModel.renderer.printDocument(context, doc) },
            onSharePdf = { viewModel.exportAndShare(doc, asPdf = true, shareAfter = true) },
            onSharePng = { viewModel.exportAndShare(doc, asPdf = false, shareAfter = true) }
        )
    }

    deletingInvoice?.let { item ->
        ConfirmDeleteDialog(
            title = "حذف فاکتور",
            message = "آیا از حذف فاکتور شماره ${PersianNumberUtils.formatInvoiceNumber(item.invoice.invoiceNumber)} مطمئن هستید؟ شماره این فاکتور هرگز مجدداً استفاده نخواهد شد.",
            onConfirm = {
                viewModel.deleteInvoice(item.invoice.id)
                deletingInvoice = null
            },
            onDismiss = { deletingInvoice = null }
        )
    }
}
