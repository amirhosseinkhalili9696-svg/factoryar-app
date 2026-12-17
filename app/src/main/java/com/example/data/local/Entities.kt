package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import androidx.room.TypeConverter
import com.example.core.util.SaleUnit
import com.example.core.util.normalized
import java.math.BigDecimal

enum class BackupType(val persianLabel: String) {
    AUTO("پشتیبان خودکار"),
    MANUAL("پشتیبان دستی"),
    PRE_RESTORE("پشتیبان پیش از بازیابی");

    companion object {
        fun fromName(name: String): BackupType =
            entries.firstOrNull { it.name == name } ?: MANUAL
    }
}

class FactorYarConverters {
    @TypeConverter
    fun fromSaleUnit(unit: SaleUnit): String = unit.name

    @TypeConverter
    fun toSaleUnit(value: String): SaleUnit = SaleUnit.fromName(value)

    @TypeConverter
    fun fromBackupType(type: BackupType): String = type.name

    @TypeConverter
    fun toBackupType(value: String): BackupType = BackupType.fromName(value)

    @TypeConverter
    fun fromBigDecimal(value: BigDecimal): String = value.normalized().toPlainString()

    @TypeConverter
    fun toBigDecimal(value: String): BigDecimal {
        val clean = value.trim()
        if (clean.isEmpty() ||
            clean.equals("NaN", ignoreCase = true) ||
            clean.contains("Infinity", ignoreCase = true)
        ) {
            throw IllegalArgumentException("مقدار ذخیره شده در پایگاه داده نامعتبر است.")
        }
        return BigDecimal(clean).normalized()
    }
}

@Entity(tableName = "Categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "Products",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("categoryId"), Index("isDeleted")]
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryId: Long?,
    val unit: SaleUnit,
    val defaultPrice: Long,
    val isActive: Boolean = true,
    val isDeleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "Customers",
    indices = [Index("isDeleted"), Index("name")]
)
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val notes: String = "",
    val isDeleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "Invoices",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["invoiceNumber"], unique = true),
        Index("customerId"),
        Index("epochDay")
    ]
)
data class InvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNumber: Int,
    val customerId: Long?,
    val customerNameSnapshot: String,
    val customerPhoneSnapshot: String,
    val jalaliYear: Int,
    val jalaliMonth: Int,
    val jalaliDay: Int,
    val epochDay: Long,
    val totalAmount: Long,
    val printableNotes: String = "",
    val internalNotes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "InvoiceItems",
    foreignKeys = [
        ForeignKey(
            entity = InvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoiceId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("invoiceId"), Index("productId")]
)
data class InvoiceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceId: Long,
    val productId: Long?,
    val productNameSnapshot: String,
    val unit: SaleUnit,
    val quantity: BigDecimal,
    val unitPrice: Long,
    val lineTotal: Long,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "ConsolidatedInvoices",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["consolidatedNumber"], unique = true),
        Index("customerId")
    ]
)
data class ConsolidatedInvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val consolidatedNumber: Int,
    val customerId: Long?,
    val customerNameSnapshot: String,
    val customerPhoneSnapshot: String,
    val startEpochDay: Long,
    val endEpochDay: Long,
    val startJalali: String,
    val endJalali: String,
    val issueEpochDay: Long,
    val issueJalali: String,
    val sourceInvoiceIds: String,
    val sourceInvoiceNumbers: String,
    val totalAmount: Long,
    val printableNotes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ConsolidatedInvoiceItems",
    foreignKeys = [
        ForeignKey(
            entity = ConsolidatedInvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["consolidatedInvoiceId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("consolidatedInvoiceId"), Index("productId")]
)
data class ConsolidatedInvoiceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val consolidatedInvoiceId: Long,
    val productId: Long?,
    val productNameSnapshot: String,
    val unit: SaleUnit,
    val quantity: BigDecimal,
    val unitPrice: Long,
    val lineTotal: Long,
    val sortOrder: Int = 0
)

@Entity(tableName = "AppSettings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val businessName: String = "مزه‌باز",
    val businessPhone: String = "",
    val logoPath: String? = null,
    val nextInvoiceNumber: Int = 1,
    val nextConsolidatedNumber: Int = 1,
    val autoBackupEnabled: Boolean = true,
    val showPhoneOnInvoice: Boolean = true,
    val compactNumbersInCards: Boolean = false
)

@Entity(tableName = "BackupHistory")
data class BackupHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val filePath: String,
    val type: BackupType,
    val createdAt: Long = System.currentTimeMillis(),
    val sizeBytes: Long,
    val invoiceCount: Int,
    val customerCount: Int,
    val productCount: Int
)

data class InvoiceWithItems(
    @Embedded val invoice: InvoiceEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "invoiceId"
    )
    val items: List<InvoiceItemEntity>
)

data class ConsolidatedInvoiceWithItems(
    @Embedded val consolidatedInvoice: ConsolidatedInvoiceEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "consolidatedInvoiceId"
    )
    val items: List<ConsolidatedInvoiceItemEntity>
)

data class ProductWithCategory(
    @Embedded val product: ProductEntity,
    @Relation(
        parentColumn = "categoryId",
        entityColumn = "id"
    )
    val category: CategoryEntity?
)
