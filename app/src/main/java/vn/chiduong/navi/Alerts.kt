package vn.chiduong.navi

import android.util.JsonReader
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import kotlin.math.floor

class Alert(
    val lat: Double,
    val lon: Double,
    val type: String,
    val value: Int,
    val bearing: Int,
    val dir: Char,
    val veh: Int,
    val name: String
) {
    fun message(): String = when (type) {
        "cam" -> "Phía trước có camera giám sát tốc độ" +
            (if (value > 0) ", tốc độ tối đa $value ki lô mét trên giờ" else "")
        "red" -> "Phía trước có camera phạt nguội vượt đèn đỏ"
        "sig" -> "Phía trước có đèn tín hiệu giao thông"
        "max" -> "Biển tốc độ tối đa $value"
        "min" -> "Biển tốc độ tối thiểu $value"
        "urban" -> "Bắt đầu khu đông dân cư, chú ý giảm tốc độ"
        "urban_end" -> "Hết khu đông dân cư"
        else -> name
    }

    val speakable: Boolean get() = type != "sig"

    val icon: String
        get() = when (type) {
            "cam", "red" -> "📷"
            "sig" -> "🚦"
            "max", "min" -> "⛔"
            "urban", "urban_end" -> "🏘"
            else -> "⚠"
        }
}

/** Cơ sở dữ liệu cảnh báo nằm trong bộ nhớ, tra cứu theo ô lưới 0,01 độ. */
class AlertDb {
    private val items = ArrayList<Alert>()
    private val grid = HashMap<Long, ArrayList<Int>>()

    val size: Int get() = items.size

    fun get(i: Int): Alert = items[i]

    private fun cell(v: Double): Int = floor(v / 0.01).toInt()
    private fun key(a: Int, b: Int): Long = (a.toLong() shl 32) xor (b.toLong() and 0xffffffffL)

    fun load(file: File) {
        items.clear()
        grid.clear()
        JsonReader(BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 1 shl 16)).use { r ->
            r.beginObject()
            while (r.hasNext()) {
                if (r.nextName() == "a") {
                    r.beginArray()
                    while (r.hasNext()) {
                        r.beginArray()
                        val lat = r.nextDouble()
                        val lon = r.nextDouble()
                        val type = r.nextString()
                        val value = r.nextInt()
                        val bearing = r.nextInt()
                        val dir = r.nextString()
                        val veh = r.nextString()
                        val name = r.nextString()
                        r.endArray()
                        val idx = items.size
                        items.add(Alert(lat, lon, type, value, bearing, dir.firstOrNull() ?: 'b', Vehicle.maskOf(veh), name))
                        grid.getOrPut(key(cell(lat), cell(lon))) { ArrayList() }.add(idx)
                    }
                    r.endArray()
                } else {
                    r.skipValue()
                }
            }
            r.endObject()
        }
    }

    fun near(lat: Double, lon: Double, radiusM: Double, out: MutableList<Int>) {
        val span = (radiusM / 111000.0 / 0.01).toInt() + 1
        val cl = cell(lat)
        val co = cell(lon)
        for (i in -span..span) {
            for (j in -span..span) {
                grid[key(cl + i, co + j)]?.let { out.addAll(it) }
            }
        }
    }
}

/** Quyết định cảnh báo nào cần báo cho người lái, theo loại xe và hướng đi. */
class AlertEngine(private val db: AlertDb) {
    @Volatile var vehicle: Vehicle = Vehicle.SCOOTER
    var limitMax = 0
        private set
    var limitMin = 0
        private set

    private var limitLat = 0.0
    private var minLat = 0.0
    private var minLon = 0.0
    private var limitLon = 0.0
    private val spoken = HashSet<Int>()
    private val tmp = ArrayList<Int>()

    fun update(lat: Double, lon: Double, heading: Double?, speed: Double): List<Alert> {
        val radius = (speed * 10).coerceIn(120.0, 400.0)
        tmp.clear()
        db.near(lat, lon, radius + 300, tmp)

        val hits = ArrayList<Pair<Double, Alert>>()
        val nearSet = HashSet<Int>()
        for (i in tmp) {
            nearSet.add(i)
            val a = db.get(i)
            if ((a.veh and vehicle.mask) == 0) continue
            val d = Geo.dist(lat, lon, a.lat, a.lon)
            if (d > radius) continue
            if (heading != null && speed > 2.0) {
                if (a.bearing >= 0) {
                    val diff = Geo.angleDiff(heading, a.bearing.toDouble())
                    val ok = if (a.dir == 'f') diff < 70 else (diff < 70 || diff > 110)
                    if (!ok) continue
                }
                if (d > 25) {
                    val b = Geo.bearing(lat, lon, a.lat, a.lon)
                    if (Geo.angleDiff(heading, b) > 75) continue
                }
            }
            if (!spoken.add(i)) continue
            hits.add(Pair(d, a))
            if (d < 80) {
                if (a.type == "max") { limitMax = a.value; limitLat = a.lat; limitLon = a.lon }
                if (a.type == "min") { limitMin = a.value; minLat = a.lat; minLon = a.lon }
                if (a.type == "urban_end") { limitMax = 0 }
            }
        }
        spoken.retainAll(nearSet)
        if (limitMax > 0 && Geo.dist(lat, lon, limitLat, limitLon) > 4000) limitMax = 0
        if (limitMin > 0 && Geo.dist(lat, lon, minLat, minLon) > 4000) limitMin = 0
        hits.sortBy { it.first }
        return hits.take(2).map { it.second }
    }
}
