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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.util.PersianNumberUtils
import com.example.core.util.normalized
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FactorYarTopBar
import com.example.ui.components.JalaliDateField
import com.example.ui.viewmodel.ReportPeriodPreset
import com.example.ui.viewmodel.ReportsViewModel
import java.math.BigDecimal
import java.math.RoundingMode

@Composable
fun ReportsScreen(
    viewModel: ReportsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("مشتریان", "پرفروش‌ترین (مبلغ)", "پرفروش‌ترین (مقدار)")

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            FactorYarTopBar(title = "گزارش‌های فروش", onBack = onBack)
        }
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
                state.overflowWarning?.let { warn ->
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = warn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // Daily, Weekly, Monthly Fixed Cards
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReportMetricCard(
                            title = "فروش روزانه",
                            value = PersianNumberUtils.formatRial(state.dailySales, state.compactNumbers),
                            modifier = Modifier.weight(1f)
                        )
                        ReportMetricCard(
                            title = "فروش هفتگی",
                            value = PersianNumberUtils.formatRial(state.weeklySales, state.compactNumbers),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReportMetricCard(
                            title = "فروش ماهانه",
                            value = PersianNumberUtils.formatRial(state.monthlySales, state.compactNumbers),
                            modifier = Modifier.weight(1f)
                        )
                        ReportMetricCard(
                            title = "بازه انتخابی (${PersianNumberUtils.formatLong(state.rangeInvoiceCount.toLong())} فاکتور)",
                            value = PersianNumberUtils.formatRial(state.rangeSales, state.compactNumbers),
                            highlight = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Weight & Count Totals Card
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("مجموع وزن و تعداد فروش در بازه انتخابی", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val totalKgCombined = state.totalKgSold
                                    .add(state.totalGramsSold.divide(BigDecimal.valueOf(1000L), 6, RoundingMode.HALF_UP))
                                    .normalized()
                                Column {
                                    Text("مجموع وزن (کیلوگرم)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "${PersianNumberUtils.formatQuantity(totalKgCombined)} کیلوگرم",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (state.totalGramsSold > BigDecimal.ZERO) {
                                        Text(
                                            "(شامل ${PersianNumberUtils.formatQuantity(state.totalGramsSold)} گرم)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("مجموع تعدادی", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "${PersianNumberUtils.formatQuantity(state.totalPiecesSold)} عدد",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                    }
                }

                // Jalali Period Filter Presets & Date Range
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("فیلتر بازه زمانی (شمسی)", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ReportPeriodPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.preset == preset,
                                    onClick = { viewModel.selectPreset(preset) },
                                    label = { Text(preset.label) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            JalaliDateField(
                                label = "از تاریخ",
                                date = state.startDate,
                                onDateSelected = viewModel::setCustomStart,
                                modifier = Modifier.weight(1f)
                            )
                            JalaliDateField(
                                label = "تا تاریخ",
                                date = state.endDate,
                                onDateSelected = viewModel::setCustomEnd,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Tabs
                item {
                    TabRow(selectedTabIndex = selectedTab) {
                        tabs.forEachIndexed { index, title ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = { Text(title, maxLines = 1) }
                            )
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        if (state.customerStats.isEmpty()) {
                            item {
                                EmptyStateView(
                                    icon = Icons.Default.Assessment,
                                    title = "فروشی در این بازه ثبت نشده است",
                                    subtitle = "پس از ثبت فاکتور، گزارش خرید هر مشتری در اینجا نمایش داده می‌شود."
                                )
                            }
                        } else {
                            itemsIndexed(state.customerStats) { idx, stat ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${PersianNumberUtils.formatLong((idx + 1).toLong())}. ${stat.customerName}",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                "تعداد فاکتور: ${PersianNumberUtils.formatLong(stat.invoiceCount.toLong())}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            PersianNumberUtils.formatRial(stat.totalAmount, state.compactNumbers),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (state.topProductsByAmount.isEmpty()) {
                            item {
                                EmptyStateView(
                                    icon = Icons.Default.Assessment,
                                    title = "کالایی در این بازه فروخته نشده است",
                                    subtitle = "محصولات پرفروش بر اساس مبلغ فروش در این بخش رتبه‌بندی می‌شوند."
                                )
                            }
                        } else {
                            itemsIndexed(state.topProductsByAmount) { idx, stat ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${PersianNumberUtils.formatLong((idx + 1).toLong())}. ${stat.productName}",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                "مقدار فروش: ${PersianNumberUtils.formatQuantity(stat.totalQuantity)} ${stat.unit.persianLabel}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            PersianNumberUtils.formatRial(stat.totalAmount, state.compactNumbers),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        if (state.topProductsByQuantity.isEmpty()) {
                            item {
                                EmptyStateView(
                                    icon = Icons.Default.Assessment,
                                    title = "کالایی در این بازه فروخته نشده است",
                                    subtitle = "محصولات پرفروش بر اساس مقدار یا تعداد در این بخش نمایش داده می‌شوند."
                                )
                            }
                        } else {
                            itemsIndexed(state.topProductsByQuantity) { idx, stat ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "${PersianNumberUtils.formatLong((idx + 1).toLong())}. ${stat.productName}",
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                "مبلغ کل: ${PersianNumberUtils.formatRial(stat.totalAmount, state.compactNumbers)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            "${PersianNumberUtils.formatQuantity(stat.totalQuantity)} ${stat.unit.persianLabel}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.tertiary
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
}

@Composable
private fun ReportMetricCard(
    title: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlight) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
