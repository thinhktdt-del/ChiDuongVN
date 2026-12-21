package vn.chiduong.navi

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Câu chỉ đường tiếng Việt. */
object ViText {
    fun dist(m: Double): String = when {
        m >= 1000 -> {
            val km = (m / 100).roundToInt() / 10.0
            "%.1f".format(Locale("vi", "VN"), km) + " ki lô mét"
        }
        m >= 100 -> "${(m / 50).roundToInt() * 50} mét"
        else -> "${max(10, (m / 10).roundToInt() * 10)} mét"
    }

    fun action(type: Int, exits: Int): String = when (type) {
        1, 2, 3 -> "Bắt đầu hành trình"
        4 -> "Bạn đã đến nơi"
        5 -> "Bạn đã đến nơi, điểm đến ở bên phải"
        6 -> "Bạn đã đến nơi, điểm đến ở bên trái"
        7, 8, 22 -> "Đi thẳng"
        9 -> "Chếch sang phải"
        10 -> "Rẽ phải"
        11 -> "Rẽ gắt sang phải"
        12, 13 -> "Quay đầu xe"
        14 -> "Rẽ gắt sang trái"
        15 -> "Rẽ trái"
        16 -> "Chếch sang trái"
        17 -> "Đi thẳng theo đường dẫn"
        18 -> "Đi theo đường dẫn bên phải"
        19 -> "Đi theo đường dẫn bên trái"
        20 -> "Ra khỏi đường theo lối ra bên phải"
        21 -> "Ra khỏi đường theo lối ra bên trái"
        23 -> "Giữ làn bên phải"
        24 -> "Giữ làn bên trái"
        25, 37, 38 -> "Nhập làn"
        26 -> if (exits > 0) "Vào vòng xuyến, ra ở lối ra thứ $exits" else "Vào vòng xuyến"
        27 -> "Ra khỏi vòng xuyến"
        28 -> "Lên phà"
        29 -> "Xuống phà"
        else -> "Đi tiếp"
    }

    fun full(m: Maneuver): String {
        val a = action(m.type, m.roundaboutExit)
        val name = m.street
        if (name.isBlank() || m.type in 4..6 || m.type == 12 || m.type == 13) return a
        val straight = m.type == 7 || m.type == 8 || m.type == 22
        return if (straight) "$a trên $name" else "$a, vào $name"
    }

    fun arrow(type: Int): String = when (type) {
        4, 5, 6 -> "⚑"
        9, 10, 11, 18, 20, 23, 37 -> "↱"
        14, 15, 16, 19, 21, 24, 38 -> "↰"
        12, 13 -> "↶"
        26, 27 -> "⟳"
        else -> "↑"
    }
}

/** Theo dõi vị trí trên tuyến, quyết định lúc nào đọc hướng dẫn và khi nào lệch đường. */
class Navigator(val route: Route) {
    private var seg = 0
    private var nextMan = 1
    private var off = 0
    private val said = HashSet<String>()

    class State(
        val maneuver: Maneuver?,
        val distToNext: Double,
        val remainM: Double,
        val remainS: Double,
        val offRoute: Boolean,
        val arrived: Boolean,
        val say: String?
    )

    fun update(lat: Double, lon: Double, acc: Double, speed: Double): State {
        val n = route.lat.size
        if (n < 2) return State(null, 0.0, 0.0, 0.0, false, true, null)

        var best = Double.MAX_VALUE
        var bestSeg = seg
        var bestAlong = 0.0
        val from = max(0, seg - 3)
        val to = min(n - 2, seg + 80)
        for (i in from..to) {
            val p = Geo.project(lat, lon, route.lat[i], route.lon[i], route.lat[i + 1], route.lon[i + 1])
            if (p.dist < best) {
                best = p.dist
                bestSeg = i
                bestAlong = p.along
            }
        }
        seg = bestSeg
        val progress = route.cum[bestSeg] + bestAlong

        val thr = max(40.0, acc * 1.5)
        if (best > thr) off++ else off = 0
        val offRoute = off >= 3 || best > 150.0

        val ms = route.maneuvers
        while (nextMan < ms.size - 1 && route.cum[ms[nextMan].beginIdx.coerceIn(0, n - 1)] < progress - 8) nextMan++
        val man = ms.getOrNull(nextMan)
        val dNext = if (man != null) max(0.0, route.cum[man.beginIdx.coerceIn(0, n - 1)] - progress) else 0.0
        val remain = max(0.0, route.totalM - progress)
        val remainS = if (route.totalM > 0) route.totalS * remain / route.totalM else 0.0
        val arrived = remain < 25.0

        var say: String? = null
        if (man != null && !arrived && !offRoute) {
            val v = max(speed, 3.0)
            val l1 = max(500.0, v * 35)
            val l2 = max(150.0, v * 12)
            val l3 = 45.0
            val k = nextMan
            if (dNext <= l3) {
                if (said.add("$k:3")) {
                    said.add("$k:2"); said.add("$k:1")
                    say = ViText.full(man)
                }
            } else if (dNext <= l2) {
                if (said.add("$k:2")) {
                    said.add("$k:1")
                    say = "Sau ${ViText.dist(dNext)}, ${ViText.full(man)}"
                }
            } else if (dNext <= l1) {
                if (said.add("$k:1")) say = "Sau ${ViText.dist(dNext)}, ${ViText.full(man)}"
            }
        }
        return State(man, dNext, remain, remainS, offRoute, arrived, say)
    }
}
