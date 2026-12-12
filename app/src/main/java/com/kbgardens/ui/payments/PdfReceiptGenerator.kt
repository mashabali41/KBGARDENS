package com.kbgardens.ui.payments

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.kbgardens.data.model.Payment
import com.kbgardens.ui.bills.BillFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class SavedPdfReceipt(
    val uri: Uri,
    val fileName: String,
    val displayLocation: String
)

/**
 * Generates official A4 PDF payment receipts for approved KB Gardens payments
 * using Android's native {@link PdfDocument}, supporting Downloads export,
 * FileProvider sharing, and viewing.
 */
object PdfReceiptGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 40f

    private val COLOR_DEEP_GREEN = Color.rgb(15, 81, 50)
    private val COLOR_GOLD = Color.rgb(224, 179, 65)
    private val COLOR_LIGHT_GREEN_BG = Color.rgb(209, 234, 217)
    private val COLOR_SURFACE_BG = Color.rgb(248, 250, 248)
    private val COLOR_BORDER = Color.rgb(210, 218, 212)
    private val COLOR_TEXT_PRIMARY = Color.rgb(25, 28, 26)
    private val COLOR_TEXT_MUTED = Color.rgb(85, 95, 88)

    /**
     * Generates a PDF receipt in app cache and returns a FileProvider URI for sharing or viewing.
     */
    suspend fun createShareableReceiptUri(
        context: Context,
        payment: Payment
    ): SavedPdfReceipt = withContext(Dispatchers.IO) {
        requireApproved(payment)
        val fileName = buildFileName(payment)
        val receiptsDir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val file = File(receiptsDir, fileName)

        val pdf = buildPdfDocument(payment)
        try {
            FileOutputStream(file).use { out ->
                pdf.writeTo(out)
            }
        } finally {
            pdf.close()
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        SavedPdfReceipt(
            uri = uri,
            fileName = fileName,
            displayLocation = file.absolutePath
        )
    }

    /**
     * Generates and saves the PDF receipt to the user's Downloads folder (API 29+ via MediaStore)
     * or app external Downloads directory (API 26–28) without requiring legacy storage permissions.
     */
    suspend fun saveReceiptToDownloads(
        context: Context,
        payment: Payment
    ): SavedPdfReceipt = withContext(Dispatchers.IO) {
        requireApproved(payment)
        val fileName = buildFileName(payment)
        val pdf = buildPdfDocument(payment)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        "${Environment.DIRECTORY_DOWNLOADS}/KB Gardens"
                    )
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }

                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Unable to create PDF file in Downloads.")

                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        pdf.writeTo(out)
                    } ?: throw IOException("Unable to open Downloads output stream.")

                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)

                    SavedPdfReceipt(
                        uri = itemUri,
                        fileName = fileName,
                        displayLocation = "Downloads/KB Gardens/$fileName"
                    )
                } catch (e: Exception) {
                    resolver.delete(itemUri, null, null)
                    throw e
                }
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.cacheDir, "receipts")
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    pdf.writeTo(out)
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                SavedPdfReceipt(
                    uri = uri,
                    fileName = fileName,
                    displayLocation = "Downloads/$fileName"
                )
            }
        } finally {
            pdf.close()
        }
    }

    fun launchShareIntent(context: Context, receipt: SavedPdfReceipt, payment: Payment) {
        val receiptNo = PaymentFormatters.resolveReceiptNumber(payment)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, receipt.uri)
            putExtra(Intent.EXTRA_SUBJECT, "KB Gardens Payment Receipt ($receiptNo)")
            putExtra(
                Intent.EXTRA_TEXT,
                "KB Gardens Payment Receipt $receiptNo for ${PaymentFormatters.formatBillLabel(payment)} — ${BillFormatters.formatPkr(payment.amountPkr)}."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share PDF Receipt").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun launchViewIntent(context: Context, uri: Uri): Boolean {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(viewIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun requireApproved(payment: Payment) {
        if (!PaymentFormatters.isSettled(payment)) {
            throw IllegalStateException("PDF receipt is only available after payment is approved or paid.")
        }
    }

    private fun buildFileName(payment: Payment): String {
        val receiptNo = PaymentFormatters.resolveReceiptNumber(payment)
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "KB_Gardens_Receipt_${receiptNo}.pdf"
    }

    private fun buildPdfDocument(payment: Payment): PdfDocument {
        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
        val page = document.startPage(pageInfo)
        drawReceiptPage(page.canvas, payment)
        document.finishPage(page)
        return document
    }

    private fun drawReceiptPage(canvas: Canvas, payment: Payment) {
        val receiptNumber = PaymentFormatters.resolveReceiptNumber(payment)
        val contentRight = PAGE_WIDTH - MARGIN

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = COLOR_BORDER
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Header banner
        fillPaint.color = COLOR_DEEP_GREEN
        canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 132f, fillPaint)

        // Gold accent stripe
        fillPaint.color = COLOR_GOLD
        canvas.drawRect(0f, 132f, PAGE_WIDTH.toFloat(), 138f, fillPaint)

        textPaint.color = Color.WHITE
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 24f
        canvas.drawText("KB GARDENS", MARGIN, 52f, textPaint)

        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textSize = 11f
        textPaint.color = Color.rgb(225, 240, 230)
        canvas.drawText("Khuda Bakhsh Housing Project • Near DHA Phase 6, Islamabad", MARGIN, 74f, textPaint)

        textPaint.color = COLOR_GOLD
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 14f
        canvas.drawText("OFFICIAL PAYMENT RECEIPT", MARGIN, 108f, textPaint)

        // Receipt metadata badge on top-right
        val badgeRect = RectF(MARGIN, 160f, contentRight, 224f)
        fillPaint.color = COLOR_SURFACE_BG
        canvas.drawRoundRect(badgeRect, 8f, 8f, fillPaint)
        canvas.drawRoundRect(badgeRect, 8f, 8f, strokePaint)

        textPaint.color = COLOR_TEXT_MUTED
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textSize = 10f
        canvas.drawText("RECEIPT NUMBER", MARGIN + 16f, 182f, textPaint)
        canvas.drawText("STATUS", 330f, 182f, textPaint)
        canvas.drawText("APPROVED ON", 430f, 182f, textPaint)

        textPaint.color = COLOR_TEXT_PRIMARY
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 13f
        canvas.drawText(receiptNumber, MARGIN + 16f, 204f, textPaint)

        textPaint.color = COLOR_DEEP_GREEN
        canvas.drawText("PAID", 330f, 204f, textPaint)

        textPaint.color = COLOR_TEXT_PRIMARY
        textPaint.textSize = 11f
        val approvedTime = if (payment.reviewedAt > 0L) payment.reviewedAt else payment.submittedAt
        canvas.drawText(BillFormatters.formatDateLocal(approvedTime), 430f, 204f, textPaint)

        // Details section
        var y = 256f
        textPaint.color = COLOR_DEEP_GREEN
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 13f
        canvas.drawText("PAYMENT & RESIDENT DETAILS", MARGIN, y, textPaint)
        y += 12f

        val rows = listOf(
            "Resident Name" to (payment.residentName?.takeIf { it.isNotBlank() } ?: "Resident"),
            "Plot Location" to PaymentFormatters.formatPlotDisplay(payment),
            "Bill Category" to PaymentFormatters.formatBillLabel(payment),
            "Bill Reference" to (payment.billId ?: "—"),
            "Payment Method" to PaymentFormatters.methodDisplayName(payment.method),
            "Transaction / Ref ID" to (payment.referenceNumber?.takeIf { it.isNotBlank() } ?: "—"),
            "Submitted At" to PaymentFormatters.formatDateTimeLocal(payment.submittedAt),
            "Verified At" to PaymentFormatters.formatDateTimeLocal(approvedTime),
            "Approved By" to (payment.reviewedByName?.takeIf { it.isNotBlank() } ?: "KB Gardens Admin"),
            "Payment ID" to (payment.id ?: "—")
        )

        val tableTop = y
        val rowHeight = 34f
        val tableBottom = tableTop + rows.size * rowHeight
        val tableRect = RectF(MARGIN, tableTop, contentRight, tableBottom)
        fillPaint.color = Color.WHITE
        canvas.drawRoundRect(tableRect, 8f, 8f, fillPaint)
        canvas.drawRoundRect(tableRect, 8f, 8f, strokePaint)

        rows.forEachIndexed { index, (label, value) ->
            val rowTop = tableTop + index * rowHeight
            if (index % 2 == 1) {
                fillPaint.color = COLOR_SURFACE_BG
                canvas.drawRect(MARGIN + 1f, rowTop, contentRight - 1f, rowTop + rowHeight, fillPaint)
            }
            if (index > 0) {
                canvas.drawLine(MARGIN, rowTop, contentRight, rowTop, strokePaint)
            }

            val textBaseline = rowTop + 21f
            textPaint.color = COLOR_TEXT_MUTED
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textPaint.textSize = 11f
            canvas.drawText(label, MARGIN + 16f, textBaseline, textPaint)

            textPaint.color = COLOR_TEXT_PRIMARY
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textPaint.textSize = 11.5f
            canvas.drawText(truncateForPdf(value, 46), 220f, textBaseline, textPaint)
        }

        // Amount Paid Highlight Box
        val amountBoxTop = tableBottom + 24f
        val amountRect = RectF(MARGIN, amountBoxTop, contentRight, amountBoxTop + 68f)
        fillPaint.color = COLOR_LIGHT_GREEN_BG
        canvas.drawRoundRect(amountRect, 10f, 10f, fillPaint)

        textPaint.color = COLOR_DEEP_GREEN
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 12f
        canvas.drawText("TOTAL AMOUNT PAID", MARGIN + 20f, amountBoxTop + 28f, textPaint)

        textPaint.textSize = 22f
        canvas.drawText(BillFormatters.formatPkr(payment.amountPkr), MARGIN + 20f, amountBoxTop + 54f, textPaint)

        // Footer
        val footerY = PAGE_HEIGHT - 64f
        canvas.drawLine(MARGIN, footerY - 18f, contentRight, footerY - 18f, strokePaint)
        textPaint.color = COLOR_TEXT_MUTED
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textSize = 10f
        canvas.drawText(
            "This is a system-generated receipt issued upon verification by KB Gardens Administration.",
            MARGIN,
            footerY,
            textPaint
        )
        canvas.drawText(
            "Receipt Ref: $receiptNumber • Generated: ${PaymentFormatters.formatDateTimeLocal(System.currentTimeMillis())}",
            MARGIN,
            footerY + 16f,
            textPaint
        )
    }

    private fun truncateForPdf(value: String, maxChars: Int): String {
        return if (value.length <= maxChars) value else value.take(maxChars - 3) + "..."
    }
}
