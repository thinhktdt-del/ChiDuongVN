package vn.chiduong.navi

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object DataFiles {
    const val MAP = "vietnam.pmtiles"
    const val ROUTING = "valhalla_tiles.tar"
    const val ALERTS = "alerts.json"
    const val PLACES = "places.db"

    /** Thư mục riêng của app: không cần quyền truy cập bộ nhớ, chạy trên Android 10 trở lên. */
    fun dir(ctx: Context): File = ctx.getExternalFilesDir(null) ?: ctx.filesDir

    fun file(ctx: Context, name: String): File = File(dir(ctx), name)

    fun has(ctx: Context, name: String): Boolean = file(ctx, name).let { it.exists() && it.length() > 0 }

    fun mapsReady(ctx: Context): Boolean = has(ctx, MAP) && has(ctx, ROUTING)
}

/** Tải tệp lớn, có thể tiếp tục khi bị ngắt (HTTP Range). */
object Downloader {
    fun download(urlStr: String, dest: File, onProgress: (done: Long, total: Long) -> Unit) {
        val part = File(dest.path + ".part")
        var have = if (part.exists()) part.length() else 0L
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
        val code = conn.responseCode
        if (code == 416) { // đã đủ dữ liệu từ lần trước
            if (!part.renameTo(dest)) throw IOException("Không đổi được tên tệp")
            return
        }
        if (code != 200 && code != 206) throw IOException("Máy chủ trả về HTTP $code cho ${dest.name}")
        val append = code == 206
        if (!append) have = 0L
        val len = conn.contentLengthLong
        val total = if (len > 0) have + len else -1L

        var lastTick = 0L
        conn.inputStream.use { input ->
            FileOutputStream(part, append).use { out ->
                val buf = ByteArray(64 * 1024)
                var done = have
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    val now = System.currentTimeMillis()
                    if (now - lastTick > 300) {
                        lastTick = now
                        onProgress(done, total)
                    }
                }
                onProgress(done, total)
            }
        }
        if (dest.exists()) dest.delete()
        if (!part.renameTo(dest)) throw IOException("Không đổi được tên tệp")
    }
}
