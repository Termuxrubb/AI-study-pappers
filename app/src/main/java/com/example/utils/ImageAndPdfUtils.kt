package com.example.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.example.AppConfig
import com.example.R
import com.example.data.ExamAttemptRecord
import com.example.data.UploadedPaperFile
import com.example.data.formatMarks
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

object ImageAndPdfUtils {

    fun isSupportedPaperMime(mimeType: String, fileName: String): Boolean {
        val lowerName = fileName.lowercase()
        val lowerMime = mimeType.lowercase()
        return lowerMime == "application/pdf" ||
            lowerMime.startsWith("image/") ||
            lowerName.endsWith(".pdf") ||
            lowerName.endsWith(".jpg") ||
            lowerName.endsWith(".jpeg") ||
            lowerName.endsWith(".png") ||
            lowerName.endsWith(".webp")
    }

    fun readUploadedFileMeta(context: Context, uri: Uri): UploadedPaperFile {
        var name = "question_paper"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        val detectedMime = context.contentResolver.getType(uri) ?: when {
            name.lowercase().endsWith(".pdf") -> "application/pdf"
            name.lowercase().endsWith(".png") -> "image/png"
            name.lowercase().endsWith(".webp") -> "image/webp"
            else -> "image/jpeg"
        }
        return UploadedPaperFile(
            uriString = uri.toString(),
            fileName = name,
            mimeType = detectedMime,
            sizeBytes = size
        )
    }

    fun readFileBytes(context: Context, uri: Uri): ByteArray? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.readBytes()
            }
        }.getOrNull()
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%.0f KB", kb)
    }

    fun renderPdfFirstPagePreview(context: Context, uri: Uri): Bitmap? {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    val page = renderer.openPage(0)
                    val targetWidth = 640
                    val ratio = targetWidth.toFloat() / max(1, page.width)
                    val targetHeight = max(1, (page.height * ratio).toInt())
                    val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    bitmap
                }
            }
        }.getOrNull()
    }

    fun decodeSampledBitmap(context: Context, uri: Uri, maxDim: Int = 1280): Bitmap? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            var sample = 1
            while (boundsOpts.outWidth / sample > maxDim || boundsOpts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null
            downscaleBitmap(decoded, maxDim)
        }.getOrNull()
    }

    fun decodeBitmapFromFile(path: String, maxDim: Int = 1280): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            var sample = 1
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decoded = BitmapFactory.decodeFile(
                path,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null
            downscaleBitmap(decoded, maxDim)
        }.getOrNull()
    }

    fun downscaleBitmap(source: Bitmap, maxDimension: Int): Bitmap {
        val width = source.width
        val height = source.height
        val longest = max(width, height)
        if (longest <= maxDimension) return source
        val scale = maxDimension.toFloat() / longest.toFloat()
        val newW = max(1, (width * scale).toInt())
        val newH = max(1, (height * scale).toInt())
        return Bitmap.createScaledBitmap(source, newW, newH, true)
    }

    /**
     * Fast on-device blur check using discrete Laplacian variance on a downsampled grayscale buffer.
     * Higher scores indicate sharper handwritten strokes and text edges.
     */
    fun computeLaplacianSharpness(bitmap: Bitmap): Double {
        val small = downscaleBitmap(bitmap, 200)
        val w = small.width
        val h = small.height
        if (w < 4 || h < 4) return 0.0

        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        val luma = DoubleArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = 0.299 * r + 0.587 * g + 0.114 * b
        }

        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val lap = 4.0 * luma[idx] - luma[idx - 1] - luma[idx + 1] - luma[idx - w] - luma[idx + w]
                sum += lap
                sumSq += lap * lap
                count++
            }
        }
        if (count == 0) return 0.0
        val mean = sum / count
        return (sumSq / count) - (mean * mean)
    }

    fun saveBitmapToInternalFile(
        context: Context,
        bitmap: Bitmap,
        subDir: String,
        fileName: String,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG,
        quality: Int = 88
    ): File {
        val dir = File(context.filesDir, subDir).apply { if (!exists()) mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { out ->
            bitmap.compress(format, quality, out)
            out.flush()
        }
        return file
    }

    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, displayName: String): Boolean {
        return runCatching {
            val resolver = context.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$displayName.png")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/FutureDrop")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                ?: return false
            resolver.openOutputStream(uri)?.use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.flush()
            } ?: return false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
            }
            true
        }.getOrDefault(false)
    }

    fun shareImageFile(context: Context, file: File, shareTitle: String = "Future Drop Certificate") {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, shareTitle)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, shareTitle))
    }

    /**
     * Renders a crisp 1920x1080 (16:9) golden certificate bitmap directly for guaranteed
     * high-resolution History thumbnails, Gallery saves, and sharing.
     */
    fun renderCertificateBitmap(context: Context, record: ExamAttemptRecord): Bitmap {
        val width = 1920
        val height = 1080
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val cinzelTypeface = runCatching { ResourcesCompat.getFont(context, R.font.cinzel) }
            .getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.BOLD)
        val bodyTypeface = runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans) }
            .getOrNull() ?: Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

        // Rich ivory-to-warm-gold radiant gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.parseColor("#FFFDF6"),
                    Color.parseColor("#FDF3D3"),
                    Color.parseColor("#F5E2AA"),
                    Color.parseColor("#FFFBF0")
                ),
                floatArrayOf(0f, 0.35f, 0.7f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Outer metallic gold gradient frame
        val goldShader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(
                Color.parseColor("#9B6B16"),
                Color.parseColor("#E5B94C"),
                Color.parseColor("#FBE394"),
                Color.parseColor("#C7922A"),
                Color.parseColor("#8D5F10")
            ),
            null,
            Shader.TileMode.CLAMP
        )

        val outerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 22f
            shader = goldShader
        }
        canvas.drawRect(44f, 44f, width - 44f, height - 44f, outerBorder)

        val innerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = Color.parseColor("#B88725")
        }
        canvas.drawRect(78f, 78f, width - 78f, height - 78f, innerBorder)

        // Corner diamond accents
        val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = goldShader }
        listOf(
            78f to 78f,
            width - 78f to 78f,
            78f to height - 78f,
            width - 78f to height - 78f
        ).forEach { (cx, cy) ->
            canvas.drawCircle(cx, cy, 14f, cornerPaint)
        }

        // Logo crest circle centered at top
        val logoRaw = BitmapFactory.decodeResource(context.resources, R.drawable.img_future_drop_logo)
        if (logoRaw != null) {
            val logoSize = 148
            val scaled = Bitmap.createScaledBitmap(logoRaw, logoSize, logoSize, true)
            val left = (width - logoSize) / 2f
            val top = 112f
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.parseColor("#0A1A3F")
            }
            canvas.drawCircle(width / 2f, top + logoSize / 2f, logoSize / 2f + 10f, cornerPaint)
            canvas.drawCircle(width / 2f, top + logoSize / 2f, logoSize / 2f + 4f, ringPaint)
            val path = android.graphics.Path().apply {
                addCircle(width / 2f, top + logoSize / 2f, logoSize / 2f, android.graphics.Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(path)
            canvas.drawBitmap(scaled, left, top, Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
        }

        // Institute Name
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(cinzelTypeface, Typeface.BOLD)
            textSize = 30f
            color = Color.parseColor("#0A1A3F")
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.25f
        }
        canvas.drawText("FUTURE DROP", width / 2f, 308f, brandPaint)

        // Large golden CERTIFICATE title
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(cinzelTypeface, Typeface.BOLD)
            textSize = 104f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.14f
            shader = LinearGradient(
                520f, 320f, 1400f, 440f,
                intArrayOf(
                    Color.parseColor("#8D5F10"),
                    Color.parseColor("#D4A12E"),
                    Color.parseColor("#F5D77A"),
                    Color.parseColor("#9B6B16")
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawText("CERTIFICATE", width / 2f, 412f, titlePaint)

        // Divider line under title
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 3f
            shader = goldShader
        }
        canvas.drawLine(500f, 444f, width - 500f, 444f, linePaint)

        // Student Name
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(cinzelTypeface, Typeface.BOLD)
            textSize = 68f
            color = Color.parseColor("#0A1A3F")
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(record.studentDetails.fullName.ifBlank { "Student" }, width / 2f, 545f, namePaint)

        // Details grid box
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyTypeface, Typeface.NORMAL)
            textSize = 31f
            color = Color.parseColor("#1B2D52")
            textAlign = Paint.Align.CENTER
        }
        val boldMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyTypeface, Typeface.BOLD)
            textSize = 33f
            color = Color.parseColor("#0A1A3F")
            textAlign = Paint.Align.CENTER
        }

        val classText = "Class ${record.studentDetails.studentClass}"
        val schoolText = record.studentDetails.schoolName
        val boardLangText = "${record.studentDetails.boardOrMedium}  •  ${record.paperAnalysis.language}"
        canvas.drawText("$classText   |   $schoolText", width / 2f, 616f, metaPaint)
        canvas.drawText(
            "${record.paperAnalysis.subject}   •   $boardLangText",
            width / 2f,
            668f,
            boldMetaPaint
        )

        // Marks Highlight Badge
        val badgeRect = RectF(width / 2f - 290f, 718f, width / 2f + 290f, 836f)
        val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0A1A3F")
        }
        canvas.drawRoundRect(badgeRect, 28f, 28f, badgeFill)
        val badgeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            shader = goldShader
        }
        canvas.drawRoundRect(badgeRect, 28f, 28f, badgeStroke)

        val marksPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(cinzelTypeface, Typeface.BOLD)
            textSize = 52f
            color = Color.parseColor("#FBE394")
            textAlign = Paint.Align.CENTER
        }
        val scoreStr =
            "${formatMarks(record.evaluationResult.scoredMarks)} / ${formatMarks(record.evaluationResult.totalMarks)}"
        canvas.drawText(scoreStr, width / 2f, 796f, marksPaint)

        // Date
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyTypeface, Typeface.NORMAL)
            textSize = 27f
            color = Color.parseColor("#475569")
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(record.formattedDate, width / 2f, 902f, datePaint)

        // Bottom email in all small letters
        val emailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(bodyTypeface, Typeface.NORMAL)
            textSize = 26f
            color = Color.parseColor("#6E5015")
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.04f
        }
        canvas.drawText(AppConfig.CERTIFICATE_FOOTER_EMAIL.lowercase(), width / 2f, 980f, emailPaint)

        return bmp
    }

    fun formatDurationHms(totalSeconds: Int): String {
        val safe = max(0, totalSeconds)
        val hrs = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return String.format("%02d:%02d:%02d", hrs, mins, secs)
    }

    fun formatDurationMs(totalSeconds: Int): String {
        val safe = min(3599, max(0, totalSeconds))
        val mins = safe / 60
        val secs = safe % 60
        return String.format("%02d:%02d", mins, secs)
    }

    fun copyPdfToPrivateStorage(context: Context, uri: Uri, attemptId: String): File? {
        return runCatching {
            val dir = File(context.filesDir, "exam_papers").apply { if (!exists()) mkdirs() }
            val dest = File(dir, "paper_$attemptId.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            } ?: return null
            if (dest.length() > 0L) dest else null
        }.getOrNull()
    }

    /**
     * Thread-safe PdfRenderer wrapper backed by a heap-sized LruCache.
     * Keeps the PDF open in the ViewModel across tab switches, supports instant aspect-ratio
     * placeholders, two-stage (low-res then sharp) rendering, and safe eviction recycling.
     */
    class PdfRendererHolder private constructor(
        val pdfFile: File
    ) : AutoCloseable {
        private var fileDescriptor: ParcelFileDescriptor? = null
        private var renderer: PdfRenderer? = null
        private val mutex = Mutex()
        @Volatile
        private var isClosed = false

        val pageCount: Int
        private val pageRatios = FloatArray(500) { 0.707f } // default A4 ratio
        private val knownRatios = BooleanArray(500)

        // Size cache dynamically to ~1/8 of max JVM heap (clamped 8 MB .. 48 MB), measured in KB
        private val maxCacheKb: Int = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L)
            .toInt()
            .coerceIn(8 * 1024, 48 * 1024)

        private val refCounts = HashMap<String, Int>()
        private val evictedPendingRecycle = HashSet<Bitmap>()

        private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheKb) {
            override fun sizeOf(key: String, value: Bitmap): Int {
                return max(1, value.byteCount / 1024)
            }

            override fun entryRemoved(
                evicted: Boolean,
                key: String,
                oldValue: Bitmap,
                newValue: Bitmap?
            ) {
                if (oldValue == newValue || oldValue.isRecycled) return
                synchronized(refCounts) {
                    val count = refCounts[key] ?: 0
                    if (count <= 0) {
                        oldValue.recycle()
                    } else {
                        evictedPendingRecycle.add(oldValue)
                    }
                }
            }
        }

        init {
            val opened = runCatching {
                val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                fileDescriptor = pfd
                PdfRenderer(pfd).also { renderer = it }
            }.getOrNull()
            pageCount = opened?.pageCount ?: 0
        }

        fun getCachedAspectRatio(pageIndex: Int): Float {
            return if (pageIndex in pageRatios.indices) pageRatios[pageIndex] else 0.707f
        }

        suspend fun loadPageAspectRatio(pageIndex: Int): Float {
            if (pageIndex in knownRatios.indices && knownRatios[pageIndex]) {
                return pageRatios[pageIndex]
            }
            val r = renderer ?: return 0.707f
            if (isClosed || pageIndex !in 0 until r.pageCount) return 0.707f
            return withContext(Dispatchers.IO) {
                mutex.withLock {
                    if (isClosed) return@withLock 0.707f
                    if (pageIndex in knownRatios.indices && knownRatios[pageIndex]) {
                        return@withLock pageRatios[pageIndex]
                    }
                    runCatching {
                        val page = r.openPage(pageIndex)
                        val ratio = page.width.toFloat() / max(1, page.height).toFloat()
                        page.close()
                        val safe = ratio.coerceIn(0.45f, 1.8f)
                        if (pageIndex in pageRatios.indices) {
                            pageRatios[pageIndex] = safe
                            knownRatios[pageIndex] = true
                        }
                        safe
                    }.getOrDefault(0.707f)
                }
            }
        }

        fun getCachedBitmap(pageIndex: Int, tierKey: String): Bitmap? {
            val key = "${pageIndex}_$tierKey"
            val bmp = bitmapCache.get(key)
            return if (bmp != null && !bmp.isRecycled) bmp else null
        }

        fun retainKey(key: String) {
            synchronized(refCounts) {
                refCounts[key] = (refCounts[key] ?: 0) + 1
            }
        }

        fun releaseKey(key: String, bmp: Bitmap?) {
            synchronized(refCounts) {
                val next = (refCounts[key] ?: 1) - 1
                if (next <= 0) {
                    refCounts.remove(key)
                    if (bmp != null && evictedPendingRecycle.remove(bmp) && !bmp.isRecycled) {
                        bmp.recycle()
                    }
                } else {
                    refCounts[key] = next
                }
            }
        }

        suspend fun renderPage(
            pageIndex: Int,
            targetWidthPx: Int,
            tierKey: String
        ): Pair<String, Bitmap>? {
            val r = renderer ?: return null
            if (isClosed || pageIndex !in 0 until r.pageCount) return null
            val safeWidth = targetWidthPx.coerceIn(220, 2600)
            val cacheKey = "${pageIndex}_$tierKey"

            bitmapCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return cacheKey to cached
            }

            return withContext(Dispatchers.IO) {
                mutex.withLock {
                    if (isClosed) return@withLock null
                    bitmapCache.get(cacheKey)?.let { cached ->
                        if (!cached.isRecycled) return@withLock cacheKey to cached
                    }
                    runCatching {
                        val page = r.openPage(pageIndex)
                        val ratio = page.width.toFloat() / max(1, page.height).toFloat()
                        if (pageIndex in pageRatios.indices) {
                            pageRatios[pageIndex] = ratio.coerceIn(0.45f, 1.8f)
                            knownRatios[pageIndex] = true
                        }
                        val targetHeight = max(1, (safeWidth / max(0.3f, ratio)).toInt()).coerceAtMost(3800)
                        val bmp = Bitmap.createBitmap(safeWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        bitmapCache.put(cacheKey, bmp)
                        cacheKey to bmp
                    }.getOrNull()
                }
            }
        }

        suspend fun preRenderFirstPages(screenWidthPx: Int = 1080) {
            val count = min(2, pageCount)
            for (idx in 0 until count) {
                renderPage(idx, min(420, screenWidthPx / 2), "low")
                renderPage(idx, min(1440, screenWidthPx), "sharp_1")
            }
        }

        override fun close() {
            isClosed = true
            runCatching {
                renderer?.close()
                renderer = null
                fileDescriptor?.close()
                fileDescriptor = null
            }
            synchronized(refCounts) {
                bitmapCache.evictAll()
                evictedPendingRecycle.forEach { if (!it.isRecycled) it.recycle() }
                evictedPendingRecycle.clear()
                refCounts.clear()
            }
        }

        companion object {
            fun fromFile(file: File): PdfRendererHolder? {
                if (!file.exists() || file.length() <= 0L) return null
                return PdfRendererHolder(file).takeIf { it.pageCount > 0 }
            }

            fun fromUri(context: Context, pdfUri: Uri, attemptId: String): PdfRendererHolder? {
                val copied = copyPdfToPrivateStorage(context, pdfUri, attemptId) ?: return null
                return fromFile(copied)
            }
        }
    }
}

