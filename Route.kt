package vn.chiduong.navi

import org.json.JSONArray
import org.json.JSONObject

class Maneuver(
    val type: Int,
    val street: String,
    val beginIdx: Int,
    val lengthM: Double,
    val timeS: Double,
    val roundaboutExit: Int,
    val instruction: String
)

class Route(
    val lat: DoubleArray,
    val lon: DoubleArray,
    val cum: DoubleArray,
    val maneuvers: List<Maneuver>,
    val totalM: Double,
    val totalS: Double
)

/** Đọc JSON trả về của Valhalla (trip.legs[0]). */
object RouteParser {
    fun parse(json: String): Route {
        val trip = JSONObject(json).getJSONObject("trip")
        val leg = trip.getJSONArray("legs").getJSONObject(0)
        val (lat, lon) = Geo.decodePolyline(leg.getString("shape"))
        val cum = DoubleArray(lat.size)
        for (i in 1 until lat.size) {
            cum[i] = cum[i - 1] + Geo.dist(lat[i - 1], lon[i - 1], lat[i], lon[i])
        }
        val arr = leg.optJSONArray("maneuvers") ?: JSONArray()
        val list = ArrayList<Maneuver>()
        var acc = 0.0
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            val len = m.optDouble("length", 0.0) * 1000.0
            var bi = m.optInt("begin_shape_index", -1)
            if (bi < 0) bi = indexAt(cum, acc)
            val names = m.optJSONArray("street_names")
            val street = if (names != null && names.length() > 0) names.optString(0) else ""
            list.add(
                Maneuver(
                    typeOf(m), street, bi, len,
                    m.optDouble("time", 0.0), m.optInt("roundabout_exit_count", 0),
                    m.optString("instruction")
                )
            )
            acc += len
        }
        val total = if (cum.isNotEmpty()) cum[cum.size - 1] else 0.0
        val secs = trip.optJSONObject("summary")?.optDouble("time", 0.0)?.takeIf { it > 0 } ?: (total / 8.0)
        return Route(lat, lon, cum, list, total, secs)
    }

    private fun indexAt(cum: DoubleArray, d: Double): Int {
        for (i in cum.indices) if (cum[i] >= d) return i
        return maxOf(0, cum.size - 1)
    }

    private fun typeOf(m: JSONObject): Int {
        val raw = m.opt("type")
        if (raw is Number) return raw.toInt()
        if (raw is String) raw.trim().toIntOrNull()?.let { return it }
        return fromText(m.optString("instruction"))
    }

    /** Dự phòng: đoán loại thao tác từ câu hướng dẫn tiếng Anh của Valhalla. */
    private fun fromText(s: String): Int {
        val t = s.lowercase()
        return when {
            "destination" in t || "arrive" in t -> 4
            "u-turn" in t -> 12
            "roundabout" in t && "exit the" in t -> 27
            "roundabout" in t -> 26
            "sharp right" in t -> 11
            "sharp left" in t -> 14
            "slight right" in t || "bear right" in t -> 9
            "slight left" in t || "bear left" in t -> 16
            "turn right" in t -> 10
            "turn left" in t -> 15
            "keep right" in t -> 23
            "keep left" in t -> 24
            "merge" in t -> 25
            "take the exit" in t && "right" in t -> 20
            "take the exit" in t && "left" in t -> 21
            "head" in t || "start" in t -> 1
            else -> 8
        }
    }
}
