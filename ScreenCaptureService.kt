package com.secretwatch.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ScreenCaptureService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "projection_data"
        private const val CHANNEL = "secret_watch_capture"
        private const val NOTIFICATION_ID = 81

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val network = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private var previousFingerprint = ""
    private var previousAlertAt = 0L
    private var webhook = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "Secret Watch 화면 감지", android.app.NotificationManager.IMPORTANCE_LOW)
            getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        webhook = getSharedPreferences("secret_watch", Context.MODE_PRIVATE).getString("webhook", "") ?: ""
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
            else @Suppress("DEPRECATION") (intent?.getParcelableExtra(EXTRA_DATA))
        if (data == null || resultCode == 0) { stopSelf(); return START_NOT_STICKY }

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, Handler(mainLooper))
        startCapture()
        return START_NOT_STICKY
    }

    private fun startCapture() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        thread = HandlerThread("SecretWatchOCR").also { it.start() }
        handler = Handler(thread!!.looper)
        reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader!!.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            if (busy.compareAndSet(false, true)) process(image, w, h) else image.close()
        }, handler)
        display = projection?.createVirtualDisplay(
            "SecretWatch", w, h, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, handler
        )
    }

    private fun process(image: Image, w: Int, h: Int) {
        try {
            val plane = image.planes[0]
            val paddedW = w + (plane.rowStride - plane.pixelStride * w) / plane.pixelStride
            val padded = Bitmap.createBitmap(paddedW, h, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(plane.buffer)
            image.close()
            val full = Bitmap.createBitmap(padded, 0, 0, w, h)
            padded.recycle()

            // Banner crop based on the uploaded screenshot: upper-center region.
            val left = (w * 0.30f).toInt().coerceIn(0, w - 1)
            val top = (h * 0.05f).toInt().coerceIn(0, h - 1)
            val cw = (w * 0.45f).toInt().coerceAtMost(w - left).coerceAtLeast(1)
            val ch = (h * 0.20f).toInt().coerceAtMost(h - top).coerceAtLeast(1)
            val crop = Bitmap.createBitmap(full, left, top, cw, ch)
            recognizer.process(InputImage.fromBitmap(crop, 0))
                .addOnSuccessListener { result ->
                    inspectBanner(result.text)
                    crop.recycle()
                    full.recycle()
                }
                .addOnFailureListener {
                    crop.recycle()
                    full.recycle()
                }
                .addOnCompleteListener { busy.set(false) }
        } catch (_: Exception) {
            try { image.close() } catch (_: Exception) {}
            busy.set(false)
        }
    }

    private fun inspectBanner(raw: String) {
    val text = raw.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .replace(Regex("\\s+"), " ")
        .trim()

    val defaultWords = listOf(
        "신성한",
        "비밀",
        "Divine",
        "디바인",
        "Secret",
        "신화급",
        "전설급"
    )

    val enabledWords = getSharedPreferences(
        "secret_watch",
        Context.MODE_PRIVATE
    ).getStringSet(
        "trigger_words",
        defaultWords.toSet()
    )?.toList() ?: defaultWords

    val matched = enabledWords.firstOrNull {
        text.contains(it, ignoreCase = true)
    } ?: return

    val now = System.currentTimeMillis()
    val fingerprint = text.lowercase()

    if (
        fingerprint == previousFingerprint &&
        now - previousAlertAt < 60_000
    ) return

    previousFingerprint = fingerprint
    previousAlertAt = now

    sendEmbed(matched, text)
    }

    private fun sendEmbed(word: String, banner: String) {
        if (webhook.isBlank()) return
        network.execute {
            var conn: HttpURLConnection? = null
            try {
                val embed = JSONObject().apply {
                    put("title", "🚨 Secret / Divine 펫 알림!")
                    put("description", "감지 단어: **$word**\\n배너 내용: $banner\\n게임: Steal & Defend Pets")
                    put("color", 5793266)
                    put("timestamp", java.time.Instant.now().toString())
                    put("footer", JSONObject().put("text", "Secret Watch"))
                }
                val body = JSONObject().put("username", "Secret Watch").put("embeds", JSONArray().put(embed))
                conn = (URL(webhook).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10000
                    readTimeout = 10000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                conn.responseCode
            } catch (_: Exception) {
                // Never log the webhook URL or token.
            } finally { conn?.disconnect() }
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL)
            else @Suppress("DEPRECATION") (Notification.Builder(this))
        return builder.setContentTitle("Secret Watch 감지 중")
            .setContentText("상단 배너에서 신성한 / 비밀 / divine / 디바인 / secret 감지")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true).build()
    }

    override fun onDestroy() {
        display?.release()
        reader?.close()
        projection?.stop()
        thread?.quitSafely()
        recognizer.close()
        network.shutdown()
        super.onDestroy()
    }
}
