package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.util.JalaliCalendar
import com.example.core.util.PersianNumberUtils
import com.example.data.local.BackupHistoryEntity
import com.example.ui.components.FactorYarTopBar
import com.example.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var businessName by remember(state.settings.businessName) {
        mutableStateOf(state.settings.businessName)
    }
    var businessPhone by remember(state.settings.businessPhone) {
        mutableStateOf(state.settings.businessPhone)
    }
    var confirmingRestoreEntry by remember { mutableStateOf<BackupHistoryEntity?>(null) }
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }

    // Zero-permission Photo Picker for logo
    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.setLogoFromUri(it) }
    }

    // Zero-permission SAF Export Backup JSON
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = viewModel.getBackupJsonForExport()
                res.onSuccess { json ->
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                            out.flush()
                        }
                    }
                    snackbarHostState.showSnackbar("فایل پشتیبان با موفقیت ذخیره شد.")
                }.onFailure { err ->
                    snackbarHostState.showSnackbar(err.message ?: "خطا در خروجی پشتیبان.")
                }
            }
        }
    }

    // Zero-permission SAF Open Backup JSON
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use {
                            it.bufferedReader(Charsets.UTF_8).readText()
                        }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    snackbarHostState.showSnackbar("امکان خواندن فایل انتخابی وجود ندارد.")
                } else {
                    pendingRestoreJson = text
                }
            }
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val logoBitmap = remember(state.settings.logoPath) {
        state.settings.logoPath?.let { path ->
            val file = File(path)
            if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            FactorYarTopBar(
                title = "تنظیمات و پشتیبان‌گیری",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showAboutDialog = true }) {
                        Icon(Icons.Default.Info, contentDescription = "درباره برنامه")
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.isBusy) {
                    item {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                // 1. Business Info & Logo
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
                            Text("مشخصات کسب‌وکار و لوگو", style = MaterialTheme.typography.titleMedium)

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (logoBitmap != null) {
                                    Image(
                                        bitmap = logoBitmap.asImageBitmap(),
                                        contentDescription = "لوگوی فعلی",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("لوگو", color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            logoPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (logoBitmap == null) "افزودن لوگو" else "تغییر لوگو")
                                    }
                                    if (logoBitmap != null) {
                                        TextButton(
                                            onClick = viewModel::removeLogo,
                                            modifier = Modifier.align(Alignment.Start)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                            Spacer(Modifier.width(4.dp))
                                            Text("حذف لوگو", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = businessName,
                                onValueChange = { businessName = it },
                                label = { Text("نام کسب‌وکار (سربرگ فاکتور)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("business_name_input")
                            )
                            OutlinedTextField(
                                value = businessPhone,
                                onValueChange = { businessPhone = it },
                                label = { Text("شماره تماس کسب‌وکار") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("business_phone_input")
                            )
                            Button(
                                onClick = { viewModel.saveBusinessInfo(businessName, businessPhone) },
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .testTag("save_business_info_button")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("ذخیره مشخصات")
                            }
                        }
                    }
                }

                // 2. Display & Backup Settings
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("تنظیمات نمایش و پشتیبان خودکار", style = MaterialTheme.typography.titleMedium)

                            SettingsSwitchRow(
                                title = "پشتیبان‌گیری خودکار پس از ثبت یا ویرایش فاکتور",
                                checked = state.settings.autoBackupEnabled,
                                onCheckedChange = {
                                    viewModel.updateDisplaySettings(
                                        autoBackup = it,
                                        showPhone = state.settings.showPhoneOnInvoice,
                                        compactNumbers = state.settings.compactNumbersInCards
                                    )
                                }
                            )
                            HorizontalDivider()
                            SettingsSwitchRow(
                                title = "نمایش شماره تماس کسب‌وکار در فاکتور",
                                checked = state.settings.showPhoneOnInvoice,
                                onCheckedChange = {
                                    viewModel.updateDisplaySettings(
                                        autoBackup = state.settings.autoBackupEnabled,
                                        showPhone = it,
                                        compactNumbers = state.settings.compactNumbersInCards
                                    )
                                }
                            )
                            HorizontalDivider()
                            SettingsSwitchRow(
                                title = "نمایش خلاصه اعداد میلیاردی در کارت‌ها",
                                checked = state.settings.compactNumbersInCards,
                                onCheckedChange = {
                                    viewModel.updateDisplaySettings(
                                        autoBackup = state.settings.autoBackupEnabled,
                                        showPhone = state.settings.showPhoneOnInvoice,
                                        compactNumbers = it
                                    )
                                }
                            )
                        }
                    }
                }

                // 3. Backup & Restore Actions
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
                            Text("پشتیبان‌گیری، انتقال و بازیابی اطلاعات", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "فایل پشتیبان شامل همه محصولات، دسته‌بندی‌ها، مشتریان، فاکتورها، اسناد تجمیعی، تنظیمات و لوگو است.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Button(
                                onClick = viewModel::createManualBackup,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("create_manual_backup_button")
                            ) {
                                Icon(Icons.Default.Backup, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("تهیه نسخه پشتیبان دستی")
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val jDate = JalaliCalendar.today().toStandardString().replace("/", "")
                                        exportBackupLauncher.launch("FactorYar_Backup_$jDate.json")
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("export_backup_button")
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("خروجی فایل")
                                }
                                OutlinedButton(
                                    onClick = {
                                        importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("import_backup_button")
                                ) {
                                    Icon(Icons.Default.UploadFile, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("انتخاب فایل بازیابی")
                                }
                            }
                        }
                    }
                }

                // 4. Backup History List
                if (state.backupHistory.isNotEmpty()) {
                    item {
                        Text(
                            "سوابق نسخه‌های پشتیبان (${PersianNumberUtils.formatLong(state.backupHistory.size.toLong())})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    items(state.backupHistory, key = { it.id }) { entry ->
                        val jDate = JalaliCalendar.timestampToJalali(entry.createdAt)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.type.persianLabel, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${jDate.toPersianString()} • فاکتور: ${PersianNumberUtils.formatLong(entry.invoiceCount.toLong())} • مشتری: ${PersianNumberUtils.formatLong(entry.customerCount.toLong())}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    val file = File(entry.filePath)
                                    if (file.exists()) {
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.fileprovider",
                                            file
                                        )
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "application/json"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(share, "انتقال فایل پشتیبان"))
                                    }
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = "اشتراک‌گذاری پشتیبان")
                                }
                                IconButton(onClick = { confirmingRestoreEntry = entry }) {
                                    Icon(
                                        Icons.Default.Restore,
                                        contentDescription = "بازیابی این نسخه",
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

    confirmingRestoreEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmingRestoreEntry = null },
            title = { Text("تأیید بازیابی اطلاعات") },
            text = {
                Text("پیش از بازیابی این نسخه، از اطلاعات فعلی شما یک نسخه پشتیبان خودکار ذخیره می‌شود تا هیچ داده‌ای از دست نرود. ادامه می‌دهید؟")
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.restoreFromBackupFile(entry.filePath)
                    confirmingRestoreEntry = null
                }) {
                    Text("بازیابی")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingRestoreEntry = null }) { Text("انصراف") }
            }
        )
    }

    pendingRestoreJson?.let { json ->
        AlertDialog(
            onDismissRequest = { pendingRestoreJson = null },
            title = { Text("بازیابی از فایل انتخاب‌شده") },
            text = {
                Text("پیش از جایگزینی اطلاعات با فایل انتخابی، از داده‌های فعلی پشتیبان ایمن تهیه می‌شود. ادامه می‌دهید؟")
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.restoreFromJsonString(json)
                    pendingRestoreJson = null
                }) {
                    Text("تأیید و بازیابی")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreJson = null }) { Text("انصراف") }
            }
        )
    }

    state.restoreSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = viewModel::clearRestoreSummary,
            title = { Text("بازیابی کامل انجام شد") },
            text = {
                Text(
                    "محصولات: ${PersianNumberUtils.formatLong(summary.productsCount.toLong())}\n" +
                        "مشتریان: ${PersianNumberUtils.formatLong(summary.customersCount.toLong())}\n" +
                        "فاکتورها: ${PersianNumberUtils.formatLong(summary.invoicesCount.toLong())}\n" +
                        "اسناد تجمیعی: ${PersianNumberUtils.formatLong(summary.consolidatedCount.toLong())}"
                )
            },
            confirmButton = {
                Button(onClick = viewModel::clearRestoreSummary) { Text("تأیید") }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("درباره فاکتور یار") },
            text = {
                Text(
                    "فاکتور یار (FactorYar)\n" +
                        "نرم‌افزار آفلاین صدور و مدیریت فاکتور فروش با تقویم شمسی و محاسبات دقیق ریالی.\n" +
                        "تمامی اطلاعات به‌صورت محلی و امن روی دستگاه شما نگهداری می‌شوند."
                )
            },
            confirmButton = {
                Button(onClick = { showAboutDialog = false }) { Text("بستن") }
            }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
