package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.util.InvoiceLineDraft
import com.example.core.util.JalaliDate
import com.example.core.util.SaleUnit
import com.example.core.util.normalized
import com.example.data.backup.BackupManager
import com.example.data.export.InvoiceDocumentRenderer
import com.example.data.export.PrintableInvoiceDocument
import com.example.data.local.BackupType
import com.example.data.local.FactorYarDatabase
import com.example.data.repository.FactorYarRepository
import com.example.ui.screens.HomeScreen
import com.example.ui.theme.FactorYarTheme
import com.example.ui.viewmodel.HomeViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FactorYarIntegrationRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var database: FactorYarDatabase
    private lateinit var backupManager: BackupManager
    private lateinit var repository: FactorYarRepository
    private lateinit var renderer: InvoiceDocumentRenderer

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        dbFile = File(context.cacheDir, "test_factoryar_${System.nanoTime()}.db")
        database = openDiskDatabase()
        backupManager = BackupManager(context, database)
        repository = FactorYarRepository(database, backupManager)
        renderer = InvoiceDocumentRenderer(context)
    }

    private fun openDiskDatabase(): FactorYarDatabase {
        return Room.databaseBuilder(context, FactorYarDatabase::class.java, dbFile.absolutePath)
            .addMigrations(FactorYarDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        if (::database.isInitialized && database.isOpen) {
            database.close()
        }
        dbFile.delete()
        File(dbFile.absolutePath + "-wal").delete()
        File(dbFile.absolutePath + "-shm").delete()
    }

    @Test
    fun `initial database is completely empty with default business name Mazebaz`() = runBlocking {
        val settings = repository.ensureSettings()
        assertEquals("مزه‌باز", settings.businessName)
        assertEquals(1, settings.nextInvoiceNumber)
        assertTrue(repository.allProducts.firstOrNullSafe().isEmpty())
        assertTrue(repository.customers.first().isEmpty())
        assertTrue(repository.invoices.first().isEmpty())
        assertTrue(repository.categories.first().isEmpty())
    }

    @Test
    fun `home screen displays all 6 primary buttons and empty state zero sales`() {
        val vm = HomeViewModel(repository)
        composeTestRule.setContent {
            FactorYarTheme {
                HomeScreen(
                    viewModel = vm,
                    onNewInvoice = {},
                    onPreviousInvoices = {},
                    onCustomers = {},
                    onProducts = {},
                    onReports = {},
                    onSettings = {},
                    onConsolidatedInvoice = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("home_new_invoice_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_previous_invoices_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_customers_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_products_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_reports_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_settings_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("۰ ریال").assertIsDisplayed()
    }

    @Test
    fun `full end to end invoice lifecycle with BigDecimal quantities - pricing consolidation pdf png backup restore reopen`() = runBlocking {
        // 1. Create categories and prevent deleting category with dependent product
        val catId = repository.addCategory("سالاد و پیش‌غذا").getOrThrow()
        val emptyCatId = repository.addCategory("دسته خالی").getOrThrow()

        val saladId = repository.addProduct("سالاد سزار", catId, SaleUnit.KILOGRAM, 450_000L, true).getOrThrow()
        val spiceId = repository.addProduct("ادویه مخصوص", catId, SaleUnit.GRAM, 450_000L, true).getOrThrow()
        val boxId = repository.addProduct("بسته‌بندی ویژه", catId, SaleUnit.PIECE, 25_000L, true).getOrThrow()

        val catWithProd = repository.categories.first().first { it.id == catId }
        val emptyCat = repository.categories.first().first { it.id == emptyCatId }
        assertTrue(repository.deleteCategory(emptyCat).isSuccess)
        assertTrue(repository.deleteCategory(catWithProd).isFailure)

        // 2. Edit product
        val spiceProduct = database.productDao().getById(spiceId)!!
        repository.updateProduct(spiceProduct, "ادویه مخصوص مزه‌باز", catId, SaleUnit.GRAM, 450_000L, true).getOrThrow()

        // 3. Register customer
        val customer = repository.addCustomer("فروشگاه نمونه", "09120000000", "مشتری ویژه").getOrThrow()

        // 4. Issue invoice #1 with decimal merge (0.1 + 1.125 = 1.225 kg) + 150g + piece + internal note
        val date1 = JalaliDate(1405, 1, 5)
        val inv1 = repository.saveNewInvoice(
            customer = customer,
            date = date1,
            lines = listOf(
                InvoiceLineDraft("1", saladId, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("0.1"), 450_000L),
                InvoiceLineDraft("2", saladId, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("1.125"), 450_000L), // merges -> 1.225 kg = 551,250 Rial
                InvoiceLineDraft("3", spiceId, "ادویه مخصوص مزه‌باز", SaleUnit.GRAM, BigDecimal("150"), 450_000L), // 67,500 Rial
                InvoiceLineDraft("4", boxId, "بسته‌بندی ویژه", SaleUnit.PIECE, BigDecimal("2"), 25_000L) // 50,000 Rial
            ),
            printableNotes = "تحویل درب مغازه",
            internalNotes = "سود محرمانه داخلی"
        ).getOrThrow()

        assertEquals(1, inv1.invoice.invoiceNumber)
        assertEquals(3, inv1.items.size)
        // 551,250 + 67,500 + 50,000 = 668,750
        assertEquals(668_750L, inv1.invoice.totalAmount)
        assertEquals("1.225", inv1.items.first { it.unit == SaleUnit.KILOGRAM }.quantity.normalized().toPlainString())

        // 5. Verify changing product default price later does NOT affect invoice #1
        val saladProduct = database.productDao().getById(saladId)!!
        repository.updateProduct(saladProduct, "سالاد سزار", catId, SaleUnit.KILOGRAM, 600_000L, true).getOrThrow()
        val fetchedInv1 = repository.getInvoiceWithItems(inv1.invoice.id)!!
        assertEquals(668_750L, fetchedInv1.invoice.totalAmount)

        // 6. Issue invoice #2 in same range with same and different prices
        val inv2 = repository.saveNewInvoice(
            customer = customer,
            date = JalaliDate(1405, 1, 10),
            lines = listOf(
                InvoiceLineDraft("a", saladId, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("2.375"), 450_000L),
                InvoiceLineDraft("b", saladId, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("0.25"), 500_000L)
            ),
            printableNotes = "",
            internalNotes = ""
        ).getOrThrow()
        assertEquals(2, inv2.invoice.invoiceNumber)
        // 2.375 * 450,000 = 1,068,750; 0.25 * 500,000 = 125,000; sum = 1,193,750
        assertEquals(1_193_750L, inv2.invoice.totalAmount)

        // 7. Edit invoice #2 and verify recalculation
        val editedInv2 = repository.updateExistingInvoice(
            invoiceId = inv2.invoice.id,
            customer = customer,
            date = JalaliDate(1405, 1, 11),
            lines = listOf(
                InvoiceLineDraft("a", saladId, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("2.375"), 450_000L),
                InvoiceLineDraft("b", saladId, "سالاد سزار", SaleUnit.KILOGRAM, BigDecimal("1.5"), 500_000L)
            ),
            printableNotes = "اصلاح شد",
            internalNotes = "یادداشت ویرایش"
        ).getOrThrow()
        // 1,068,750 + 750,000 = 1,818,750
        assertEquals(1_818_750L, editedInv2.invoice.totalAmount)

        // 8. Consolidate customer invoices between 1405/01/01 and 1405/01/15
        val consolidated = repository.saveConsolidatedInvoice(
            customer = customer,
            startDate = JalaliDate(1405, 1, 1),
            endDate = JalaliDate(1405, 1, 15),
            printableNotes = "صورت‌حساب نیمه اول فروردین"
        ).getOrThrow()

        // سالاد سزار @ 450k: 1.225 + 2.375 = 3.6 kg (1,620,000); @500k: 1.5 kg (750,000); spice: 150g (67,500); box: 2 (50,000)
        assertEquals(4, consolidated.items.size)
        val salad450Row = consolidated.items.first { it.unitPrice == 450_000L && it.unit == SaleUnit.KILOGRAM }
        assertEquals("3.6", salad450Row.quantity.normalized().toPlainString())
        assertEquals(2_487_500L, consolidated.consolidatedInvoice.totalAmount)
        // Original invoices remain intact
        assertEquals(2, repository.invoices.first().size)

        // 9. PDF & PNG Export + verify internalNotes never appears in printable document
        val settings = repository.ensureSettings()
        val printableInv = PrintableInvoiceDocument.fromInvoice(fetchedInv1, settings)
        assertEquals("تحویل درب مغازه", printableInv.printableNotes)
        assertFalse(printableInv.printableNotes.contains("محرمانه"))

        val pdfFile = renderer.exportPdf(printableInv).getOrThrow()
        assertTrue(pdfFile.exists() && pdfFile.length() > 500)
        assertEquals("FactorYar_Invoice_0001.pdf", pdfFile.name)
        val pdfHeader = pdfFile.readBytes().take(4).toByteArray().decodeToString()
        assertEquals("%PDF", pdfHeader)

        val pngFile = renderer.exportPng(printableInv).getOrThrow()
        assertTrue(pngFile.exists() && pngFile.length() > 500)
        assertEquals("FactorYar_Invoice_0001.png", pngFile.name)

        val printableCons = PrintableInvoiceDocument.fromConsolidated(consolidated, settings)
        val consPdf = renderer.exportPdf(printableCons).getOrThrow()
        assertEquals("FactorYar_Consolidated_0001.pdf", consPdf.name)
        assertTrue(consPdf.exists() && consPdf.length() > 500)

        // 10. Delete invoice #2 and ensure next invoice gets #3 (never reuses #2)
        repository.deleteInvoice(inv2.invoice.id)
        val inv3 = repository.saveNewInvoice(
            customer = customer,
            date = JalaliDate(1405, 1, 12),
            lines = listOf(InvoiceLineDraft("x", boxId, "بسته‌بندی ویژه", SaleUnit.PIECE, BigDecimal("1"), 25_000L)),
            printableNotes = "",
            internalNotes = ""
        ).getOrThrow()
        assertEquals(3, inv3.invoice.invoiceNumber)

        // 11. Manual backup, modify data, reject invalid backup, then restore valid backup
        val backupEntry = backupManager.createBackup(BackupType.MANUAL).getOrThrow()
        val backupText = File(backupEntry.filePath).readText()
        assertTrue(backupText.contains("\"schemaVersion\": 2"))
        assertTrue(backupText.contains("\"1.225\""))

        // Delete invoice #3 after backup
        repository.deleteInvoice(inv3.invoice.id)
        assertEquals(1, repository.invoices.first().size)

        // Corrupt backup must fail without touching current DB
        val corruptRes = backupManager.restoreFromJsonString("""{"app":"OtherApp"}""")
        assertTrue(corruptRes.isFailure)
        assertEquals(1, repository.invoices.first().size)

        // Restore valid backup -> invoice #3 comes back and decimal 1.225 is intact!
        val restoreRes = backupManager.restoreFromFile(File(backupEntry.filePath)).getOrThrow()
        assertEquals(2, restoreRes.invoicesCount)
        assertEquals(2, repository.invoices.first().size)
        val restoredInv1 = repository.getInvoiceWithItems(inv1.invoice.id)!!
        assertEquals("1.225", restoredInv1.items.first { it.unit == SaleUnit.KILOGRAM }.quantity.normalized().toPlainString())
        val history = repository.backupHistory.first()
        assertTrue(history.any { it.type == BackupType.PRE_RESTORE })

        // 12. Simulate closing and reopening the app (new Room instance on same file)
        database.close()
        val reopenedDb = openDiskDatabase()
        val reopenedRepo = FactorYarRepository(reopenedDb, BackupManager(context, reopenedDb))
        val persistedInvoices = reopenedRepo.invoices.first()
        assertEquals(2, persistedInvoices.size)
        val persistedInv1 = reopenedRepo.getInvoiceWithItems(inv1.invoice.id)!!
        assertEquals("1.225", persistedInv1.items.first { it.unit == SaleUnit.KILOGRAM }.quantity.normalized().toPlainString())
        val reopenedSettings = reopenedRepo.ensureSettings()
        assertTrue(reopenedSettings.nextInvoiceNumber >= 4)
        reopenedDb.close()
    }

    private suspend fun kotlinx.coroutines.flow.Flow<List<com.example.data.local.ProductWithCategory>>.firstOrNullSafe() =
        this.first()
}
