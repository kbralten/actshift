package ca.bralten.actshift.data.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import ca.bralten.actshift.domain.ChecklistHistoryRange
import ca.bralten.actshift.domain.ChecklistMatrixData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class ChecklistExportManager(
  private val context: Context,
) {
  private val fileDateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

  fun buildFileName(
    range: ChecklistHistoryRange,
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): String {
    val datePart = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zoneId).format(fileDateFormatter)
    val slug =
      when (range) {
        ChecklistHistoryRange.LAST_14_DAYS -> "14d"
        ChecklistHistoryRange.LAST_30_DAYS -> "30d"
        ChecklistHistoryRange.LAST_90_DAYS -> "90d"
        ChecklistHistoryRange.ALL_TIME -> "all"
      }
    return "actshift-checklist-$slug-$datePart.pdf"
  }

  suspend fun exportToCacheForShare(
    matrix: ChecklistMatrixData,
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): Uri =
    withContext(Dispatchers.IO) {
      val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
      exportDir.listFiles()?.forEach { it.delete() }
      val file = File(exportDir, buildFileName(matrix.range, nowMs, zoneId))
      file.outputStream().use { stream ->
        ChecklistPdfExporter.writeToStream(matrix, stream, zoneId, nowMs)
      }
      FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
      )
    }

  suspend fun exportToUri(
    targetUri: Uri,
    matrix: ChecklistMatrixData,
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ) = withContext(Dispatchers.IO) {
    val stream =
      context.contentResolver.openOutputStream(targetUri)
        ?: error("Unable to open destination for PDF export.")
    stream.use { output ->
      ChecklistPdfExporter.writeToStream(matrix, output, zoneId, nowMs)
    }
  }

  fun createShareIntent(uri: Uri): Intent {
    val sendIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "Daily Checklist Log (ActShift)")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    return Intent.createChooser(sendIntent, "Share Checklist PDF")
  }
}
