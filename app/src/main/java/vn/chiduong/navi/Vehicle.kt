package vn.chiduong.navi

/** Loại phương tiện: quyết định kiểu chỉ đường (costing của Valhalla) và cảnh báo nào áp dụng. */
enum class Vehicle(val key: String, val label: String, val costing: String, val mask: Int) {
    SCOOTER("scooter", "Xe gắn máy", "motor_scooter", 1),
    MOTORCYCLE("motorcycle", "Xe mô tô", "motorcycle", 2),
    CAR("car", "Ô tô", "auto", 4);

    companion object {
        fun fromKey(k: String?): Vehicle = entries.firstOrNull { it.key == k } ?: SCOOTER

        /** "SMC" -> bitmask; rỗng = áp dụng cho tất cả. */
        fun maskOf(letters: String): Int {
            var m = 0
            for (c in letters) {
                when (c) {
                    'S' -> m = m or 1
                    'M' -> m = m or 2
                    'C' -> m = m or 4
                }
            }
            return if (m == 0) 7 else m
        }
    }
}
