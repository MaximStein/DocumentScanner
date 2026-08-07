package de.maxim.docscan.extraction

import de.maxim.docscan.ocr.OcrBounds
import de.maxim.docscan.ocr.OcrResult
import de.maxim.docscan.ocr.TextBlock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class ExtractionResult(
    val invoiceNumber: String?,
    val invoiceDate: String?,
    val confidence: Float
)

@Singleton
class InvoiceExtractor @Inject constructor() {

    private val datePatterns = listOf(
        Regex("""(\d{1,2})\s*\.\s*(\d{1,2})\s*\.\s*(\d{4})"""),
        Regex("""(\d{4})\s*-\s*(\d{1,2})\s*-\s*(\d{1,2})"""),
        Regex("""(\d{1,2})\s*/\s*(\d{1,2})\s*/\s*(\d{4})"""),
        Regex(
            """(\d{1,2})\.\s*(Januar|Februar|März|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember)\s*(\d{4})""",
            RegexOption.IGNORE_CASE
        )
    )

    private val invoiceLabelPatterns = listOf(
        Regex(
            """\brechnungs?\s*[-.]?\s*(?:nummer|nr\.?)""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\b(?:re|rech)\.?\s*[-.]?\s*nr\.?""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\bbeleg\s*[-.]?\s*(?:nummer|nr\.?)""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\bdokument\s*[-.]?\s*(?:nummer|nr\.?)""",
            RegexOption.IGNORE_CASE
        ),
        Regex(
            """\binvoice\s*(?:number|no\.?|#)""",
            RegexOption.IGNORE_CASE
        )
    )

    private val dateLabelPatterns = listOf(
        Regex(
            """\b(?:beleg|rechnungs?)\s*[-.]?\s*datum\b""",
            RegexOption.IGNORE_CASE
        ),
        Regex("""\bdatum\b""", RegexOption.IGNORE_CASE),
        Regex("""\bdate\b""", RegexOption.IGNORE_CASE)
    )

    private val monthMap = mapOf(
        "januar" to "01",
        "februar" to "02",
        "märz" to "03",
        "april" to "04",
        "mai" to "05",
        "juni" to "06",
        "juli" to "07",
        "august" to "08",
        "september" to "09",
        "oktober" to "10",
        "november" to "11",
        "dezember" to "12"
    )

    fun extract(ocrResult: OcrResult): ExtractionResult {
        val text = ocrResult.fullText

        val invoiceNumber = extractSpatialInvoiceNumber(ocrResult.elements)
            ?: extractInvoiceNumber(text)
        val invoiceDate = extractSpatialDate(ocrResult.elements, invoiceNumber)
            ?: extractDate(text)

        val confidence = calculateConfidence(invoiceNumber, invoiceDate)

        return ExtractionResult(
            invoiceNumber = invoiceNumber,
            invoiceDate = invoiceDate,
            confidence = confidence
        )
    }

    private fun extractInvoiceNumber(fullText: String): String? {
        for (labelPattern in invoiceLabelPatterns) {
            for (labelMatch in labelPattern.findAll(fullText)) {
                val textAfterLabel = fullText
                    .substring(labelMatch.range.last + 1)
                    .take(100)
                val candidate = extractCandidate(textAfterLabel)
                if (candidate != null) {
                    return candidate
                }
            }
        }

        return null
    }

    private fun extractSpatialInvoiceNumber(elements: List<TextBlock>): String? {
        val positionedElements = elements.filter { it.boundingBox != null }
        val labelRegions = buildLabelRegions(positionedElements, ::isInvoiceLabel)

        for (labelRegion in labelRegions.sortedWith(
            compareBy<LabelRegion> { it.pageIndex }.thenBy { it.bounds.top }
        )) {
            val bestCandidate = positionedElements
                .asSequence()
                .filter { it.pageIndex == labelRegion.pageIndex }
                .mapNotNull { element ->
                    val candidate = extractCandidate(element.text) ?: return@mapNotNull null
                    val bounds = element.boundingBox ?: return@mapNotNull null
                    val score = spatialScore(labelRegion.bounds, bounds) ?: return@mapNotNull null
                    SpatialCandidate(value = candidate, score = score)
                }
                .minByOrNull { it.score }

            if (bestCandidate != null) {
                return bestCandidate.value
            }
        }

        return null
    }

    private fun extractSpatialDate(
        elements: List<TextBlock>,
        invoiceNumber: String?
    ): String? {
        val positionedElements = elements.filter { it.boundingBox != null }
        val dateCandidates = positionedElements.mapNotNull { element ->
            val date = extractDate(element.text) ?: return@mapNotNull null
            val bounds = element.boundingBox ?: return@mapNotNull null
            PositionedValue(
                value = date,
                bounds = bounds,
                pageIndex = element.pageIndex
            )
        }
        if (dateCandidates.isEmpty()) return null

        val dateLabelRegions = buildLabelRegions(positionedElements, ::isDateLabel)
        findBestSpatialValue(dateLabelRegions, dateCandidates)?.let { return it }

        if (invoiceNumber != null) {
            val invoiceNumberRegions = positionedElements.mapNotNull { element ->
                val candidate = extractCandidate(element.text) ?: return@mapNotNull null
                if (!candidate.equals(invoiceNumber, ignoreCase = true)) return@mapNotNull null
                LabelRegion(
                    bounds = element.boundingBox ?: return@mapNotNull null,
                    pageIndex = element.pageIndex
                )
            }
            findBestSpatialValue(invoiceNumberRegions, dateCandidates)?.let { return it }
        }

        return null
    }

    private fun findBestSpatialValue(
        anchors: List<LabelRegion>,
        candidates: List<PositionedValue>
    ): String? {
        for (anchor in anchors.sortedWith(
            compareBy<LabelRegion> { it.pageIndex }.thenBy { it.bounds.top }
        )) {
            val bestCandidate = candidates
                .asSequence()
                .filter { it.pageIndex == anchor.pageIndex }
                .mapNotNull { candidate ->
                    val score = spatialScore(anchor.bounds, candidate.bounds)
                        ?: return@mapNotNull null
                    SpatialCandidate(candidate.value, score)
                }
                .minByOrNull { it.score }
            if (bestCandidate != null) return bestCandidate.value
        }
        return null
    }

    private fun buildLabelRegions(
        elements: List<TextBlock>,
        isLabel: (String) -> Boolean
    ): List<LabelRegion> {
        val regions = mutableListOf<LabelRegion>()

        for (element in elements) {
            val bounds = element.boundingBox ?: continue
            if (isLabel(element.text)) {
                regions += LabelRegion(bounds, element.pageIndex)
                continue
            }

            val nextOnLine = elements
                .asSequence()
                .filter { candidate ->
                    candidate !== element &&
                        candidate.pageIndex == element.pageIndex &&
                        candidate.boundingBox != null &&
                        candidate.boundingBox.left >= bounds.right &&
                        verticallyOverlaps(bounds, candidate.boundingBox)
                }
                .minByOrNull { it.boundingBox!!.left }
                ?: continue

            if (isLabel("${element.text} ${nextOnLine.text}")) {
                regions += LabelRegion(
                    bounds = bounds.union(nextOnLine.boundingBox!!),
                    pageIndex = element.pageIndex
                )
            }
        }

        return regions.distinct()
    }

    private fun isInvoiceLabel(text: String): Boolean {
        return invoiceLabelPatterns.any { it.containsMatchIn(text) }
    }

    private fun isDateLabel(text: String): Boolean {
        return dateLabelPatterns.any { it.containsMatchIn(text) }
    }

    private fun spatialScore(label: OcrBounds, candidate: OcrBounds): Int? {
        if (verticallyOverlaps(label, candidate) && candidate.left >= label.right) {
            return candidate.left - label.right + abs(candidate.centerY - label.centerY)
        }

        if (candidate.top < label.bottom) return null

        val horizontalDistance = abs(candidate.centerX - label.centerX)
        val allowedHorizontalDistance = maxOf(
            label.width * 2,
            candidate.width * 2,
            120
        )
        if (horizontalDistance > allowedHorizontalDistance) return null

        return 1_000 + (candidate.top - label.bottom) * 3 + horizontalDistance
    }

    private fun verticallyOverlaps(first: OcrBounds, second: OcrBounds): Boolean {
        val overlap = minOf(first.bottom, second.bottom) - maxOf(first.top, second.top)
        return overlap > 0
    }

    private fun extractCandidate(textAfterLabel: String): String? {
        val normalized = textAfterLabel
            .trimStart()
            .trimStart(':', '#', '-', '–', '—')
            .trimStart()
            .replace(Regex("""\s*([./_-])\s*"""), "$1")

        val candidate = Regex(
            """^[A-Z0-9][A-Z0-9./_-]{1,30}""",
            RegexOption.IGNORE_CASE
        ).find(normalized)?.value
            ?.trimEnd('.', ',', ';', ':')
            ?: return null

        return candidate.takeIf(::isValidInvoiceNumber)
    }

    private fun isValidInvoiceNumber(candidate: String): Boolean {
        if (candidate.length < 2 || candidate.length > 30) return false
        // Must contain at least one digit
        if (!candidate.any { it.isDigit() }) return false
        // Should not look like a date
        if (datePatterns.any { it.containsMatchIn(candidate) }) return false
        // Should contain alphanumeric characters
        return candidate.matches(Regex("[A-Z0-9][A-Z0-9\\-./_ ]{1,29}", RegexOption.IGNORE_CASE))
    }

    private fun extractDate(fullText: String): String? {
        // Try dd.MM.yyyy
        datePatterns[0].find(fullText)?.let { match ->
            val (day, month, year) = match.destructured
            return normalizeDate(year, month, day)
        }

        // Try yyyy-MM-dd
        datePatterns[1].find(fullText)?.let { match ->
            val (year, month, day) = match.destructured
            return normalizeDate(year, month, day)
        }

        // Try dd/MM/yyyy
        datePatterns[2].find(fullText)?.let { match ->
            val (day, month, year) = match.destructured
            return normalizeDate(year, month, day)
        }

        // Try German long-form date: "01. März 2026"
        datePatterns[3].find(fullText)?.let { match ->
            val (day, monthName, year) = match.destructured
            val monthNumber = monthMap[monthName.lowercase()] ?: return@let
            return normalizeDate(year, monthNumber, day.padStart(2, '0'))
        }

        return null
    }

    private fun normalizeDate(year: String, month: String, day: String): String {
        return "$year-${month.padStart(2, '0')}-${day.padStart(2, '0')}"
    }

    private fun calculateConfidence(invoiceNumber: String?, invoiceDate: String?): Float {
        return when {
            invoiceNumber != null && invoiceDate != null -> 0.9f
            invoiceNumber != null || invoiceDate != null -> 0.5f
            else -> 0.1f
        }
    }

    private data class LabelRegion(
        val bounds: OcrBounds,
        val pageIndex: Int
    )

    private data class SpatialCandidate(
        val value: String,
        val score: Int
    )

    private data class PositionedValue(
        val value: String,
        val bounds: OcrBounds,
        val pageIndex: Int
    )
}
