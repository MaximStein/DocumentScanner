package de.maxim.docscan.naming

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FileNameGenerator @Inject constructor() {

    private val illegalChars = Regex("""[/\\:*?"<>|]""")

    fun generateFileName(
        date: String?,
        invoiceNumber: String?,
        template: String = "{date}_{invoiceNumber}.pdf"
    ): String {
        val resolvedDate = resolveDate(date)
        val resolvedInvoiceNumber = resolveInvoiceNumber(invoiceNumber)

        if (resolvedDate.isBlank() && resolvedInvoiceNumber.isBlank()) {
            return sanitize("scan_${currentTimestamp()}.pdf")
        }

        val fileName = template
            .replace("{date}", resolvedDate)
            .replace("{invoiceNumber}", resolvedInvoiceNumber)

        return sanitize(cleanEmptyPlaceholders(fileName))
    }

    private fun resolveDate(date: String?): String {
        if (!date.isNullOrBlank()) {
            // Try to parse and reformat to ensure correct format
            return try {
                val parsed = parseDate(date)
                parsed ?: date.trim()
            } catch (e: Exception) {
                date.trim()
            }
        }
        return ""
    }

    private fun parseDate(dateStr: String): String? {
        val cleanDate = dateStr.trim()

        // Already in yyyy-MM-dd format
        if (cleanDate.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) {
            return cleanDate
        }

        // dd.MM.yyyy
        val dotPattern = Regex("""(\d{2})\.(\d{2})\.(\d{4})""")
        dotPattern.matchEntire(cleanDate)?.let { match ->
            val (day, month, year) = match.destructured
            return "$year-$month-$day"
        }

        // dd/MM/yyyy
        val slashPattern = Regex("""(\d{2})/(\d{2})/(\d{4})""")
        slashPattern.matchEntire(cleanDate)?.let { match ->
            val (day, month, year) = match.destructured
            return "$year-$month-$day"
        }

        return null
    }

    private fun resolveInvoiceNumber(invoiceNumber: String?): String {
        return if (!invoiceNumber.isNullOrBlank()) {
            invoiceNumber.trim()
        } else {
            ""
        }
    }

    private fun currentTimestamp(): String {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
    }

    private fun cleanEmptyPlaceholders(fileName: String): String {
        val hasPdfExtension = fileName.endsWith(".pdf", ignoreCase = true)
        var baseName = if (hasPdfExtension) fileName.dropLast(4) else fileName

        baseName = baseName
            .replace(Regex("""[_\-\s]{2,}"""), "_")
            .trim('_', '-', ' ')

        return if (hasPdfExtension) "$baseName.pdf" else baseName
    }

    fun sanitize(fileName: String): String {
        var sanitized = fileName
            .replace(illegalChars, "_")
            .trim()
            .trimStart('.')

        // Ensure .pdf extension
        if (!sanitized.endsWith(".pdf", ignoreCase = true)) {
            sanitized = "$sanitized.pdf"
        }

        // Enforce max length
        if (sanitized.length > 200) {
            val extension = ".pdf"
            sanitized = sanitized.substring(0, 200 - extension.length) + extension
        }

        // Ensure we have a non-empty name
        if (sanitized == ".pdf" || sanitized.isBlank()) {
            sanitized = "document.pdf"
        }

        return sanitized
    }

    fun generatePreviewName(date: String, invoiceNumber: String): String {
        return generateFileName(
            date = date.ifBlank { null },
            invoiceNumber = invoiceNumber.ifBlank { null }
        )
    }
}
