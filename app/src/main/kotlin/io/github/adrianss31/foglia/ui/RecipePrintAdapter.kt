package io.github.adrianss31.foglia.ui

import android.content.Context
import android.graphics.Color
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
import android.print.pdf.PrintedPdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import io.github.adrianss31.foglia.data.Recipe
import io.github.adrianss31.foglia.data.formatDurationShort
import io.github.adrianss31.foglia.data.formatIngredientQuantity
import io.github.adrianss31.foglia.data.scaleStepText
import java.io.FileOutputStream

internal data class MeasuredPrintBlock<T>(
    val block: T,
    val height: Float,
    val keepWithNext: Boolean = false
)

internal fun <T> paginateMeasuredBlocks(
    items: List<MeasuredPrintBlock<T>>,
    pageHeight: Float,
    splitOversized: (T, Float) -> List<MeasuredPrintBlock<T>>
): List<List<T>> {
    val safePageHeight = pageHeight.coerceAtLeast(1f)
    // Expand any single block taller than one page into page-sized chunks while keeping keepWithNext intact
    val expanded = mutableListOf<MeasuredPrintBlock<T>>()
    for (item in items) {
        if (item.height > safePageHeight) {
            val pieces = splitOversized(item.block, safePageHeight)
            if (pieces.isNotEmpty()) {
                pieces.forEachIndexed { idx, piece ->
                    expanded += if (idx == pieces.lastIndex) piece.copy(keepWithNext = item.keepWithNext) else piece
                }
            } else {
                expanded += item
            }
        } else {
            expanded += item
        }
    }

    val pages = mutableListOf<MutableList<T>>()
    var currentPage = mutableListOf<T>()
    var y = 0f

    for (i in expanded.indices) {
        val item = expanded[i]
        val nextHeight = if (item.keepWithNext && i + 1 < expanded.size) expanded[i + 1].height else 0f
        val requiredHeight = if (item.keepWithNext && item.height + nextHeight <= safePageHeight) {
            item.height + nextHeight
        } else {
            item.height
        }

        if (currentPage.isNotEmpty() && y + requiredHeight > safePageHeight) {
            pages += currentPage
            currentPage = mutableListOf()
            y = 0f
        }
        currentPage += item.block
        y += item.height
    }
    if (currentPage.isNotEmpty() || pages.isEmpty()) {
        pages += currentPage
    }
    return pages
}

private sealed class PrintBlock {
    data class TextBlock(
        val text: String,
        val paint: TextPaint,
        val indentPx: Float = 0f,
        val spaceBeforePx: Float = 0f,
        val spaceAfterPx: Float = 6f,
        val keepWithNext: Boolean = false
    ) : PrintBlock()

    data class Divider(
        val spaceBeforePx: Float = 6f,
        val spaceAfterPx: Float = 10f
    ) : PrintBlock()
}

private class RecipePrintDocumentAdapter(
    private val context: Context,
    private val recipe: Recipe,
    private val currentServings: Int,
    private val includeNotes: Boolean
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null
    private var pages: List<List<PrintBlock>> = emptyList()
    private var pageWidthPt = 595
    private var pageHeightPt = 842
    private val marginPt = 44f
    private val contentWidthPx: Int
        get() = (pageWidthPt - marginPt * 2).toInt().coerceAtLeast(180)
    private val contentHeightPx: Float
        get() = (pageHeightPt - marginPt * 2 - 22f).coerceAtLeast(240f)

    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(31, 46, 36)
        textSize = 20f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }
    private val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(92, 102, 95)
        textSize = 10.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val sectionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(46, 86, 61)
        textSize = 13f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(28, 32, 29)
        textSize = 11f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val notePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(88, 96, 90)
        textSize = 10f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
    }
    private val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(130, 138, 132)
        textSize = 8.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(212, 218, 213)
        strokeWidth = 0.8f
    }

    private fun buildBlocks(): List<PrintBlock> {
        val safeBase = recipe.baseServings.coerceAtLeast(1)
        val safeTarget = currentServings.coerceAtLeast(1)
        val factor = safeTarget.toDouble() / safeBase.toDouble()
        val blocks = mutableListOf<PrintBlock>()

        blocks += PrintBlock.TextBlock(recipe.title, titlePaint, spaceAfterPx = 4f, keepWithNext = true)
        val metaParts = buildList {
            add(recipe.category)
            add("${recipe.timeMin} min")
            add(if (safeTarget == 1) "1 porzione" else "$safeTarget porzioni")
            if (recipe.tags.isNotEmpty()) add(recipe.tags.joinToString(" · ") { "#$it" })
        }
        blocks += PrintBlock.TextBlock(metaParts.joinToString("  ·  "), metaPaint, spaceAfterPx = 8f)
        blocks += PrintBlock.Divider(spaceBeforePx = 2f, spaceAfterPx = 10f)

        if (includeNotes && recipe.note.isNotBlank()) {
            blocks += PrintBlock.TextBlock("Appunti", sectionPaint, spaceAfterPx = 4f, keepWithNext = true)
            blocks += PrintBlock.TextBlock(recipe.note.trim(), notePaint, indentPx = 6f, spaceAfterPx = 10f)
        }

        if (recipe.ingredients.isNotEmpty()) {
            blocks += PrintBlock.TextBlock("Ingredienti", sectionPaint, spaceBeforePx = 2f, spaceAfterPx = 6f, keepWithNext = true)
            recipe.ingredients.forEach { ing ->
                val qty = formatIngredientQuantity(ing, factor)
                val line = if (qty.isNotBlank()) "• $qty ${ing.name}" else "• ${ing.name}"
                blocks += PrintBlock.TextBlock(line, bodyPaint, indentPx = 6f, spaceAfterPx = 4f)
            }
        }

        if (recipe.steps.isNotEmpty()) {
            blocks += PrintBlock.TextBlock("Preparazione", sectionPaint, spaceBeforePx = 12f, spaceAfterPx = 6f, keepWithNext = true)
            recipe.steps.forEachIndexed { idx, step ->
                val scaledText = scaleStepText(step.text, factor, recipe.ingredients)
                val timersSuffix = step.allDurationsSec
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(" + ") { formatDurationShort(it) }
                    ?.let { "  (⏱ $it)" }
                    .orEmpty()
                blocks += PrintBlock.TextBlock(
                    text = "${idx + 1}. $scaledText$timersSuffix",
                    paint = bodyPaint,
                    indentPx = 4f,
                    spaceAfterPx = if (includeNotes && step.note.isNotBlank()) 2f else 7f
                )
                if (includeNotes && step.note.isNotBlank()) {
                    blocks += PrintBlock.TextBlock(
                        text = "Nota: ${step.note.trim()}",
                        paint = notePaint,
                        indentPx = 16f,
                        spaceAfterPx = 7f
                    )
                }
            }
        }
        return blocks
    }

    private fun makeLayout(block: PrintBlock.TextBlock): StaticLayout {
        val availWidth = (contentWidthPx - block.indentPx.toInt()).coerceAtLeast(100)
        return StaticLayout.Builder
            .obtain(block.text, 0, block.text.length, block.paint, availWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.15f)
            .setIncludePad(false)
            .build()
    }

    private fun blockHeight(block: PrintBlock): Float = when (block) {
        is PrintBlock.Divider -> block.spaceBeforePx + 1f + block.spaceAfterPx
        is PrintBlock.TextBlock -> block.spaceBeforePx + makeLayout(block).height.toFloat() + block.spaceAfterPx
    }

    private fun splitOversizedBlock(block: PrintBlock, maxPageHeight: Float): List<MeasuredPrintBlock<PrintBlock>> {
        if (block !is PrintBlock.TextBlock) return listOf(MeasuredPrintBlock(block, blockHeight(block)))
        val layout = makeLayout(block)
        if (layout.lineCount <= 1) return listOf(MeasuredPrintBlock(block, blockHeight(block), block.keepWithNext))

        val result = mutableListOf<MeasuredPrintBlock<PrintBlock>>()
        var startLine = 0
        while (startLine < layout.lineCount) {
            val isFirstChunk = startLine == 0
            val spaceBefore = if (isFirstChunk) block.spaceBeforePx else 0f
            val baseTop = layout.getLineTop(startLine)
            var endLine = startLine
            while (endLine < layout.lineCount) {
                val isLastPossible = endLine == layout.lineCount - 1
                val spaceAfter = if (isLastPossible) block.spaceAfterPx else 0f
                val chunkHeight = spaceBefore + (layout.getLineBottom(endLine) - baseTop) + spaceAfter
                if (endLine > startLine && chunkHeight > maxPageHeight) {
                    break
                }
                endLine++
            }
            val actualLastLine = (endLine - 1).coerceAtLeast(startLine)
            val charStart = layout.getLineStart(startLine)
            val charEnd = layout.getLineEnd(actualLastLine)
            val chunkText = block.text.substring(charStart, charEnd).trimEnd('\n')
            val isLastChunk = actualLastLine == layout.lineCount - 1
            val chunkBlock = block.copy(
                text = chunkText,
                spaceBeforePx = spaceBefore,
                spaceAfterPx = if (isLastChunk) block.spaceAfterPx else 0f,
                keepWithNext = if (isLastChunk) block.keepWithNext else false
            )
            result += MeasuredPrintBlock(chunkBlock, blockHeight(chunkBlock), chunkBlock.keepWithNext)
            startLine = actualLastLine + 1
        }
        return result
    }

    private fun paginate(blocks: List<PrintBlock>): List<List<PrintBlock>> {
        val measured = blocks.map { b ->
            MeasuredPrintBlock(
                block = b,
                height = blockHeight(b),
                keepWithNext = (b as? PrintBlock.TextBlock)?.keepWithNext == true
            )
        }
        return paginateMeasuredBlocks(
            items = measured,
            pageHeight = contentHeightPx,
            splitOversized = ::splitOversizedBlock
        )
    }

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
        pdfDocument = PrintedPdfDocument(context, newAttributes)
        val mediaSize = newAttributes.mediaSize
        if (mediaSize != null) {
            pageWidthPt = ((mediaSize.widthMils / 1000f) * 72f).toInt().coerceAtLeast(300)
            pageHeightPt = ((mediaSize.heightMils / 1000f) * 72f).toInt().coerceAtLeast(400)
        }
        pages = paginate(buildBlocks())
        val safeFileName = recipe.title
            .replace(Regex("""[^\p{L}\p{N}\s_-]"""), "")
            .trim()
            .ifEmpty { "ricetta_foglia" } + ".pdf"
        val info = PrintDocumentInfo.Builder(safeFileName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pages.size)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pageRanges: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        val doc = pdfDocument
        if (doc == null) {
            callback.onWriteFailed("Documento PDF non inizializzato")
            return
        }
        try {
            val totalPages = pages.size
            for (pageIndex in pages.indices) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return
                }
                if (!isPageInRanges(pageIndex, pageRanges)) continue
                val page: PdfDocument.Page = doc.startPage(pageIndex)
                val canvas = page.canvas
                var y = marginPt
                for (block in pages[pageIndex]) {
                    when (block) {
                        is PrintBlock.Divider -> {
                            y += block.spaceBeforePx
                            canvas.drawLine(marginPt, y, pageWidthPt - marginPt, y, dividerPaint)
                            y += 1f + block.spaceAfterPx
                        }
                        is PrintBlock.TextBlock -> {
                            y += block.spaceBeforePx
                            val layout = makeLayout(block)
                            canvas.save()
                            canvas.translate(marginPt + block.indentPx, y)
                            layout.draw(canvas)
                            canvas.restore()
                            y += layout.height.toFloat() + block.spaceAfterPx
                        }
                    }
                }
                val footerText = "Foglia · Pagina ${pageIndex + 1} di $totalPages"
                canvas.drawText(footerText, marginPt, pageHeightPt - marginPt * 0.55f, footerPaint)
                doc.finishPage(page)
            }
            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
            }
            callback.onWriteFinished(pageRanges)
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        } finally {
            doc.close()
            pdfDocument = null
        }
    }

    private fun isPageInRanges(pageIndex: Int, ranges: Array<out PageRange>): Boolean {
        return ranges.any { r ->
            r == PageRange.ALL_PAGES || (pageIndex >= r.start && pageIndex <= r.end)
        }
    }
}

fun printRecipeDocument(
    context: Context,
    recipe: Recipe,
    currentServings: Int,
    includeNotes: Boolean
) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val jobName = "Foglia - ${recipe.title}"
    val adapter = RecipePrintDocumentAdapter(
        context = context,
        recipe = recipe,
        currentServings = currentServings,
        includeNotes = includeNotes
    )
    printManager.print(jobName, adapter, PrintAttributes.Builder().build())
}
