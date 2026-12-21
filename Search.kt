package vn.chiduong.navi

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.text.Normalizer
import java.util.Locale

class PlaceResult(val name: String, val sub: String, val kind: Int, val lat: Double, val lon: Double) {
    val kindLabel: String
        get() = when (kind) {
            1 -> "Thành phố / tỉnh"
            2 -> "Thị xã / thị trấn / huyện"
            3 -> "Khu vực"
            4 -> "Làng / xóm"
            5 -> "Đường"
            else -> "Địa điểm"
        }

    val subtitle: String
        get() = if (kind < 0) sub else if (sub.isBlank()) kindLabel else "$kindLabel · $sub"
}

/** Chuẩn hoá chữ để tìm không dấu. PHẢI giống hàm norm() trong tools/build_places.py. */
object ViNorm {
    private val NON = Regex("[^a-z0-9]+")

    fun norm(s: String): String {
        val t = s.replace('đ', 'd').replace('Đ', 'D')
        val d = Normalizer.normalize(t, Normalizer.Form.NFD)
        val sb = StringBuilder(d.length)
        for (c in d) {
            if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) sb.append(c)
        }
        return NON.replace(sb.toString().lowercase(), " ").trim()
    }
}

/** Tìm điểm đến trong places.db (SQLite FTS4). Kết quả: loại lớn trước, rồi gần vị trí tham chiếu trước. */
class PlaceDb(file: File) {
    private val db: SQLiteDatabase =
        SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)

    fun search(query: String, nearLat: Double, nearLon: Double, limit: Int = 30): List<PlaceResult> {
        val tokens = ViNorm.norm(query).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return emptyList()
        val match = tokens.joinToString(" ") { "$it*" }
        val sql = String.format(
            Locale.US,
            "SELECT p.name, p.sub, p.kind, p.lat, p.lon FROM fts JOIN place p ON p.id = fts.docid " +
                "WHERE fts MATCH ? ORDER BY p.rank DESC, " +
                "((p.lat-%.5f)*(p.lat-%.5f)+(p.lon-%.5f)*(p.lon-%.5f)) ASC LIMIT %d",
            nearLat, nearLat, nearLon, nearLon, limit
        )
        val out = ArrayList<PlaceResult>()
        db.rawQuery(sql, arrayOf(match)).use { c ->
            while (c.moveToNext()) {
                out.add(PlaceResult(c.getString(0) ?: "", c.getString(1) ?: "", c.getInt(2), c.getDouble(3), c.getDouble(4)))
            }
        }
        return out
    }

    fun close() {
        try {
            db.close()
        } catch (e: Exception) {
        }
    }
}
