package app.linguaflix.spike

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

/** Walks the user through the two permissions, then starts the floating controls and Netflix. */
class MainActivity : AppCompatActivity() {
    private lateinit var info: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * dp).toInt(), (48 * dp).toInt(), (24 * dp).toInt(), (24 * dp).toInt())
        }
        info = TextView(this).apply { textSize = 17f }
        fun button(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; setOnClickListener { onClick() }
        }
        layout.addView(info)
        layout.addView(button("1. 알림 접근 허용 (재생 위치 읽기용)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        layout.addView(button("2. 다른 앱 위에 표시 허용") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        layout.addView(button("3. 떠 있는 버튼 시작 + 넷플릭스 열기") { startOverlayAndNetflix() })
        setContentView(layout)

        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() {
        super.onResume()
        info.text = "LinguaFlix 시험 (넷플릭스 앱 위에 띄우기)\n\n" +
            "알림 접근: ${if (hasNotificationAccess()) "허용됨 ✅" else "필요 ❌"}\n" +
            "다른 앱 위에 표시: ${if (Settings.canDrawOverlays(this)) "허용됨 ✅" else "필요 ❌"}\n"
    }

    private fun hasNotificationAccess() =
        NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

    private fun startOverlayAndNetflix() {
        if (!hasNotificationAccess() || !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "1, 2번 권한을 먼저 허용해 주세요", Toast.LENGTH_LONG).show()
            return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        val netflix = packageManager.getLaunchIntentForPackage(NETFLIX_PACKAGE)
        if (netflix != null) startActivity(netflix)
        else Toast.makeText(this, "넷플릭스 앱이 설치되어 있지 않아요", Toast.LENGTH_LONG).show()
    }
}
