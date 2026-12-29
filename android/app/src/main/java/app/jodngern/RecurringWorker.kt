package app.jodngern

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** ลงรายการประจำให้แม้ไม่ได้เปิดแอพ ถ้าเครื่องปิดอยู่จะเติมย้อนหลังให้ในรอบถัดไป */
class RecurringWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result = runCatching { Store.get(applicationContext).runRecurring() }
        .fold({ Result.success() }, { Result.retry() })

    companion object {
        fun schedule(c: Context) {
            val req = PeriodicWorkRequestBuilder<RecurringWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("recurring", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
