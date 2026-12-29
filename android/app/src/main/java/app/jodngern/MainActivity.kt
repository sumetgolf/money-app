package app.jodngern

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat

class MainActivity : ComponentActivity() {
    private val vm: AppVm by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        RecurringWorker.schedule(this)
        setContent { AppTheme { AppScreen(vm) } }
        if (savedInstanceState == null) takeShared(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeShared(intent)
    }

    override fun onResume() {
        super.onResume()
        vm.resume()
    }

    private fun takeShared(i: Intent) {
        // เปิดจากรายการแอพล่าสุด ระบบจะส่ง intent เดิมซ้ำ ไม่ต้องอ่านสลิปเดิมอีก
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val uris = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        // รับเฉพาะ content:// กันแอพอื่นสั่งให้เปิดไฟล์ภายในของแอพนี้
        vm.readSlips(uris.filter { it.scheme == "content" })
    }
}
