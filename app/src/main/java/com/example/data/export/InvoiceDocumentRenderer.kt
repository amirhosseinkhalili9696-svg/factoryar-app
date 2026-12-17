package com.example.data.export

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.core.util.JalaliDate
import com.example.core.util.PersianNumberUtils
import com.example.core.util.SaleUnit
import com.example.data.local.AppSettingsEntity
import com.example.data.local.ConsolidatedInvoiceWithItems
import com.example.data.local.InvoiceWithItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal

data class PrintableInvoiceRow(
    val rowNumber: Int,
    val productName: String,
    val quantity: BigDecimal,
    val unit: SaleUnit,
    val unitPrice: Long,
    val lineTotal: Long
)

data class PrintableInvoiceDocument(
    val isConsolidated: Boolean,
    val documentNumber: Int,
    val dateLabel: String,
    val periodLabel: String?,
    val sourceInvoicesLabel: String?,
    val customerName: String,
    val customerPhone: String,
    val businessName: String,
    val businessPhone: String,
    val showBusinessPhone: Boolean,
    val logoPath: String?,
    val rows: List<PrintableInvoiceRow>,
    val totalAmount: Long,
    val printableNotes: String
) {
    fun baseFileName(): String {
        val padded = documentNumber.toString().padStart(4, '0')
        return if (isConsolidated) {
            "FactorYar_Consolidated_$padded"
        } else {
            "FactorYar_Invoice_$padded"
        }
    }

    companion object {
        fun fromInvoice(
            invoiceWithItems: InvoiceWithItems,
            settings: AppSettingsEntity
        ): PrintableInvoiceDocument {
            val inv = invoiceWithItems.invoice
            val jDate = JalaliDate(inv.jalaliYear, inv.jalaliMonth, inv.jalaliDay)
            return PrintableInvoiceDocument(
                isConsolidated = false,
                documentNumber = inv.invoiceNumber,
                dateLabel = jDate.toPersianString(),
                periodLabel = null,
                sourceInvoicesLabel = null,
                customerName = inv.customerNameSnapshot,
                customerPhone = inv.customerPhoneSnapshot,
                businessName = settings.businessName.ifBlank { "مزه‌باز" },
                businessPhone = settings.businessPhone,
                showBusinessPhone = settings.showPhoneOnInvoice,
                logoPath = settings.logoPath,
                rows = invoiceWithItems.items
                    .sortedBy { it.sortOrder }
                    .mapIndexed { idx, item ->
                        PrintableInvoiceRow(
                            rowNumber = idx + 1,
                            productName = item.productNameSnapshot,
                            quantity = item.quantity,
                            unit = item.unit,
                            unitPrice = item.unitPrice,
                            lineTotal = item.lineTotal
                        )
                    },
                totalAmount = inv.totalAmount,
                // Internal notes are NEVER included in printable document
                printableNotes = inv.printableNotes
            )
        }

        fun fromConsolidated(
            consolidated: ConsolidatedInvoiceWithItems,
            settings: AppSettingsEntity
        ): PrintableInvoiceDocument {
            val ci = consolidated.consolidatedInvoice
            val sourceNums = ci.sourceInvoiceNumbers
                .split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .joinToString("، ") { PersianNumberUtils.formatInvoiceNumber(it) }

            return PrintableInvoiceDocument(
                isConsolidated = true,
                documentNumber = ci.consolidatedNumber,
                dateLabel = PersianNumberUtils.toPersianDigits(ci.issueJalali),
                periodLabel = "از ${PersianNumberUtils.toPersianDigits(ci.startJalali)} تا ${PersianNumberUtils.toPersianDigits(ci.endJalali)}",
                sourceInvoicesLabel = if (sourceNums.isNotBlank()) "فاکتورهای مبنا: $sourceNums" else null,
                customerName = ci.customerNameSnapshot,
                customerPhone = ci.customerPhoneSnapshot,
                businessName = settings.businessName.ifBlank { "مزه‌باز" },
                businessPhone = settings.businessPhone,
                showBusinessPhone = settings.showPhoneOnInvoice,
                logoPath = settings.logoPath,
                rows = consolidated.items
                    .sortedBy { it.sortOrder }
                    .mapIndexed { idx, item ->
                        PrintableInvoiceRow(
                            rowNumber = idx + 1,
                            productName = item.productNameSnapshot,
                            quantity = item.quantity,
                            unit = item.unit,
                            unitPrice = item.unitPrice,
                            lineTotal = item.lineTotal
                        )
                    },
                totalAmount = ci.totalAmount,
                printableNotes = ci.printableNotes
            )
        }
    }
}

class BrandLogoManager(private val context: Context) {
    private val brandingDir: File
        get() = File(context.filesDir, "branding").apply { mkdirs() }

    suspend fun saveLogoFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("دسترسی به تصویر انتخاب‌شده امکان‌پذیر نیست.")
            val originalBitmap = inputStream.use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalStateException("فرمت تصویر پشتیبانی نمی‌شود.")

            val maxDim = 512
            val scale = minOf(
                maxDim.toFloat() / originalBitmap.width.coerceAtLeast(1),
                maxDim.toFloat() / originalBitmap.height.coerceAtLeast(1),
                1f
            )
            val targetW = (originalBitmap.width * scale).toInt().coerceAtLeast(1)
            val targetH = (originalBitmap.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(originalBitmap, targetW, targetH, true)
            } else {
                originalBitmap
            }

            val logoFile = File(brandingDir, "business_logo.png")
            val tempFile = File(brandingDir, "business_logo.png.tmp")
            FileOutputStream(tempFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, fos)
                fos.flush()
                fos.fd.sync()
            }
            if (scaled !== originalBitmap) scaled.recycle()
            originalBitmap.recycle()

            if (!tempFile.renameTo(logoFile)) {
                tempFile.copyTo(logoFile, overwrite = true)
                tempFile.delete()
            }
            logoFile.absolutePath
        }
    }

    fun deleteLogo() {
        File(brandingDir, "business_logo.png").delete()
    }
}

class InvoiceDocumentRenderer(private val context: Context) {

    private val exportsDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    private fun loadPersianTypeface(): Typeface {
        return runCatching {
            ResourcesCompat.getFont(context, R.font.vazirmatn)
        }.getOrNull() ?: Typeface.DEFAULT
    }

    suspend fun exportPdf(doc: PrintableInvoiceDocument): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(exportsDir, "${doc.baseFileName()}.pdf")
            val nativeSucceeded = runCatching {
                val pdfDoc = buildPdfDocument(doc)
                try {
                    FileOutputStream(file).use { out ->
                        pdfDoc.writeTo(out)
                        out.flush()
                    }
                } finally {
                    pdfDoc.close()
                }
            }.isSuccess

            if (!nativeSucceeded) {
                writeBitmapFallbackPdf(doc, file)
            }
            file
        }
    }

    private fun writeBitmapFallbackPdf(doc: PrintableInvoiceDocument, file: File) {
        val pageWidth = 595
        val pageHeight = 842
        val scale = 2f
        val bitmap = Bitmap.createBitmap(
            (pageWidth * scale).toInt(),
            (pageHeight * scale).toInt(),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)
        drawSingleContinuousPage(canvas, doc, pageWidth.toFloat(), pageHeight.toFloat())

        val jpegStream = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, jpegStream)
        val jpegBytes = jpegStream.toByteArray()
        val imgW = bitmap.width
        val imgH = bitmap.height
        bitmap.recycle()

        // Valid PDF 1.4 with DCTDecode image object
        val baos = java.io.ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()
        fun writeAscii(s: String) {
            baos.write(s.toByteArray(Charsets.US_ASCII))
        }

        writeAscii("%PDF-1.4\n")
        // 1: Catalog
        offsets += baos.size()
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        // 2: Pages
        offsets += baos.size()
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        // 3: Page
        offsets += baos.size()
        writeAscii("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageWidth $pageHeight] /Resources << /XObject << /Im0 4 0 R >> >> /Contents 5 0 R >>\nendobj\n")
        // 4: Image XObject
        offsets += baos.size()
        writeAscii("4 0 obj\n<< /Type /XObject /Subtype /Image /Width $imgW /Height $imgH /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpegBytes.size} >>\nstream\n")
        baos.write(jpegBytes)
        writeAscii("\nendstream\nendobj\n")
        // 5: Content Stream
        val content = "q\n$pageWidth 0 0 $pageHeight 0 0 cm\n/Im0 Do\nQ\n"
        offsets += baos.size()
        writeAscii("5 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n")

        val xrefOffset = baos.size()
        writeAscii("xref\n0 ${offsets.size + 1}\n")
        writeAscii("0000000000 65535 f \n")
        offsets.forEach { off ->
            writeAscii(off.toString().padStart(10, '0') + " 00000 n \n")
        }
        writeAscii("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")

        FileOutputStream(file).use { out ->
            out.write(baos.toByteArray())
            out.flush()
        }
    }

    suspend fun exportPng(doc: PrintableInvoiceDocument): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(exportsDir, "${doc.baseFileName()}.png")
            val pageWidth = 595
            val scale = 3f
            val totalHeight = measureFullHeight(doc, pageWidth)
            val bitmap = Bitmap.createBitmap(
                (pageWidth * scale).toInt(),
                (totalHeight * scale).toInt(),
                Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.scale(scale, scale)
            drawSingleContinuousPage(canvas, doc, pageWidth.toFloat(), totalHeight.toFloat())
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            bitmap.recycle()
            file
        }
    }

    fun shareFile(file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun printDocument(activityContext: Context, doc: PrintableInvoiceDocument) {
        val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: return
        val jobName = doc.baseFileName()
        printManager.print(
            jobName,
            object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes,
                    cancellationSignal: CancellationSignal?,
                    callback: LayoutResultCallback,
                    extras: Bundle?
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onLayoutCancelled()
                        return
                    }
                    val info = PrintDocumentInfo.Builder("${doc.baseFileName()}.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build()
                    callback.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback
                ) {
                    val pdfDoc = buildPdfDocument(doc)
                    try {
                        if (cancellationSignal?.isCanceled == true) {
                            callback.onWriteCancelled()
                            return
                        }
                        FileOutputStream(destination.fileDescriptor).use { out ->
                            pdfDoc.writeTo(out)
                        }
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback.onWriteFailed(e.message)
                    } finally {
                        pdfDoc.close()
                    }
                }
            },
            PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .build()
        )
    }

    private fun buildPdfDocument(doc: PrintableInvoiceDocument): PdfDocument {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 28f
        val contentWidth = pageWidth - margin * 2
        val pdf = PdfDocument()
        val typeface = loadPersianTypeface()
        val palette = DrawPalette(typeface)

        var rowIndex = 0
        var pageNum = 1
        val totalRows = doc.rows.size

        while (true) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            val page = pdf.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            var y = margin
            if (pageNum == 1) {
                y = drawHeaderSection(canvas, doc, margin, contentWidth, y, palette)
            } else {
                y = drawContinuationHeader(canvas, doc, margin, contentWidth, y, pageNum, palette)
            }

            y = drawTableHeader(canvas, margin, contentWidth, y, palette)

            // Reserve space for footer on last page
            val footerReserve = estimateFooterHeight(doc, contentWidth, palette) + 20f
            while (rowIndex < totalRows) {
                val row = doc.rows[rowIndex]
                val rowH = measureRowHeight(row, contentWidth, palette)
                val isPotentiallyLast = (rowIndex == totalRows - 1)
                val limitY = if (isPotentiallyLast) pageHeight - margin - footerReserve else pageHeight - margin - 24f
                if (y + rowH > limitY && rowIndex > 0) {
                    break
                }
                drawTableRow(canvas, row, rowIndex, margin, contentWidth, y, rowH, palette)
                y += rowH
                rowIndex++
            }

            if (rowIndex >= totalRows) {
                if (y + footerReserve > pageHeight - margin) {
                    // Finish current page and draw footer on a clean page
                    pdf.finishPage(page)
                    pageNum++
                    val footerPageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
                    val footerPage = pdf.startPage(footerPageInfo)
                    footerPage.canvas.drawColor(Color.WHITE)
                    val fy = drawContinuationHeader(footerPage.canvas, doc, margin, contentWidth, margin, pageNum, palette)
                    drawFooterSection(footerPage.canvas, doc, margin, contentWidth, fy + 8f, palette)
                    pdf.finishPage(footerPage)
                    break
                } else {
                    drawFooterSection(canvas, doc, margin, contentWidth, y + 12f, palette)
                    pdf.finishPage(page)
                    break
                }
            } else {
                pdf.finishPage(page)
                pageNum++
            }
        }
        return pdf
    }

    private fun measureFullHeight(doc: PrintableInvoiceDocument, pageWidth: Int): Int {
        val margin = 28f
        val contentWidth = pageWidth - margin * 2
        val palette = DrawPalette(loadPersianTypeface())
        var h = margin
        h += measureHeaderHeight(doc, contentWidth, palette)
        h += 28f // table header
        for (row in doc.rows) {
            h += measureRowHeight(row, contentWidth, palette)
        }
        h += 14f + estimateFooterHeight(doc, contentWidth, palette) + margin
        return h.toInt().coerceAtLeast(520)
    }

    private fun drawSingleContinuousPage(
        canvas: Canvas,
        doc: PrintableInvoiceDocument,
        pageWidth: Float,
        pageHeight: Float
    ) {
        val margin = 28f
        val contentWidth = pageWidth - margin * 2
        val palette = DrawPalette(loadPersianTypeface())
        var y = margin
        y = drawHeaderSection(canvas, doc, margin, contentWidth, y, palette)
        y = drawTableHeader(canvas, margin, contentWidth, y, palette)
        doc.rows.forEachIndexed { idx, row ->
            val rowH = measureRowHeight(row, contentWidth, palette)
            drawTableRow(canvas, row, idx, margin, contentWidth, y, rowH, palette)
            y += rowH
        }
        drawFooterSection(canvas, doc, margin, contentWidth, y + 12f, palette)
    }

    private fun measureHeaderHeight(
        doc: PrintableInvoiceDocument,
        contentWidth: Float,
        palette: DrawPalette
    ): Float {
        var h = 76f
        if (!doc.periodLabel.isNullOrBlank()) h += 20f
        if (!doc.sourceInvoicesLabel.isNullOrBlank()) h += 18f
        h += 58f // customer box
        return h
    }

    private fun drawHeaderSection(
        canvas: Canvas,
        doc: PrintableInvoiceDocument,
        margin: Float,
        contentWidth: Float,
        startY: Float,
        palette: DrawPalette
    ): Float {
        var y = startY
        // Top header banner box
        val bannerHeight = 72f
        val bannerRect = RectF(margin, y, margin + contentWidth, y + bannerHeight)
        canvas.drawRoundRect(bannerRect, 8f, 8f, palette.headerBgPaint)
        canvas.drawRoundRect(bannerRect, 8f, 8f, palette.borderPaint)

        // Logo on right side (RTL start)
        val logoSize = 52f
        val logoRight = margin + contentWidth - 12f
        val logoLeft = logoRight - logoSize
        val logoTop = y + 10f
        val logoBitmap = doc.logoPath?.let { path ->
            val f = File(path)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
        }
        if (logoBitmap != null) {
            val dest = RectF(logoLeft, logoTop, logoRight, logoTop + logoSize)
            canvas.drawBitmap(logoBitmap, null, dest, null)
            logoBitmap.recycle()
        } else {
            val placeholder = RectF(logoLeft, logoTop, logoRight, logoTop + logoSize)
            canvas.drawRoundRect(placeholder, 6f, 6f, palette.logoPlaceholderPaint)
            drawRtlText(
                canvas,
                "لوگو",
                logoLeft,
                logoTop + 17f,
                logoSize,
                palette.mutedTextPaint,
                Layout.Alignment.ALIGN_CENTER
            )
        }

        // Business title & phone beside logo (center-right)
        val titleWidth = contentWidth - logoSize - 170f
        val titleRight = logoLeft - 12f
        val titleLeft = titleRight - titleWidth
        drawRtlText(
            canvas,
            doc.businessName,
            titleLeft,
            y + 14f,
            titleWidth,
            palette.titlePaint,
            Layout.Alignment.ALIGN_NORMAL
        )
        val docTitle = if (doc.isConsolidated) "صورت‌حساب تجمیعی فروش" else "فاکتور فروش"
        drawRtlText(
            canvas,
            docTitle,
            titleLeft,
            y + 38f,
            titleWidth,
            palette.subtitlePaint,
            Layout.Alignment.ALIGN_NORMAL
        )

        // Invoice number & date on left side
        val metaWidth = 148f
        val metaLeft = margin + 12f
        val numText = "شماره: ${PersianNumberUtils.formatInvoiceNumber(doc.documentNumber)}"
        drawRtlText(
            canvas,
            numText,
            metaLeft,
            y + 12f,
            metaWidth,
            palette.boldPaint,
            Layout.Alignment.ALIGN_OPPOSITE
        )
        drawRtlText(
            canvas,
            "تاریخ: ${doc.dateLabel}",
            metaLeft,
            y + 31f,
            metaWidth,
            palette.bodyPaint,
            Layout.Alignment.ALIGN_OPPOSITE
        )
        if (doc.showBusinessPhone && doc.businessPhone.isNotBlank()) {
            drawRtlText(
                canvas,
                "تلفن: ${PersianNumberUtils.toPersianDigits(doc.businessPhone)}",
                metaLeft,
                y + 49f,
                metaWidth,
                palette.mutedTextPaint,
                Layout.Alignment.ALIGN_OPPOSITE
            )
        }

        y += bannerHeight + 8f

        if (!doc.periodLabel.isNullOrBlank()) {
            drawRtlText(
                canvas,
                "بازه تجمیع: ${doc.periodLabel}",
                margin + 4f,
                y,
                contentWidth - 8f,
                palette.boldPaint,
                Layout.Alignment.ALIGN_NORMAL
            )
            y += 20f
        }
        if (!doc.sourceInvoicesLabel.isNullOrBlank()) {
            drawRtlText(
                canvas,
                doc.sourceInvoicesLabel,
                margin + 4f,
                y,
                contentWidth - 8f,
                palette.mutedTextPaint,
                Layout.Alignment.ALIGN_NORMAL
            )
            y += 18f
        }

        // Customer info box
        val custHeight = 46f
        val custRect = RectF(margin, y, margin + contentWidth, y + custHeight)
        canvas.drawRoundRect(custRect, 6f, 6f, palette.lightSurfacePaint)
        canvas.drawRoundRect(custRect, 6f, 6f, palette.borderPaint)

        val custRightWidth = contentWidth * 0.58f
        drawRtlText(
            canvas,
            "خریدار: ${doc.customerName}",
            margin + contentWidth - custRightWidth - 10f,
            y + 13f,
            custRightWidth,
            palette.boldPaint,
            Layout.Alignment.ALIGN_NORMAL
        )
        val phoneText = if (doc.customerPhone.isNotBlank()) {
            "شماره تماس: ${PersianNumberUtils.toPersianDigits(doc.customerPhone)}"
        } else {
            "شماره تماس: —"
        }
        drawRtlText(
            canvas,
            phoneText,
            margin + 10f,
            y + 13f,
            contentWidth * 0.36f,
            palette.bodyPaint,
            Layout.Alignment.ALIGN_OPPOSITE
        )

        return y + custHeight + 10f
    }

    private fun drawContinuationHeader(
        canvas: Canvas,
        doc: PrintableInvoiceDocument,
        margin: Float,
        contentWidth: Float,
        startY: Float,
        pageNum: Int,
        palette: DrawPalette
    ): Float {
        val text = "${doc.businessName} — ادامه سند شماره ${PersianNumberUtils.formatInvoiceNumber(doc.documentNumber)} (صفحه ${PersianNumberUtils.formatLong(pageNum.toLong())})"
        drawRtlText(canvas, text, margin, startY, contentWidth, palette.mutedTextPaint, Layout.Alignment.ALIGN_NORMAL)
        return startY + 24f
    }

    // RTL Columns from right to left:
    // ردیف (34) | نام محصول (flex) | مقدار (58) | واحد (54) | قیمت واحد (88) | مبلغ کل (98)
    private data class ColBounds(
        val rowNumLeft: Float, val rowNumW: Float,
        val nameLeft: Float, val nameW: Float,
        val qtyLeft: Float, val qtyW: Float,
        val unitLeft: Float, val unitW: Float,
        val priceLeft: Float, val priceW: Float,
        val totalLeft: Float, val totalW: Float
    )

    private fun columns(margin: Float, contentWidth: Float): ColBounds {
        val rowNumW = 34f
        val qtyW = 54f
        val unitW = 52f
        val priceW = 92f
        val totalW = 104f
        val nameW = contentWidth - rowNumW - qtyW - unitW - priceW - totalW

        val totalLeft = margin
        val priceLeft = totalLeft + totalW
        val unitLeft = priceLeft + priceW
        val qtyLeft = unitLeft + unitW
        val nameLeft = qtyLeft + qtyW
        val rowNumLeft = nameLeft + nameW
        return ColBounds(
            rowNumLeft, rowNumW,
            nameLeft, nameW,
            qtyLeft, qtyW,
            unitLeft, unitW,
            priceLeft, priceW,
            totalLeft, totalW
        )
    }

    private fun drawTableHeader(
        canvas: Canvas,
        margin: Float,
        contentWidth: Float,
        startY: Float,
        palette: DrawPalette
    ): Float {
        val h = 28f
        val rect = RectF(margin, startY, margin + contentWidth, startY + h)
        canvas.drawRect(rect, palette.tableHeaderBgPaint)
        canvas.drawRect(rect, palette.borderPaint)

        val cols = columns(margin, contentWidth)
        val textY = startY + 7f
        drawRtlText(canvas, "ردیف", cols.rowNumLeft, textY, cols.rowNumW, palette.tableHeaderTextPaint, Layout.Alignment.ALIGN_CENTER)
        drawRtlText(canvas, "نام محصول", cols.nameLeft + 4f, textY, cols.nameW - 8f, palette.tableHeaderTextPaint, Layout.Alignment.ALIGN_NORMAL)
        drawRtlText(canvas, "مقدار", cols.qtyLeft, textY, cols.qtyW, palette.tableHeaderTextPaint, Layout.Alignment.ALIGN_CENTER)
        drawRtlText(canvas, "واحد", cols.unitLeft, textY, cols.unitW, palette.tableHeaderTextPaint, Layout.Alignment.ALIGN_CENTER)
        drawRtlText(canvas, "قیمت واحد", cols.priceLeft + 4f, textY, cols.priceW - 8f, palette.tableHeaderTextPaint, Layout.Alignment.ALIGN_CENTER)
        drawRtlText(canvas, "مبلغ کل", cols.totalLeft + 4f, textY, cols.totalW - 8f, palette.tableHeaderTextPaint, Layout.Alignment.ALIGN_CENTER)

        return startY + h
    }

    private fun measureRowHeight(
        row: PrintableInvoiceRow,
        contentWidth: Float,
        palette: DrawPalette
    ): Float {
        val cols = columns(0f, contentWidth)
        val layout = createRtlLayout(row.productName, (cols.nameW - 8f).toInt().coerceAtLeast(40), palette.bodyPaint, Layout.Alignment.ALIGN_NORMAL)
        return (layout.height + 12f).coerceAtLeast(26f)
    }

    private fun drawTableRow(
        canvas: Canvas,
        row: PrintableInvoiceRow,
        index: Int,
        margin: Float,
        contentWidth: Float,
        startY: Float,
        rowHeight: Float,
        palette: DrawPalette
    ) {
        val rect = RectF(margin, startY, margin + contentWidth, startY + rowHeight)
        if (index % 2 == 1) {
            canvas.drawRect(rect, palette.zebraRowPaint)
        }
        canvas.drawRect(rect, palette.gridLinePaint)

        val cols = columns(margin, contentWidth)
        // Vertical grid lines
        listOf(cols.priceLeft, cols.unitLeft, cols.qtyLeft, cols.nameLeft, cols.rowNumLeft).forEach { x ->
            canvas.drawLine(x, startY, x, startY + rowHeight, palette.gridLinePaint)
        }

        val textY = startY + 6f
        drawRtlText(
            canvas,
            PersianNumberUtils.formatLong(row.rowNumber.toLong()),
            cols.rowNumLeft,
            textY,
            cols.rowNumW,
            palette.bodyPaint,
            Layout.Alignment.ALIGN_CENTER
        )
        drawRtlText(
            canvas,
            row.productName,
            cols.nameLeft + 4f,
            textY,
            cols.nameW - 8f,
            palette.bodyPaint,
            Layout.Alignment.ALIGN_NORMAL
        )
        drawRtlText(
            canvas,
            PersianNumberUtils.formatQuantity(row.quantity),
            cols.qtyLeft + 2f,
            textY,
            cols.qtyW - 4f,
            palette.bodyPaint,
            Layout.Alignment.ALIGN_CENTER
        )
        drawRtlText(
            canvas,
            row.unit.persianLabel,
            cols.unitLeft + 2f,
            textY,
            cols.unitW - 4f,
            palette.bodyPaint,
            Layout.Alignment.ALIGN_CENTER
        )
        drawRtlText(
            canvas,
            PersianNumberUtils.formatLong(row.unitPrice),
            cols.priceLeft + 4f,
            textY,
            cols.priceW - 8f,
            palette.bodyPaint,
            Layout.Alignment.ALIGN_CENTER
        )
        drawRtlText(
            canvas,
            PersianNumberUtils.formatLong(row.lineTotal),
            cols.totalLeft + 4f,
            textY,
            cols.totalW - 8f,
            palette.boldPaint,
            Layout.Alignment.ALIGN_CENTER
        )
    }

    private fun estimateFooterHeight(
        doc: PrintableInvoiceDocument,
        contentWidth: Float,
        palette: DrawPalette
    ): Float {
        var h = 52f // total box
        if (doc.printableNotes.isNotBlank()) {
            val layout = createRtlLayout(
                "توضیحات: ${doc.printableNotes}",
                (contentWidth - 20f).toInt().coerceAtLeast(100),
                palette.bodyPaint,
                Layout.Alignment.ALIGN_NORMAL
            )
            h += layout.height + 24f
        }
        return h
    }

    private fun drawFooterSection(
        canvas: Canvas,
        doc: PrintableInvoiceDocument,
        margin: Float,
        contentWidth: Float,
        startY: Float,
        palette: DrawPalette
    ) {
        var y = startY
        // Grand Total Box
        val totalHeight = 40f
        val totalRect = RectF(margin, y, margin + contentWidth, y + totalHeight)
        canvas.drawRoundRect(totalRect, 6f, 6f, palette.totalBgPaint)
        canvas.drawRoundRect(totalRect, 6f, 6f, palette.totalBorderPaint)

        drawRtlText(
            canvas,
            "جمع کل قابل پرداخت:",
            margin + contentWidth - 190f,
            y + 11f,
            178f,
            palette.totalLabelPaint,
            Layout.Alignment.ALIGN_NORMAL
        )
        drawRtlText(
            canvas,
            PersianNumberUtils.formatRial(doc.totalAmount),
            margin + 12f,
            y + 10f,
            contentWidth - 200f,
            palette.totalAmountPaint,
            Layout.Alignment.ALIGN_OPPOSITE
        )

        y += totalHeight + 10f

        if (doc.printableNotes.isNotBlank()) {
            val notesText = "توضیحات: ${doc.printableNotes}"
            val layout = createRtlLayout(
                notesText,
                (contentWidth - 20f).toInt().coerceAtLeast(100),
                palette.bodyPaint,
                Layout.Alignment.ALIGN_NORMAL
            )
            val noteBoxH = layout.height + 16f
            val noteRect = RectF(margin, y, margin + contentWidth, y + noteBoxH)
            canvas.drawRoundRect(noteRect, 6f, 6f, palette.lightSurfacePaint)
            canvas.drawRoundRect(noteRect, 6f, 6f, palette.borderPaint)
            canvas.save()
            canvas.translate(margin + 10f, y + 8f)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private fun createRtlLayout(
        text: String,
        width: Int,
        paint: TextPaint,
        alignment: Layout.Alignment
    ): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setAlignment(alignment)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .build()
    }

    private fun drawRtlText(
        canvas: Canvas,
        text: String,
        left: Float,
        top: Float,
        width: Float,
        paint: TextPaint,
        alignment: Layout.Alignment
    ) {
        val layout = createRtlLayout(text, width.toInt().coerceAtLeast(1), paint, alignment)
        canvas.save()
        canvas.translate(left, top)
        layout.draw(canvas)
        canvas.restore()
    }

    private class DrawPalette(typeface: Typeface) {
        private val textFlags = Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG
        val titlePaint = TextPaint(textFlags).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            color = Color.parseColor("#0F4C5C")
            textSize = 15f
        }
        val subtitlePaint = TextPaint(textFlags).apply {
            this.typeface = typeface
            color = Color.parseColor("#334155")
            textSize = 11f
        }
        val boldPaint = TextPaint(textFlags).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            color = Color.parseColor("#0F172A")
            textSize = 10f
        }
        val bodyPaint = TextPaint(textFlags).apply {
            this.typeface = typeface
            color = Color.parseColor("#1E293B")
            textSize = 9.5f
        }
        val mutedTextPaint = TextPaint(textFlags).apply {
            this.typeface = typeface
            color = Color.parseColor("#64748B")
            textSize = 9f
        }
        val tableHeaderTextPaint = TextPaint(textFlags).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            color = Color.WHITE
            textSize = 9.5f
        }
        val totalLabelPaint = TextPaint(textFlags).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            color = Color.parseColor("#062C36")
            textSize = 11f
        }
        val totalAmountPaint = TextPaint(textFlags).apply {
            this.typeface = Typeface.create(typeface, Typeface.BOLD)
            color = Color.parseColor("#0F4C5C")
            textSize = 12.5f
        }
        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F1F7F8")
            style = Paint.Style.FILL
        }
        val lightSurfacePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        }
        val logoPlaceholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            style = Paint.Style.FILL
        }
        val tableHeaderBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F4C5C")
            style = Paint.Style.FILL
        }
        val zebraRowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            style = Paint.Style.FILL
        }
        val totalBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6F4F6")
            style = Paint.Style.FILL
        }
        val totalBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F4C5C")
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val gridLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            style = Paint.Style.STROKE
            strokeWidth = 0.6f
        }
    }
}
