package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CategoryEntity::class,
        ProductEntity::class,
        CustomerEntity::class,
        InvoiceEntity::class,
        InvoiceItemEntity::class,
        ConsolidatedInvoiceEntity::class,
        ConsolidatedInvoiceItemEntity::class,
        AppSettingsEntity::class,
        BackupHistoryEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(FactorYarConverters::class)
abstract class FactorYarDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun productDao(): ProductDao
    abstract fun customerDao(): CustomerDao
    abstract fun invoiceDao(): InvoiceDao
    abstract fun consolidatedInvoiceDao(): ConsolidatedInvoiceDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun backupHistoryDao(): BackupHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: FactorYarDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Rebuild InvoiceItems with quantity TEXT NOT NULL preserving all existing rows
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `InvoiceItems_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `invoiceId` INTEGER NOT NULL,
                        `productId` INTEGER,
                        `productNameSnapshot` TEXT NOT NULL,
                        `unit` TEXT NOT NULL,
                        `quantity` TEXT NOT NULL,
                        `unitPrice` INTEGER NOT NULL,
                        `lineTotal` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        FOREIGN KEY(`invoiceId`) REFERENCES `Invoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`productId`) REFERENCES `Products`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `InvoiceItems_new` (
                        `id`, `invoiceId`, `productId`, `productNameSnapshot`, `unit`,
                        `quantity`, `unitPrice`, `lineTotal`, `sortOrder`
                    )
                    SELECT
                        `id`, `invoiceId`, `productId`, `productNameSnapshot`, `unit`,
                        CAST(`quantity` AS TEXT), `unitPrice`, `lineTotal`, `sortOrder`
                    FROM `InvoiceItems`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `InvoiceItems`")
                db.execSQL("ALTER TABLE `InvoiceItems_new` RENAME TO `InvoiceItems`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_InvoiceItems_invoiceId` ON `InvoiceItems` (`invoiceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_InvoiceItems_productId` ON `InvoiceItems` (`productId`)")

                // Rebuild ConsolidatedInvoiceItems with quantity TEXT NOT NULL preserving all existing rows
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ConsolidatedInvoiceItems_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `consolidatedInvoiceId` INTEGER NOT NULL,
                        `productId` INTEGER,
                        `productNameSnapshot` TEXT NOT NULL,
                        `unit` TEXT NOT NULL,
                        `quantity` TEXT NOT NULL,
                        `unitPrice` INTEGER NOT NULL,
                        `lineTotal` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        FOREIGN KEY(`consolidatedInvoiceId`) REFERENCES `ConsolidatedInvoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`productId`) REFERENCES `Products`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `ConsolidatedInvoiceItems_new` (
                        `id`, `consolidatedInvoiceId`, `productId`, `productNameSnapshot`, `unit`,
                        `quantity`, `unitPrice`, `lineTotal`, `sortOrder`
                    )
                    SELECT
                        `id`, `consolidatedInvoiceId`, `productId`, `productNameSnapshot`, `unit`,
                        CAST(`quantity` AS TEXT), `unitPrice`, `lineTotal`, `sortOrder`
                    FROM `ConsolidatedInvoiceItems`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `ConsolidatedInvoiceItems`")
                db.execSQL("ALTER TABLE `ConsolidatedInvoiceItems_new` RENAME TO `ConsolidatedInvoiceItems`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ConsolidatedInvoiceItems_consolidatedInvoiceId` ON `ConsolidatedInvoiceItems` (`consolidatedInvoiceId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ConsolidatedInvoiceItems_productId` ON `ConsolidatedInvoiceItems` (`productId`)"
                )
            }
        }

        fun getInstance(context: Context): FactorYarDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    FactorYarDatabase::class.java,
                    "factoryar_database.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
