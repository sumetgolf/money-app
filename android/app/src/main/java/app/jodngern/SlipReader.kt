package app.jodngern

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream

/** อ่านสลิปในเครื่อง: รูป -> ปรับขาวดำ -> OCR + QR -> ข้อมูลรายการ (ไม่ส่งรูปออกไปไหน) */
class SlipReader(private val ctx: Context) {
    class Read(val slip: SlipParser.Result, val amountOk: Boolean, val jpeg: ByteArray)

    private var tess: TessBaseAPI? = null

    private fun engine(): TessBaseAPI = tess ?: run {
        val dir = File(ctx.filesDir, "tessdata").apply { mkdirs() }
        for (lang in listOf("tha", "eng")) {
            val f = File(dir, "$lang.traineddata")
            if (f.exists()) continue
            val tmp = File(dir, "$lang.tmp")
            GZIPInputStream(ctx.assets.open("ocr/$lang.bin")).use { i -> tmp.outputStream().use { i.copyTo(it) } }
            if (!tmp.renameTo(f)) throw IOException("cannot prepare $lang")
        }
        val t = TessBaseAPI()
        if (!t.init(ctx.filesDir.absolutePath, "tha+eng", TessBaseAPI.OEM_LSTM_ONLY)) {
            t.recycle()
            throw IOException("tesseract init failed")
        }
        t.also { tess = it }
    }

    fun close() {
        tess?.recycle()
        tess = null
    }

    @Synchronized
    fun read(uri: Uri, today: String, me: String): Read {
        val img = load(uri)
        val h = (img.height.toLong() * W / img.width).toInt().coerceIn(1, 6000)
        val full = draw(img, W, h)
        val qr = SlipParser.parseQr(readQr(full))

        val bw = binarize(full, 130)
        // ลบไอคอนด้านซ้ายที่รบกวนการอ่าน
        Canvas(bw).drawRect(0f, 0f, W * .175f, h * .55f, Paint().apply { color = Color.WHITE })
        val t = engine()
        t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
        t.setImage(bw)
        val text = t.utF8Text ?: ""
        val r = SlipParser.parse(text, qr, today, me)

        // อ่านยอดซ้ำเฉพาะจุดด้วยค่าปรับภาพอีกแบบ ถ้าสองรอบไม่ตรงกันให้เตือน
        val box = if (r.amountText.isEmpty()) null else findWord(t, r.amountText)
        val ok = box != null && confirm(t, full, box, r.amount!!)
        t.clear()

        val tw = minOf(720, img.width)
        val out = ByteArrayOutputStream()
        draw(img, tw, (img.height.toLong() * tw / img.width).toInt().coerceAtLeast(1)).compress(Bitmap.CompressFormat.JPEG, 72, out)
        return Read(r, ok, out.toByteArray())
    }

    private fun findWord(t: TessBaseAPI, word: String): Rect? {
        val it = t.resultIterator ?: return null
        val level = TessBaseAPI.PageIteratorLevel.RIL_WORD
        try {
            it.begin()
            do {
                if (it.getUTF8Text(level)?.contains(word) == true) return it.getBoundingRect(level)
            } while (it.next(level))
            return null
        } finally {
            it.delete()
        }
    }

    private fun confirm(t: TessBaseAPI, full: Bitmap, b: Rect, amount: Long): Boolean {
        val r = Rect(b.left - PAD, b.top - PAD, b.right + PAD, b.bottom + PAD)
        if (!r.intersect(0, 0, full.width, full.height)) return false
        val z = Bitmap.createBitmap((r.width() * 1.5).toInt(), (r.height() * 1.5).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(z).drawBitmap(full, r, Rect(0, 0, z.width, z.height), Paint(Paint.FILTER_BITMAP_FLAG))
        t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
        t.setImage(binarize(z, 110))
        return amount in SlipParser.amountsIn(t.utF8Text ?: "")
    }

    private fun load(uri: Uri): Bitmap {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("no data")
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0) throw IOException("not an image")
        // รูปถ่ายใหญ่มาก: ย่อตั้งแต่ตอนโหลด กันหน่วยความจำเต็ม
        var s = 1
        while (minOf(o.outWidth, o.outHeight) / (s * 2) >= W || o.outWidth.toLong() * o.outHeight / (s.toLong() * s) > 16_000_000) s *= 2
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
            ?: throw IOException("cannot decode")
        val deg = runCatching { ExifInterface(bytes.inputStream()).rotationDegrees }.getOrDefault(0)
        return if (deg == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
    }

    private fun draw(src: Bitmap, w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also {
        val c = Canvas(it)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    private fun binarize(b: Bitmap, limit: Int): Bitmap {
        val p = pixels(b)
        for (i in p.indices) {
            val v = Color.red(p[i]) * .299 + Color.green(p[i]) * .587 + Color.blue(p[i]) * .114
            p[i] = if (v > limit) Color.WHITE else Color.BLACK
        }
        return Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { it.setPixels(p, 0, b.width, 0, 0, b.width, b.height) }
    }

    private fun readQr(full: Bitmap): String {
        for (s in listOf(1.0, 1.5, .7)) {
            val b = if (s == 1.0) full else draw(full, (full.width * s).toInt(), (full.height * s).toInt().coerceAtLeast(1))
            val src = RGBLuminanceSource(b.width, b.height, pixels(b))
            runCatching {
                QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src)), mapOf(DecodeHintType.TRY_HARDER to true)).text
            }.getOrNull()?.let { return it }
        }
        return ""
    }

    private companion object {
        const val W = 1168
        const val PAD = 24
    }
}
