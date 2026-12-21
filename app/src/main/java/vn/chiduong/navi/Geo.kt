package vn.chiduong.navi

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val R = 6371000.0

    fun dist(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * R * asin(min(1.0, sqrt(a)))
    }

    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun angleDiff(a: Double, b: Double): Double {
        var d = abs(a - b) % 360.0
        if (d > 180.0) d = 360.0 - d
        return d
    }

    class Proj(val dist: Double, val along: Double)

    /** Chiếu điểm P lên đoạn AB (tính theo mét trên mặt phẳng cục bộ). */
    fun project(plat: Double, plon: Double, alat: Double, alon: Double, blat: Double, blon: Double): Proj {
        val kx = 111320.0 * cos(Math.toRadians(plat))
        val ky = 110540.0
        val ax = (alon - plon) * kx
        val ay = (alat - plat) * ky
        val bx = (blon - plon) * kx
        val by = (blat - plat) * ky
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        var t = if (len2 <= 1e-9) 0.0 else ((-ax) * dx + (-ay) * dy) / len2
        t = t.coerceIn(0.0, 1.0)
        val cx = ax + t * dx
        val cy = ay + t * dy
        return Proj(sqrt(cx * cx + cy * cy), sqrt(len2) * t)
    }

    /** Giải mã polyline (Valhalla dùng độ chính xác 6 chữ số). */
    fun decodePolyline(s: String, precision: Double = 1e6): Pair<DoubleArray, DoubleArray> {
        val lats = ArrayList<Double>()
        val lons = ArrayList<Double>()
        var index = 0
        var lat = 0
        var lon = 0
        while (index < s.length) {
            var shift = 0
            var result = 0
            var b: Int
            do {
                b = s[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            lat += if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)

            shift = 0
            result = 0
            do {
                b = s[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            lon += if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)

            lats.add(lat / precision)
            lons.add(lon / precision)
        }
        return Pair(lats.toDoubleArray(), lons.toDoubleArray())
    }
}
