package com.example.domain

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import androidx.core.graphics.toColorInt
import com.example.core.format.Formatters
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class ReportTableData(
    val title: String,
    val subtitle: String,
    val dateRangeLabel: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val summaryLines: List<Pair<String, String>>,
    val warningNote: String? = null
)

class ReportExporter(private val context: Context) {

    private val exportDir: File
        get() = File(context.filesDir, "exports").apply { if (!exists()) mkdirs() }

    fun exportPdf(report: ReportTableData, filePrefix: String): File {
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f

        val titlePaint = Paint().apply {
            color = "#0F172A".toColorInt()
            textSize = 16f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            isAntiAlias = true
        }
        val subtitlePaint = Paint().apply {
            color = "#475569".toColorInt()
            textSize = 10f
            isAntiAlias = true
        }
        val headerPaint = Paint().apply {
            color = "#0F766E".toColorInt()
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            isAntiAlias = true
        }
        val cellPaint = Paint().apply {
            color = "#1E293B".toColorInt()
            textSize = 9.5f
            isAntiAlias = true
        }
        val linePaint = Paint().apply {
            color = "#CBD5E1".toColorInt()
            strokeWidth = 1f
        }

        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        var page = doc.startPage(pageInfo)
        var canvas = page.canvas
        var y = 48f

        fun drawHeaderFooter() {
            canvas.drawText("Sahen Sah J.H. Medicine Center", margin, y, titlePaint)
            y += 16f
            canvas.drawText("Solaiman Building, Harinadighi  |  ${report.title}", margin, y, subtitlePaint)
            y += 14f
            canvas.drawText("${report.subtitle}  |  ${report.dateRangeLabel}", margin, y, subtitlePaint)
            y += 12f
            canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
            y += 18f

            if (!report.warningNote.isNullOrBlank()) {
                canvas.drawText("Note: ${report.warningNote}", margin, y, subtitlePaint)
                y += 16f
            }

            // Footer
            canvas.drawLine(margin, pageHeight - 40f, pageWidth - margin, pageHeight - 40f, linePaint)
            canvas.drawText(
                "Generated ${Formatters.dateTime(System.currentTimeMillis())} (Asia/Dhaka)  |  Copyright © 2026 Jashed",
                margin,
                pageHeight - 24f,
                subtitlePaint
            )
        }

        drawHeaderFooter()

        // Summary block
        for ((k, v) in report.summaryLines) {
            canvas.drawText(k, margin, y, subtitlePaint)
            canvas.drawText(v, pageWidth - margin - 140f, y, cellPaint)
            y += 15f
        }
        y += 8f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 18f

        // Table headers
        val colCount = report.headers.size.coerceAtLeast(1)
        val colWidth = (pageWidth - (margin * 2)) / colCount
        report.headers.forEachIndexed { idx, h ->
            canvas.drawText(h.take(22), margin + idx * colWidth, y, headerPaint)
        }
        y += 10f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 16f

        for (row in report.rows) {
            if (y > pageHeight - 64f) {
                doc.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = doc.startPage(pageInfo)
                canvas = page.canvas
                y = 48f
                drawHeaderFooter()
            }
            row.forEachIndexed { idx, cell ->
                canvas.drawText(cell.take(24), margin + idx * colWidth, y, cellPaint)
            }
            y += 16f
        }

        doc.finishPage(page)

        val safePrefix = sanitizeFilePrefix(filePrefix)
        val outFile = File(exportDir, "${safePrefix}_${System.currentTimeMillis()}.pdf")
        val canonicalRoot = exportDir.canonicalPath + File.separator
        require(outFile.canonicalPath.startsWith(canonicalRoot)) { "Invalid export destination path." }
        FileOutputStream(outFile).use { doc.writeTo(it) }
        doc.close()
        return outFile
    }

    fun exportExcelCsv(report: ReportTableData, filePrefix: String): File {
        val safePrefix = sanitizeFilePrefix(filePrefix)
        val outFile = File(exportDir, "${safePrefix}_${System.currentTimeMillis()}.csv")
        val canonicalRoot = exportDir.canonicalPath + File.separator
        require(outFile.canonicalPath.startsWith(canonicalRoot)) { "Invalid export destination path." }
        outFile.bufferedWriter(Charsets.UTF_8).use { writer ->
            // UTF-8 BOM so Microsoft Excel renders BDT symbol (৳) properly
            writer.write("\uFEFF")
            writer.write("\"Sahen Sah J.H. Medicine Center - ${escapeCsv(report.title)}\"\n")
            writer.write("\"${escapeCsv(report.subtitle)}\",\"${escapeCsv(report.dateRangeLabel)}\"\n")
            if (!report.warningNote.isNullOrBlank()) {
                writer.write("\"Notice\",\"${escapeCsv(report.warningNote)}\"\n")
            }
            writer.write("\n")
            for ((k, v) in report.summaryLines) {
                writer.write("\"${escapeCsv(k)}\",\"${escapeCsv(v)}\"\n")
            }
            writer.write("\n")
            writer.write(report.headers.joinToString(",") { "\"${escapeCsv(it)}\"" })
            writer.write("\n")
            for (row in report.rows) {
                writer.write(row.joinToString(",") { "\"${escapeCsv(it)}\"" })
                writer.write("\n")
            }
            writer.write("\n")
            writer.write("\"Copyright © 2026 Jashed\"\n")
        }
        return outFile
    }

    fun shareFile(file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(chooser)
        } catch (_: ActivityNotFoundException) {
            throw IllegalStateException("No compatible app is installed to share this file.")
        }
    }

    fun printPdfFile(pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(pdfFile.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(pdfFile).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }

    private fun sanitizeFilePrefix(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "report" }

    private fun escapeCsv(raw: String): String {
        val prefixes = charArrayOf('=', '+', '-', '@', '\t', '\r')
        val firstRaw = raw.firstOrNull()
        val firstTrimmed = raw.trimStart().firstOrNull()
        val dangerousPrefix = (firstRaw != null && firstRaw in prefixes) ||
            (firstTrimmed != null && firstTrimmed in prefixes)
        val neutralized = if (dangerousPrefix) "'$raw" else raw
        return neutralized.replace("\"", "\"\"")
    }
}
