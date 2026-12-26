package com.naituw.humaninloop.mock

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Pure-JVM deterministic payload generators for realistic mock attachments (valid PNGs, valid PDF,
 * self-contained HTML report, Markdown plan, and unified source diff).
 *
 * Every generated file is structurally valid so Android viewers (`BitmapFactory`, `PdfRenderer`,
 * `HtmlSandboxViewer`, `WebMarkdownView`, and `SourceTextViewer`) render real content offline.
 */
object MockPayloads {

    /** Generates a valid RGB PNG image with subtle horizontal bar stripes matching [accentRgb]. */
    fun pngChart(width: Int = 320, height: Int = 180, accentRgb: Triple<Int, Int, Int> = Triple(59, 130, 246)): ByteArray {
        val raw = ByteArrayOutputStream((width * 3 + 1) * height)
        val (ar, ag, ab) = accentRgb
        for (y in 0 until height) {
            raw.write(0) // filter type 0 (None)
            val isGrid = y % 36 == 0
            val barRow = (y / 28) % 2 == 1
            val barWidth = when ((y / 28) % 5) {
                0 -> (width * 0.72).toInt()
                1 -> (width * 0.45).toInt()
                2 -> (width * 0.86).toInt()
                3 -> (width * 0.58).toInt()
                else -> (width * 0.64).toInt()
            }
            for (x in 0 until width) {
                val inBorder = x < 4 || y < 4 || x >= width - 4 || y >= height - 4
                val inBar = barRow && x in 20 until barWidth && (y % 28) in 6..22
                when {
                    inBorder -> {
                        raw.write(215); raw.write(222); raw.write(232)
                    }
                    inBar -> {
                        raw.write(ar); raw.write(ag); raw.write(ab)
                    }
                    isGrid -> {
                        raw.write(235); raw.write(239); raw.write(245)
                    }
                    else -> {
                        raw.write(248); raw.write(250); raw.write(252)
                    }
                }
            }
        }
        val deflated = zlibCompress(raw.toByteArray())
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(pngChunk("IHDR", ihdrBytes(width, height)))
        out.write(pngChunk("IDAT", deflated))
        out.write(pngChunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    /** Small base64 PNG thumbnail suitable for `AssetRef.thumb`. */
    fun pngThumbnailBase64(accentRgb: Triple<Int, Int, Int> = Triple(59, 130, 246)): String =
        Base64.getEncoder().encodeToString(pngChart(width = 64, height = 36, accentRgb = accentRgb))

    /** Generates a minimal, spec-compliant single-page PDF 1.4 document parseable by Android `PdfRenderer`. */
    fun samplePdf(title: String = "Rollout Brief", lines: List<String> = DEFAULT_PDF_LINES): ByteArray {
        val streamBuilder = StringBuilder()
        streamBuilder.append("BT\n/F1 18 Tf\n54 736 Td\n(")
        streamBuilder.append(escapePdf(title))
        streamBuilder.append(") Tj\n/F1 11 Tf\n0 -26 Td\n")
        for (line in lines) {
            streamBuilder.append("(").append(escapePdf(line)).append(") Tj\n0 -16 Td\n")
        }
        streamBuilder.append("ET\n")
        val contentStream = streamBuilder.toString().toByteArray(Charsets.US_ASCII)

        val objects = listOf(
            "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n",
            "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n",
            "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>\nendobj\n",
            "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n",
            "5 0 obj\n<< /Length ${contentStream.size} >>\nstream\n${String(contentStream, Charsets.US_ASCII)}endstream\nendobj\n",
        )

        val buf = ByteArrayOutputStream()
        fun writeAscii(s: String) = buf.write(s.toByteArray(Charsets.US_ASCII))
        writeAscii("%PDF-1.4\n")
        val offsets = ArrayList<Int>(objects.size)
        for (obj in objects) {
            offsets.add(buf.size())
            writeAscii(obj)
        }
        val xrefOffset = buf.size()
        writeAscii("xref\n0 ${objects.size + 1}\n")
        writeAscii("0000000000 65535 f \n")
        for (off in offsets) {
            writeAscii("%010d 00000 n \n".format(off))
        }
        writeAscii("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return buf.toByteArray()
    }

    /** Generates a self-contained HTML report ideal for `HtmlSandboxViewer` Element/Area/Text annotations. */
    fun sampleHtmlReport(): ByteArray = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1" />
          <title>Schema Migration Benchmark</title>
          <style>
            :root { color-scheme: light dark; font-family: -apple-system, BlinkMacSystemFont, sans-serif; }
            body { margin: 20px; line-height: 1.5; }
            .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 12px; margin: 16px 0; }
            .card { border: 1px solid rgba(128,128,128,0.28); border-radius: 12px; padding: 12px 14px; }
            .metric { font-size: 22px; font-weight: 700; margin-top: 4px; }
            table { width: 100%; border-collapse: collapse; margin-top: 12px; }
            th, td { border: 1px solid rgba(128,128,128,0.25); padding: 8px 10px; text-align: left; }
            .badge { display: inline-block; padding: 2px 8px; border-radius: 999px; font-size: 12px; background: rgba(59,130,246,0.16); }
          </style>
        </head>
        <body>
          <h1>Users Table Migration Benchmark</h1>
          <p>Shadow replay across 210M synthetic rows comparing dual-write against a short maintenance cutover.</p>
          <div class="grid">
            <div class="card" data-card="p99">
              <div class="badge">Dual-Write</div>
              <div class="metric">14.2 ms</div>
              <p>p99 write latency during backfill (batch size 5,000).</p>
            </div>
            <div class="card" data-card="lag">
              <div class="badge">Replica Lag</div>
              <div class="metric">6.8 s</div>
              <p>Peak read-replica lag under throttled backfill workers.</p>
            </div>
            <div class="card" data-card="window">
              <div class="badge">Cutover</div>
              <div class="metric">0 min</div>
              <p>No write lock required when feature flag switches reads.</p>
            </div>
          </div>
          <table>
            <thead><tr><th>Strategy</th><th>Write Downtime</th><th>Rollback Complexity</th><th>Verified</th></tr></thead>
            <tbody>
              <tr><td>Online Dual-Write</td><td>0 min</td><td>Medium (delta reconciliation)</td><td>Shadow pass</td></tr>
              <tr><td>Maintenance Window</td><td>8 min</td><td>Low (single snapshot)</td><td>Shadow pass</td></tr>
            </tbody>
          </table>
        </body>
        </html>
    """.trimIndent().toByteArray(Charsets.UTF_8)

    /** Generates a rich Markdown design plan attachment. */
    fun sampleMarkdownPlan(): ByteArray = """
        # Migration Plan: `users.locale` Backfill

        ## Summary
        Add a non-nullable `locale` column to `users` and backfill historical records in bounded batches
        without stalling online traffic.

        ## Verification Checklist
        1. Dry-run shadow replay with batch size `5000`.
        2. Alert threshold on `replica_lag_seconds > 30`.
        3. Verify rollback trigger cleans dual-write queue cleanly.

        ## Reference Links
        - [Runbook documentation](https://example.com/docs/migrations)
        - [Support contact](mailto:dev@example.invalid)
    """.trimIndent().toByteArray(Charsets.UTF_8)

    /** Generates a unified diff attachment for `SourceTextViewer`. */
    fun sampleDiff(): ByteArray = """
        diff --git a/migrations/0042_users_locale.sql b/migrations/0042_users_locale.sql
        new file mode 100644
        index 0000000..8b4a1c2
        --- /dev/null
        +++ b/migrations/0042_users_locale.sql
        @@ -0,0 +1,11 @@
        +-- Add locale and timezone defaults with zero table rewrite on PostgreSQL 15+.
        +ALTER TABLE users
        +  ADD COLUMN locale TEXT NOT NULL DEFAULT 'en',
        +  ADD COLUMN timezone TEXT NOT NULL DEFAULT 'UTC';
        +
        +CREATE INDEX CONCURRENTLY idx_users_locale_updated
        +  ON users (locale, updated_at)
        +  WHERE archived_at IS NULL;
    """.trimIndent().toByteArray(Charsets.UTF_8)

    private val DEFAULT_PDF_LINES = listOf(
        "AskHuman Synthetic Rollout Brief",
        "Target Table: users (210M rows in shadow environment)",
        "Recommended Strategy: Online dual-write with batch size 5000",
        "Pause Threshold: replica_lag_seconds > 30s",
        "Rollback: Flip read-routing flag back to primary column",
    )

    private fun escapePdf(raw: String): String =
        raw.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")

    private fun ihdrBytes(width: Int, height: Int): ByteArray {
        val baos = ByteArrayOutputStream(13)
        DataOutputStream(baos).use { out ->
            out.writeInt(width)
            out.writeInt(height)
            out.writeByte(8) // bit depth
            out.writeByte(2) // color type: Truecolor RGB
            out.writeByte(0) // compression
            out.writeByte(0) // filter
            out.writeByte(0) // interlace
        }
        return baos.toByteArray()
    }

    private fun pngChunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }
        val baos = ByteArrayOutputStream(12 + data.size)
        DataOutputStream(baos).use { out ->
            out.writeInt(data.size)
            out.write(typeBytes)
            out.write(data)
            out.writeInt(crc.value.toInt())
        }
        return baos.toByteArray()
    }

    private fun zlibCompress(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }
}
