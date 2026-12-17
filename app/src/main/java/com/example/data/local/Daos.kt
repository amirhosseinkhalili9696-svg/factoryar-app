package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM Categories ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM Categories ORDER BY id ASC")
    suspend fun getAllSnapshot(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Update
    suspend fun update(category: CategoryEntity)

    @Delete
    suspend fun delete(category: CategoryEntity)

    @Query("DELETE FROM Categories")
    suspend fun deleteAll()
}

@Dao
interface ProductDao {
    @Transaction
    @Query("SELECT * FROM Products WHERE isDeleted = 0 ORDER BY isActive DESC, name COLLATE NOCASE ASC")
    fun observeAllProducts(): Flow<List<ProductWithCategory>>

    @Transaction
    @Query("SELECT * FROM Products WHERE isDeleted = 0 AND isActive = 1 ORDER BY name COLLATE NOCASE ASC")
    fun observeActiveProducts(): Flow<List<ProductWithCategory>>

    @Query("SELECT * FROM Products ORDER BY id ASC")
    suspend fun getAllRawSnapshot(): List<ProductEntity>

    @Query("SELECT COUNT(*) FROM Products WHERE categoryId = :categoryId AND isDeleted = 0")
    suspend fun countNonDeletedByCategory(categoryId: Long): Int

    @Query("UPDATE Products SET categoryId = NULL WHERE categoryId = :categoryId AND isDeleted = 1")
    suspend fun detachDeletedFromCategory(categoryId: Long)

    @Query("SELECT * FROM Products WHERE id = :id")
    suspend fun getById(id: Long): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(product: ProductEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(products: List<ProductEntity>)

    @Update
    suspend fun update(product: ProductEntity)

    @Query("UPDATE Products SET isActive = :isActive, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setActive(id: Long, isActive: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE Products SET isDeleted = 1, isActive = 0, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM Products")
    suspend fun deleteAll()
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM Customers WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE ASC")
    fun observeAllCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM Customers ORDER BY id ASC")
    suspend fun getAllRawSnapshot(): List<CustomerEntity>

    @Query("SELECT * FROM Customers WHERE id = :id")
    suspend fun getById(id: Long): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(customer: CustomerEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(customers: List<CustomerEntity>)

    @Update
    suspend fun update(customer: CustomerEntity)

    @Query("UPDATE Customers SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM Customers")
    suspend fun deleteAll()
}

@Dao
interface InvoiceDao {
    @Transaction
    @Query("SELECT * FROM Invoices ORDER BY epochDay DESC, invoiceNumber DESC")
    fun observeAllInvoicesWithItems(): Flow<List<InvoiceWithItems>>

    @Transaction
    @Query("SELECT * FROM Invoices WHERE customerId = :customerId ORDER BY epochDay DESC, invoiceNumber DESC")
    fun observeCustomerInvoices(customerId: Long): Flow<List<InvoiceWithItems>>

    @Transaction
    @Query("SELECT * FROM Invoices WHERE id = :invoiceId")
    fun observeInvoiceWithItems(invoiceId: Long): Flow<InvoiceWithItems?>

    @Transaction
    @Query("SELECT * FROM Invoices WHERE id = :invoiceId")
    suspend fun getInvoiceWithItems(invoiceId: Long): InvoiceWithItems?

    @Transaction
    @Query(
        "SELECT * FROM Invoices WHERE customerId = :customerId AND epochDay BETWEEN :startEpochDay AND :endEpochDay ORDER BY epochDay ASC, invoiceNumber ASC"
    )
    suspend fun getCustomerInvoicesInRange(
        customerId: Long,
        startEpochDay: Long,
        endEpochDay: Long
    ): List<InvoiceWithItems>

    @Query("SELECT * FROM Invoices ORDER BY id ASC")
    suspend fun getAllInvoicesSnapshot(): List<InvoiceEntity>

    @Query("SELECT * FROM InvoiceItems ORDER BY id ASC")
    suspend fun getAllInvoiceItemsSnapshot(): List<InvoiceItemEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInvoice(invoice: InvoiceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllInvoices(invoices: List<InvoiceEntity>)

    @Update
    suspend fun updateInvoice(invoice: InvoiceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<InvoiceItemEntity>)

    @Query("DELETE FROM InvoiceItems WHERE invoiceId = :invoiceId")
    suspend fun deleteItemsByInvoiceId(invoiceId: Long)

    @Query("DELETE FROM Invoices WHERE id = :invoiceId")
    suspend fun deleteInvoiceById(invoiceId: Long)

    @Query("DELETE FROM InvoiceItems")
    suspend fun deleteAllItems()

    @Query("DELETE FROM Invoices")
    suspend fun deleteAllInvoices()
}

@Dao
interface ConsolidatedInvoiceDao {
    @Transaction
    @Query("SELECT * FROM ConsolidatedInvoices ORDER BY createdAt DESC, consolidatedNumber DESC")
    fun observeAll(): Flow<List<ConsolidatedInvoiceWithItems>>

    @Transaction
    @Query("SELECT * FROM ConsolidatedInvoices WHERE id = :id")
    suspend fun getById(id: Long): ConsolidatedInvoiceWithItems?

    @Query("SELECT * FROM ConsolidatedInvoices ORDER BY id ASC")
    suspend fun getAllSnapshot(): List<ConsolidatedInvoiceEntity>

    @Query("SELECT * FROM ConsolidatedInvoiceItems ORDER BY id ASC")
    suspend fun getAllItemsSnapshot(): List<ConsolidatedInvoiceItemEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertConsolidated(entity: ConsolidatedInvoiceEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllConsolidated(list: List<ConsolidatedInvoiceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ConsolidatedInvoiceItemEntity>)

    @Query("DELETE FROM ConsolidatedInvoices WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM ConsolidatedInvoiceItems")
    suspend fun deleteAllItems()

    @Query("DELETE FROM ConsolidatedInvoices")
    suspend fun deleteAll()
}

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM AppSettings WHERE id = 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM AppSettings WHERE id = 1")
    suspend fun getSettings(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: AppSettingsEntity)

    @Query("UPDATE AppSettings SET nextInvoiceNumber = nextInvoiceNumber + 1 WHERE id = 1")
    suspend fun incrementNextInvoiceNumber()

    @Query("UPDATE AppSettings SET nextConsolidatedNumber = nextConsolidatedNumber + 1 WHERE id = 1")
    suspend fun incrementNextConsolidatedNumber()
}

@Dao
interface BackupHistoryDao {
    @Query("SELECT * FROM BackupHistory ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BackupHistoryEntity>>

    @Query("SELECT * FROM BackupHistory ORDER BY createdAt DESC")
    suspend fun getAllSnapshot(): List<BackupHistoryEntity>

    @Query("SELECT * FROM BackupHistory WHERE type = 'AUTO' ORDER BY createdAt DESC")
    suspend fun getAutoBackupsDesc(): List<BackupHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: BackupHistoryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<BackupHistoryEntity>)

    @Query("DELETE FROM BackupHistory WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM BackupHistory")
    suspend fun deleteAll()
}
