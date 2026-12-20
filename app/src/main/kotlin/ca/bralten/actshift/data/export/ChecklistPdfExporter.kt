package ca.bralten.actshift.data.export

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import ca.bralten.actshift.domain.ChecklistMatrixBuilder
import ca.bralten.actshift.domain.ChecklistMatrixData
import ca.bralten.actshift.domain.model.ChecklistLogStatus
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Generates a landscape columnar matrix PDF for the Daily Checklist maintenance log,
 * using vector-drawn status symbols for crisp cross-viewer rendering.
 */
object ChecklistPdfExporter {

  private const val PAGE_WIDTH = 792 // Landscape Letter
  private const val PAGE_HEIGHT = 612
  private const val MARGIN = 32f
  private const val CONTENT_WIDTH = PAGE_WIDTH - 2f * MARGIN
  private const val PAGE_BOTTOM_Y = 568f

  private const val DATE_COL_WIDTH = 78f
  private const val TASK_COL_WIDTH = 52f
  private const val MAX_TASKS_PER_PAGE = 12 // 78 + 12 * 52 = 702 <= 728
  private const val HEADER_ROW_HEIGHT = 44f
  private const val DATA_ROW_HEIGHT = 18f

  private const val COLOR_INK = 0xFF1A1C19.toInt()
  private const val COLOR_MUTED = 0xFF4F544D.toInt()
  private const val COLOR_BORDER = 0xFFC5C8BE.toInt()
  private const val COLOR_SURFACE_TINT = 0xFFF4F6F0.toInt()
  private const val COLOR_ACCENT = 0xFF476857.toInt()

  private val exportDateFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
  private val rowDateFormatter = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US)

  fun writeToStream(
    matrix: ChecklistMatrixData,
    outputStream: OutputStream,
    zoneId: ZoneId = ZoneId.systemDefault(),
    generatedAtMs: Long = System.currentTimeMillis(),
  ) {
    val document = PdfDocument()
    try {
      val paints = ChecklistPdfPaints()
      val indexedColumns = matrix.columns.mapIndexed { idx, item -> idx to item }
      val columnChunks = ChecklistMatrixBuilder.chunkColumns(indexedColumns, MAX_TASKS_PER_PAGE)
      var pageNumber = 1

      for ((chunkIndex, chunk) in columnChunks.withIndex()) {
        val chunkLabel =
          if (columnChunks.size > 1) "Tasks ${chunkIndex + 1} of ${columnChunks.size}" else null

        if (matrix.columns.isEmpty()) {
          val page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
          val canvas = page.canvas
          val y = drawHeader(canvas, paints, matrix, generatedAtMs, zoneId, chunkLabel)
          canvas.drawText("No checklist tasks recorded yet.", MARGIN, y + 18f, paints.bodyMuted)
          drawFooter(canvas, paints, pageNumber)
          document.finishPage(page)
          pageNumber += 1
          continue
        }

        var rowIndex = 0
        var firstPageOfChunk = true
        while (rowIndex < matrix.rows.size || firstPageOfChunk) {
          val page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
          val canvas = page.canvas
          var cursorY =
            if (firstPageOfChunk && chunkIndex == 0) {
              drawHeader(canvas, paints, matrix, generatedAtMs, zoneId, chunkLabel)
            } else {
              drawContinuationHeader(canvas, paints, matrix, chunkLabel)
            }

          cursorY = drawTableHeader(canvas, paints, chunk.map { it.second.title }, cursorY)

          while (rowIndex < matrix.rows.size && cursorY + DATA_ROW_HEIGHT <= PAGE_BOTTOM_Y) {
            val row = matrix.rows[rowIndex]
            val statuses = chunk.map { (origIdx, _) -> row.cells.getOrNull(origIdx) }
            drawDataRow(canvas, paints, row.logicalDate.format(rowDateFormatter), statuses, rowIndex % 2 == 1, cursorY)
            cursorY += DATA_ROW_HEIGHT
            rowIndex += 1
          }

          drawFooter(canvas, paints, pageNumber)
          document.finishPage(page)
          pageNumber += 1
          firstPageOfChunk = false
          if (matrix.rows.isEmpty()) break
        }
      }

      document.writeTo(outputStream)
      outputStream.flush()
    } finally {
      document.close()
    }
  }

  private fun drawHeader(
    canvas: Canvas,
    paints: ChecklistPdfPaints,
    matrix: ChecklistMatrixData,
    generatedAtMs: Long,
    zoneId: ZoneId,
    chunkLabel: String?,
  ): Float {
    var y = MARGIN
    canvas.drawText("Daily Checklist — Maintenance Log", MARGIN, y + 14f, paints.title)
    y += 20f

    val exportedDate = ZonedDateTime.ofInstant(Instant.ofEpochMilli(generatedAtMs), zoneId).format(exportDateFormatter)
    val span = "${matrix.startDate.format(exportDateFormatter)} – ${matrix.endDate.format(exportDateFormatter)}"
    val chunkPart = if (chunkLabel != null) " · $chunkLabel" else ""
    canvas.drawText("ActShift · ${matrix.range.label} ($span)$chunkPart · Exported $exportedDate", MARGIN, y + 10f, paints.subtitle)
    y += 18f

    // Compact legend strip
    val legendHeight = 24f
    val legendRect = RectF(MARGIN, y, MARGIN + CONTENT_WIDTH, y + legendHeight)
    canvas.drawRoundRect(legendRect, 5f, 5f, paints.surfaceFill)
    canvas.drawRoundRect(legendRect, 5f, 5f, paints.borderStroke)

    val centerY = y + legendHeight / 2f
    var x = MARGIN + 12f
    canvas.drawText("Legend:", x, centerY + 3f, paints.tableHeader)
    x += 50f

    drawLegendEntry(canvas, paints, x, centerY, null, "Not open / Resting")
    x += 126f
    drawLegendEntry(canvas, paints, x, centerY, ChecklistLogStatus.IGNORED, "Ignored")
    x += 80f
    drawLegendEntry(canvas, paints, x, centerY, ChecklistLogStatus.DONE, "Done")
    x += 72f
    drawLegendEntry(canvas, paints, x, centerY, ChecklistLogStatus.DEFERRED, "Deferred")
    x += 86f
    drawLegendEntry(canvas, paints, x, centerY, ChecklistLogStatus.SKIPPED, "Skipped")

    return y + legendHeight + 12f
  }

  private fun drawLegendEntry(
    canvas: Canvas,
    paints: ChecklistPdfPaints,
    startX: Float,
    centerY: Float,
    status: ChecklistLogStatus?,
    label: String,
  ) {
    if (status != null) {
      drawCellGlyph(canvas, paints, startX + 5f, centerY, status)
    } else {
      canvas.drawText("—", startX + 2f, centerY + 3f, paints.smallMuted)
    }
    canvas.drawText(label, startX + 16f, centerY + 3f, paints.smallMuted)
  }

  private fun drawContinuationHeader(
    canvas: Canvas,
    paints: ChecklistPdfPaints,
    matrix: ChecklistMatrixData,
    chunkLabel: String?,
  ): Float {
    val y = MARGIN
    val suffix = if (chunkLabel != null) " · $chunkLabel" else ""
    canvas.drawText("Daily Checklist — Maintenance Log (${matrix.range.label})$suffix — continued", MARGIN, y + 10f, paints.subtitle)
    canvas.drawLine(MARGIN, y + 16f, MARGIN + CONTENT_WIDTH, y + 16f, paints.borderStroke)
    return y + 24f
  }

  private fun drawTableHeader(
    canvas: Canvas,
    paints: ChecklistPdfPaints,
    titles: List<String>,
    startY: Float,
  ): Float {
    val tableWidth = DATE_COL_WIDTH + titles.size * TASK_COL_WIDTH
    val headerRect = RectF(MARGIN, startY, MARGIN + tableWidth, startY + HEADER_ROW_HEIGHT)
    canvas.drawRect(headerRect, paints.surfaceFill)
    canvas.drawRect(headerRect, paints.borderStroke)

    canvas.drawText("Date", MARGIN + 6f, startY + HEADER_ROW_HEIGHT / 2f + 3f, paints.tableHeader)

    var x = MARGIN + DATE_COL_WIDTH
    for (title in titles) {
      canvas.drawLine(x, startY, x, startY + HEADER_ROW_HEIGHT, paints.borderStroke)
      val clipped = TextUtils.ellipsize(title, paints.headerTitle, TASK_COL_WIDTH - 6f, TextUtils.TruncateAt.END).toString()
      val words = wrapTwoLines(clipped, paints.headerTitle, TASK_COL_WIDTH - 6f)
      if (words.size == 1) {
        canvas.drawText(words[0], x + TASK_COL_WIDTH / 2f, startY + HEADER_ROW_HEIGHT / 2f + 3f, paints.headerTitle)
      } else {
        canvas.drawText(words[0], x + TASK_COL_WIDTH / 2f, startY + HEADER_ROW_HEIGHT / 2f - 2f, paints.headerTitle)
        canvas.drawText(words[1], x + TASK_COL_WIDTH / 2f, startY + HEADER_ROW_HEIGHT / 2f + 9f, paints.headerTitle)
      }
      x += TASK_COL_WIDTH
    }
    return startY + HEADER_ROW_HEIGHT
  }

  private fun wrapTwoLines(
    text: String,
    paint: TextPaint,
    maxWidth: Float,
  ): List<String> {
    if (paint.measureText(text) <= maxWidth) return listOf(text)
    val split = text.indexOf(' ')
    if (split > 0) {
      val line1 = TextUtils.ellipsize(text.substring(0, split), paint, maxWidth, TextUtils.TruncateAt.END).toString()
      val line2 = TextUtils.ellipsize(text.substring(split + 1).trim(), paint, maxWidth, TextUtils.TruncateAt.END).toString()
      return listOf(line1, line2)
    }
    return listOf(TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString())
  }

  private fun drawDataRow(
    canvas: Canvas,
    paints: ChecklistPdfPaints,
    dateLabel: String,
    statuses: List<ChecklistLogStatus?>,
    shaded: Boolean,
    startY: Float,
  ) {
    val tableWidth = DATE_COL_WIDTH + statuses.size * TASK_COL_WIDTH
    val rowRect = RectF(MARGIN, startY, MARGIN + tableWidth, startY + DATA_ROW_HEIGHT)
    if (shaded) {
      canvas.drawRect(rowRect, paints.rowTintFill)
    }
    canvas.drawLine(MARGIN, startY + DATA_ROW_HEIGHT, MARGIN + tableWidth, startY + DATA_ROW_HEIGHT, paints.borderStroke)
    canvas.drawLine(MARGIN, startY, MARGIN, startY + DATA_ROW_HEIGHT, paints.borderStroke)
    canvas.drawLine(MARGIN + tableWidth, startY, MARGIN + tableWidth, startY + DATA_ROW_HEIGHT, paints.borderStroke)

    canvas.drawText(dateLabel, MARGIN + 6f, startY + DATA_ROW_HEIGHT / 2f + 3f, paints.rowDate)

    var x = MARGIN + DATE_COL_WIDTH
    val centerY = startY + DATA_ROW_HEIGHT / 2f
    for (status in statuses) {
      canvas.drawLine(x, startY, x, startY + DATA_ROW_HEIGHT, paints.borderStroke)
      if (status != null) {
        drawCellGlyph(canvas, paints, x + TASK_COL_WIDTH / 2f, centerY, status)
      }
      x += TASK_COL_WIDTH
    }
  }

  private fun drawCellGlyph(
    canvas: Canvas,
    paints: ChecklistPdfPaints,
    cx: Float,
    cy: Float,
    status: ChecklistLogStatus,
  ) {
    val half = 4.2f
    when (status) {
      ChecklistLogStatus.IGNORED -> {
        canvas.drawRect(cx - half, cy - half, cx + half, cy + half, paints.glyphStroke)
      }
      ChecklistLogStatus.DONE -> {
        canvas.drawRect(cx - half, cy - half, cx + half, cy + half, paints.glyphFillAccent)
      }
      ChecklistLogStatus.DEFERRED -> {
        canvas.drawCircle(cx, cy, 2.4f, paints.glyphFillMuted)
      }
      ChecklistLogStatus.SKIPPED -> {
        canvas.drawLine(cx - half, cy - half, cx + half, cy + half, paints.glyphCross)
        canvas.drawLine(cx - half, cy + half, cx + half, cy - half, paints.glyphCross)
      }
    }
  }

  private fun drawFooter(
    canvas: Canvas,
    paints: ChecklistPdfPaints,
    pageNumber: Int,
  ) {
    val y = PAGE_HEIGHT - 18f
    canvas.drawText("ActShift · Daily Checklist (no streaks, no overdue scoring)", MARGIN, y, paints.smallMuted)
    val pageText = "Page $pageNumber"
    val width = paints.smallMuted.measureText(pageText)
    canvas.drawText(pageText, MARGIN + CONTENT_WIDTH - width, y, paints.smallMuted)
  }

  private class ChecklistPdfPaints {
    val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_INK
      textSize = 14f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val subtitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_MUTED
      textSize = 9f
    }
    val tableHeader = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_INK
      textSize = 8.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val headerTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_INK
      textSize = 7.5f
      typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      textAlign = Paint.Align.CENTER
    }
    val rowDate = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_INK
      textSize = 8f
    }
    val bodyMuted = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_MUTED
      textSize = 9.5f
    }
    val smallMuted = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_MUTED
      textSize = 8f
    }
    val borderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_BORDER
      style = Paint.Style.STROKE
      strokeWidth = 0.6f
    }
    val surfaceFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_SURFACE_TINT
      style = Paint.Style.FILL
    }
    val rowTintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = 0xFFFAFBF8.toInt()
      style = Paint.Style.FILL
    }
    val glyphStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_MUTED
      style = Paint.Style.STROKE
      strokeWidth = 1.0f
    }
    val glyphFillAccent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_ACCENT
      style = Paint.Style.FILL
    }
    val glyphFillMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_MUTED
      style = Paint.Style.FILL
    }
    val glyphCross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = COLOR_MUTED
      style = Paint.Style.STROKE
      strokeWidth = 1.2f
      strokeCap = Paint.Cap.ROUND
    }
  }
}
