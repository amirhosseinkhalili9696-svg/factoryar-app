package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.util.InvoiceLineDraft
import com.example.core.util.JalaliDate
import com.example.core.util.SaleUnit
import com.example.core.util.normalized
import com.example.data.backup.BackupManager
import com.example.data.export.InvoiceDocumentRenderer
import com.example.data.local.FactorYarDatabase
import com.example.data.local.ProductEntity
import com.example.data.repository.FactorYarRepository
import com.example.ui.viewmodel.InvoiceEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomMigrationAndSafetyRobolectricTest {

    private lateinit var context: Context
    private lateinit var tempFiles: MutableList<File>

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        tempFiles = mutableListOf()
    }

    @After
    fun tearDown() {
        tempFiles.forEach { file ->
            file.delete()
            File(file.absolutePath + "-wal").delete()
            File(file.absolutePath + "-shm").delete()
        }
    }

    private fun newDbFile(name: String): File {
        val f = File(context.cacheDir, "${name}_${System.nanoTime()}.db")
        tempFiles += f
        return f
    }

    @Test
    fun `room migration 1 to 2 converts REAL quantity to TEXT and preserves all invoices consolidated records foreign keys and indexes`() = runBlocking {
        val dbFile = newDbFile("migrate_1_to_2")

        // Create authentic Room v1 SQLite database manually with REAL quantity columns
        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL("PRAGMA foreign_keys=ON;")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `Categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `Products` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `categoryId` INTEGER, `unit` TEXT NOT NULL, `defaultPrice` INTEGER NOT NULL, `isActive` INTEGER NOT NULL, `isDeleted` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, FOREIGN KEY(`categoryId`) REFERENCES `Categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_Products_categoryId` ON `Products` (`categoryId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_Products_isDeleted` ON `Products` (`isDeleted`)")

        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `Customers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, `notes` TEXT NOT NULL, `isDeleted` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_Customers_isDeleted` ON `Customers` (`isDeleted`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_Customers_name` ON `Customers` (`name`)")

        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `Invoices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `invoiceNumber` INTEGER NOT NULL, `customerId` INTEGER, `customerNameSnapshot` TEXT NOT NULL, `customerPhoneSnapshot` TEXT NOT NULL, `jalaliYear` INTEGER NOT NULL, `jalaliMonth` INTEGER NOT NULL, `jalaliDay` INTEGER NOT NULL, `epochDay` INTEGER NOT NULL, `totalAmount` INTEGER NOT NULL, `printableNotes` TEXT NOT NULL, `internalNotes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `Customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_Invoices_invoiceNumber` ON `Invoices` (`invoiceNumber`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_Invoices_customerId` ON `Invoices` (`customerId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_Invoices_epochDay` ON `Invoices` (`epochDay`)")

        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `InvoiceItems` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `invoiceId` INTEGER NOT NULL, `productId` INTEGER, `productNameSnapshot` TEXT NOT NULL, `unit` TEXT NOT NULL, `quantity` REAL NOT NULL, `unitPrice` INTEGER NOT NULL, `lineTotal` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, FOREIGN KEY(`invoiceId`) REFERENCES `Invoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`productId`) REFERENCES `Products`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_InvoiceItems_invoiceId` ON `InvoiceItems` (`invoiceId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_InvoiceItems_productId` ON `InvoiceItems` (`productId`)")

        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `ConsolidatedInvoices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `consolidatedNumber` INTEGER NOT NULL, `customerId` INTEGER, `customerNameSnapshot` TEXT NOT NULL, `customerPhoneSnapshot` TEXT NOT NULL, `startEpochDay` INTEGER NOT NULL, `endEpochDay` INTEGER NOT NULL, `startJalali` TEXT NOT NULL, `endJalali` TEXT NOT NULL, `issueEpochDay` INTEGER NOT NULL, `issueJalali` TEXT NOT NULL, `sourceInvoiceIds` TEXT NOT NULL, `sourceInvoiceNumbers` TEXT NOT NULL, `totalAmount` INTEGER NOT NULL, `printableNotes` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `Customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_ConsolidatedInvoices_consolidatedNumber` ON `ConsolidatedInvoices` (`consolidatedNumber`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ConsolidatedInvoices_customerId` ON `ConsolidatedInvoices` (`customerId`)")

        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `ConsolidatedInvoiceItems` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `consolidatedInvoiceId` INTEGER NOT NULL, `productId` INTEGER, `productNameSnapshot` TEXT NOT NULL, `unit` TEXT NOT NULL, `quantity` REAL NOT NULL, `unitPrice` INTEGER NOT NULL, `lineTotal` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, FOREIGN KEY(`consolidatedInvoiceId`) REFERENCES `ConsolidatedInvoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`productId`) REFERENCES `Products`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ConsolidatedInvoiceItems_consolidatedInvoiceId` ON `ConsolidatedInvoiceItems` (`consolidatedInvoiceId`)")
        rawDb.execSQL("CREATE INDEX IF NOT EXISTS `index_ConsolidatedInvoiceItems_productId` ON `ConsolidatedInvoiceItems` (`productId`)")

        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `AppSettings` (`id` INTEGER NOT NULL, `businessName` TEXT NOT NULL, `businessPhone` TEXT NOT NULL, `logoPath` TEXT, `nextInvoiceNumber` INTEGER NOT NULL, `nextConsolidatedNumber` INTEGER NOT NULL, `autoBackupEnabled` INTEGER NOT NULL, `showPhoneOnInvoice` INTEGER NOT NULL, `compactNumbersInCards` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        rawDb.execSQL("CREATE TABLE IF NOT EXISTS `BackupHistory` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fileName` TEXT NOT NULL, `filePath` TEXT NOT NULL, `type` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `invoiceCount` INTEGER NOT NULL, `customerCount` INTEGER NOT NULL, `productCount` INTEGER NOT NULL)")

        // Seed v1 records
        rawDb.execSQL("INSERT INTO Categories (id, name, createdAt) VALUES (1, 'خشکبار', 1000)")
        rawDb.execSQL("INSERT INTO Products (id, name, categoryId, unit, defaultPrice, isActive, isDeleted, createdAt, updatedAt) VALUES (1, 'پسته', 1, 'KILOGRAM', 8000000, 1, 0, 1000, 1000)")
        rawDb.execSQL("INSERT INTO Products (id, name, categoryId, unit, defaultPrice, isActive, isDeleted, createdAt, updatedAt) VALUES (2, 'زعفران', 1, 'GRAM', 10000000, 1, 0, 1000, 1000)")
        rawDb.execSQL("INSERT INTO Customers (id, name, phone, notes, isDeleted, createdAt, updatedAt) VALUES (1, 'مشتری قدیمی', '09121111111', '', 0, 1000, 1000)")
        rawDb.execSQL("INSERT INTO Invoices (id, invoiceNumber, customerId, customerNameSnapshot, customerPhoneSnapshot, jalaliYear, jalaliMonth, jalaliDay, epochDay, totalAmount, printableNotes, internalNotes, createdAt, updatedAt) VALUES (1, 1, 1, 'مشتری قدیمی', '09121111111', 1405, 1, 1, 20533, 20500000, 'قدیمی', '', 1000, 1000)")
        rawDb.execSQL("INSERT INTO InvoiceItems (id, invoiceId, productId, productNameSnapshot, unit, quantity, unitPrice, lineTotal, sortOrder) VALUES (1, 1, 1, 'پسته', 'KILOGRAM', 2.375, 8000000, 19000000, 0)")
        rawDb.execSQL("INSERT INTO InvoiceItems (id, invoiceId, productId, productNameSnapshot, unit, quantity, unitPrice, lineTotal, sortOrder) VALUES (2, 1, 2, 'زعفران', 'GRAM', 150.0, 10000000, 1500000, 1)")
        rawDb.execSQL("INSERT INTO ConsolidatedInvoices (id, consolidatedNumber, customerId, customerNameSnapshot, customerPhoneSnapshot, startEpochDay, endEpochDay, startJalali, endJalali, issueEpochDay, issueJalali, sourceInvoiceIds, sourceInvoiceNumbers, totalAmount, printableNotes, createdAt) VALUES (1, 1, 1, 'مشتری قدیمی', '09121111111', 20533, 20533, '1405/01/01', '1405/01/01', 20533, '1405/01/01', '1', '1', 19000000, '', 1000)")
        rawDb.execSQL("INSERT INTO ConsolidatedInvoiceItems (id, consolidatedInvoiceId, productId, productNameSnapshot, unit, quantity, unitPrice, lineTotal, sortOrder) VALUES (1, 1, 1, 'پسته', 'KILOGRAM', 2.375, 8000000, 19000000, 0)")
        rawDb.execSQL("INSERT INTO AppSettings (id, businessName, businessPhone, logoPath, nextInvoiceNumber, nextConsolidatedNumber, autoBackupEnabled, showPhoneOnInvoice, compactNumbersInCards) VALUES (1, 'مزه‌باز', '', NULL, 2, 2, 1, 1, 0)")
        rawDb.version = 1
        rawDb.close()

        // Open with Room v2 + MIGRATION_1_2 (Room runs full schema validation!)
        val migratedDb = Room.databaseBuilder(context, FactorYarDatabase::class.java, dbFile.absolutePath)
            .addMigrations(FactorYarDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        val migratedInvoice = migratedDb.invoiceDao().getInvoiceWithItems(1L)
        assertNotNull(migratedInvoice)
        assertEquals(2, migratedInvoice!!.items.size)
        assertEquals("2.375", migratedInvoice.items[0].quantity.normalized().toPlainString())
        assertEquals("150", migratedInvoice.items[1].quantity.normalized().toPlainString())
        assertEquals(20_500_000L, migratedInvoice.invoice.totalAmount)

        val migratedConsolidated = migratedDb.consolidatedInvoiceDao().getAllSnapshot()
        assertEquals(1, migratedConsolidated.size)
        val migratedConsItems = migratedDb.consolidatedInvoiceDao().getAllItemsSnapshot()
        assertEquals(1, migratedConsItems.size)
        assertEquals("2.375", migratedConsItems[0].quantity.normalized().toPlainString())

        // Verify PRAGMA foreign_key_check has zero errors
        migratedDb.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use { cursor ->
            assertEquals(0, cursor.count)
        }

        // Verify writing new BigDecimal item works seamlessly after migration
        val repo = FactorYarRepository(migratedDb, BackupManager(context, migratedDb))
        val customer = migratedDb.customerDao().getById(1L)!!
        val savedNew = repo.saveNewInvoice(
            customer = customer,
            date = JalaliDate(1405, 1, 2),
            lines = listOf(InvoiceLineDraft("n1", 1L, "پسته", SaleUnit.KILOGRAM, BigDecimal("0.1"), 8_000_000L)),
            printableNotes = "",
            internalNotes = ""
        ).getOrThrow()
        assertEquals(2, savedNew.invoice.invoiceNumber)
        assertEquals(800_000L, savedNew.invoice.totalAmount)

        migratedDb.close()
    }

    @Test
    fun `legacy v1 numeric json backup restores accurately into v2 BigDecimal database`() = runBlocking {
        val dbFile = newDbFile("backup_v1_compat")
        val db = Room.databaseBuilder(context, FactorYarDatabase::class.java, dbFile.absolutePath)
            .addMigrations(FactorYarDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        val backupManager = BackupManager(context, db)
        val repo = FactorYarRepository(db, backupManager)

        val legacyV1Json = """
            {
              "app": "FactorYar",
              "schemaVersion": 1,
              "exportedAt": 1700000000000,
              "settings": {
                "businessName": "مزه‌باز",
                "businessPhone": "02112345",
                "nextInvoiceNumber": 2,
                "nextConsolidatedNumber": 1,
                "autoBackupEnabled": false,
                "showPhoneOnInvoice": true,
                "compactNumbersInCards": false
              },
              "logoBase64": null,
              "categories": [{"id": 1, "name": "خوراکی", "createdAt": 1000}],
              "products": [{
                "id": 1, "name": "سالاد", "categoryId": 1, "unit": "KILOGRAM",
                "defaultPrice": 450000, "isActive": true, "isDeleted": false,
                "createdAt": 1000, "updatedAt": 1000
              }],
              "customers": [{
                "id": 1, "name": "مشتری ۱", "phone": "0912", "notes": "",
                "isDeleted": false, "createdAt": 1000, "updatedAt": 1000
              }],
              "invoices": [{
                "id": 1, "invoiceNumber": 1, "customerId": 1,
                "customerNameSnapshot": "مشتری ۱", "customerPhoneSnapshot": "0912",
                "jalaliYear": 1405, "jalaliMonth": 1, "jalaliDay": 5, "epochDay": 20537,
                "totalAmount": 1068750, "printableNotes": "", "internalNotes": "",
                "createdAt": 1000, "updatedAt": 1000
              }],
              "invoiceItems": [{
                "id": 1, "invoiceId": 1, "productId": 1,
                "productNameSnapshot": "سالاد", "unit": "KILOGRAM",
                "quantity": 2.375, "unitPrice": 450000, "lineTotal": 1068750, "sortOrder": 0
              }],
              "consolidatedInvoices": [],
              "consolidatedInvoiceItems": []
            }
        """.trimIndent()

        val summary = backupManager.restoreFromJsonString(legacyV1Json).getOrThrow()
        assertEquals(1, summary.invoicesCount)
        val restored = repo.getInvoiceWithItems(1L)!!
        assertEquals("2.375", restored.items[0].quantity.normalized().toPlainString())

        // Invalid NaN/negative backup must fail cleanly
        val badNaN = legacyV1Json.replace("2.375", "\"NaN\"")
        assertTrue(backupManager.restoreFromJsonString(badNaN).isFailure)

        db.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `repository and ViewModel handle overflow and invalid inputs gracefully without crashing`() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val dbFile = newDbFile("overflow_safety")
            val db = Room.databaseBuilder(context, FactorYarDatabase::class.java, dbFile.absolutePath)
                .addMigrations(FactorYarDatabase.MIGRATION_1_2)
                .allowMainThreadQueries()
                .build()
            val backupManager = BackupManager(context, db)
            val repo = FactorYarRepository(db, backupManager)
            val renderer = InvoiceDocumentRenderer(context)
            val editorVm = InvoiceEditorViewModel(repo, renderer)

            val cust = repo.addCustomer("آزمایش سرریز", "0912", "").getOrThrow()
            val prod = ProductEntity(
                id = 10L,
                name = "کالای گران",
                categoryId = null,
                unit = SaleUnit.KILOGRAM,
                defaultPrice = 100_000_000_000L
            )

            // Add normal line first
            editorVm.addProductLine(prod, BigDecimal("1"), 500_000L)
            val afterAdd = withTimeout(10_000L) {
                editorVm.uiState.first { it.lines.size == 1 }
            }
            assertEquals(1, afterAdd.lines.size)

            // Attempt to add overflowing line via ViewModel: must not crash & must set Persian errorMessage, keeping existing line intact
            editorVm.addProductLine(prod, BigDecimal("999999999"), 100_000_000_000L)
            val afterOverflow = withTimeout(10_000L) {
                editorVm.uiState.first { it.errorMessage != null }
            }
            assertEquals(1, afterOverflow.lines.size)
            assertNotNull(afterOverflow.errorMessage)

            // Attempt to save overflowing invoice via Repository directly: must return Result.failure and keep invoice sequence untouched
            val saveFail = repo.saveNewInvoice(
                customer = cust,
                date = JalaliDate(1405, 1, 1),
                lines = listOf(
                    InvoiceLineDraft("1", 10L, "کالای گران", SaleUnit.KILOGRAM, BigDecimal("999999999"), 100_000_000_000L)
                ),
                printableNotes = "",
                internalNotes = ""
            )
            assertTrue(saveFail.isFailure)
            assertEquals(1, repo.ensureSettings().nextInvoiceNumber)
            assertEquals(0, repo.invoices.first().size)

            db.close()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
