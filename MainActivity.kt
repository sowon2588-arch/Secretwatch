package com.secretwatch.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var webhookInput: EditText
    private val captureRequest = 701
    private val prefs by lazy { getSharedPreferences("secret_watch", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 40, 32, 24)
        }
        layout.addView(TextView(this).apply { text = "SECRET WATCH"; textSize = 26f })
        layout.addView(TextView(this).apply {
            text = "Steal & Defend Pets · 상단 알림 감지"
            textSize = 14f
            setPadding(0, 12, 0, 20)
        })
        layout.addView(TextView(this).apply {
            text = "새 Discord Webhook 주소를 입력하세요"
        })
        webhookInput = EditText(this).apply {
            hint = "https://discord.com/api/webhooks/..."
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            setText(prefs.getString("webhook", ""))
        }
        layout.addView(webhookInput)
        layout.addView(Button(this).apply {
            text = "감지 시작"
            setOnClickListener {
                val url = webhookInput.text.toString().trim()
                if (!url.startsWith("https://discord.com/api/webhooks/")) {
                    Toast.makeText(this@MainActivity, "올바른 새 Webhook 주소를 입력해 주세요.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                prefs.edit().putString("webhook", url).apply()
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(manager.createScreenCaptureIntent(), captureRequest)
            }
        })
        layout.addView(Button(this).apply {
            text = "감지 중지"
            setOnClickListener {
                stopService(Intent(this@MainActivity, ScreenCaptureService::class.java))
                Toast.makeText(this@MainActivity, "감지를 중지했습니다.", Toast.LENGTH_SHORT).show()
            }
        })
        layout.addView(TextView(this).apply {
            text = "\n감지 단어\n신성한 · 비밀 · divine · 디바인 · secret\n\n감지 영역: 게임 화면 상단 중앙 배너\n감지 중에는 Android 화면 캡처 알림이 표시됩니다."
            textSize = 14f
        })
        setContentView(layout)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 702)
    }

    @Deprecated("Deprecated API retained for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequest) {
            if (resultCode == RESULT_OK && data != null) {
                val intent = Intent(this, ScreenCaptureService::class.java).apply {
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(ScreenCaptureService.EXTRA_DATA, data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
                Toast.makeText(this, "화면 감지를 시작했습니다.", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this, "화면 캡처 권한이 필요합니다.", Toast.LENGTH_LONG).show()
        }
    }
}
