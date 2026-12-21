package vn.chiduong.navi

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : Activity() {

    companion object {
        private const val TAG = "ChiDuongVN"
        private const val REQ_LOC = 100
    }

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    // ---- giao diện
    private lateinit var mapView: MapView
    private lateinit var root: FrameLayout
    private lateinit var overlay: FrameLayout
    private lateinit var topBox: LinearLayout
    private lateinit var navBanner: LinearLayout
    private lateinit var tvAction: TextView
    private lateinit var tvSub: TextView
    private lateinit var tvAlert: TextView
    private lateinit var panel: LinearLayout
    private lateinit var tvInfo: TextView
    private lateinit var speedBox: TextView
    private lateinit var topRow: LinearLayout
    private lateinit var signCol: LinearLayout
    private lateinit var limitSign: TextView
    private lateinit var minSign: TextView
    private val signNormal by lazy { signCircle("#FFFFFF", "#D32F2F", 6) }
    private val signOver by lazy { signCircle("#FFCDD2", "#D32F2F", 6) }
    private lateinit var btnGo: Button
    private lateinit var fab: TextView
    private lateinit var chips: Map<Vehicle, TextView>
    private lateinit var dlCard: LinearLayout
    private lateinit var tvDl: TextView
    private lateinit var etUrl: EditText
    private lateinit var btnDl: Button
    private lateinit var searchRow: LinearLayout
    private lateinit var etSearch: EditText
    private lateinit var btnClear: TextView
    private lateinit var resultsList: ListView
    private val results = ArrayList<PlaceResult>()
    private val resultAdapter = ResultAdapter()
    @Volatile private var placeDb: PlaceDb? = null
    @Volatile private var searchSeq = 0
    private var suppressSearch = false
    private val searchRunnable = Runnable { runSearch() }

    // ---- bản đồ
    private var map: MapLibreMap? = null
    private var style: Style? = null

    // ---- dịch vụ
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val searchIo = Executors.newSingleThreadExecutor()
    private lateinit var speech: Speech
    private lateinit var prefs: SharedPreferences
    @Volatile private var engine: ValhallaEngine? = null
    private val alertDb = AlertDb()
    @Volatile private var alertEngine: AlertEngine? = null

    // ---- trạng thái
    private var vehicle = Vehicle.SCOOTER
    private var route: Route? = null
    private var navigator: Navigator? = null
    private var navigating = false
    private var dest: LatLng? = null
    private var last: Location? = null
    private var routing = false
    private var follow = true
    private var lastReroute = 0L
    private var lastOverspeed = 0L
    private var locationStarted = false
    private val hideAlert = Runnable { tvAlert.visibility = View.GONE }

    // =====================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        MapLibre.getInstance(this)

        prefs = getSharedPreferences("prefs", Context.MODE_PRIVATE)
        vehicle = Vehicle.fromKey(prefs.getString("vehicle", null))
        speech = Speech(this) { ui.post { askInstallVietnameseVoice() } }

        mapView = MapView(this)
        mapView.onCreate(savedInstanceState)
        buildUi()
        setContentView(root)

        if (DataFiles.mapsReady(this)) startWithData() else showDownload()
        requestLocation()
    }

    // =====================================================================
    // Giao diện (dựng bằng mã, co giãn theo kích thước màn hình)
    // =====================================================================
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun rounded(color: String, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun circle(color: String, stroke: String?): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor(color))
        if (stroke != null) setStroke(dp(4), Color.parseColor(stroke))
    }

    /** Biển tròn: nền + viền dày (dp). */
    private fun signCircle(fill: String, ring: String, ringDp: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.parseColor(fill))
        setStroke(dp(ringDp), Color.parseColor(ring))
    }

    private fun buildUi() {
        root = FrameLayout(this)
        root.addView(mapView, FrameLayout.LayoutParams(MATCH, MATCH))

        overlay = FrameLayout(this)
        root.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        ViewCompat.setOnApplyWindowInsetsListener(overlay) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }

        // --- khung trên: hướng dẫn rẽ + cảnh báo
        topBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        navBanner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded("#EE12202F", 16)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            visibility = View.GONE
        }
        tvAction = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 28f; typeface = Typeface.DEFAULT_BOLD
        }
        tvSub = TextView(this).apply {
            setTextColor(Color.parseColor("#D0D8E0")); textSize = 16f
        }
        navBanner.addView(tvAction)
        navBanner.addView(tvSub)
        tvAlert = TextView(this).apply {
            setTextColor(Color.BLACK); textSize = 17f; typeface = Typeface.DEFAULT_BOLD
            background = rounded("#FFC107", 12)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            visibility = View.GONE
        }
        // --- ô tìm điểm đến + danh sách kết quả
        searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded("#F2FFFFFF", 14)
            setPadding(dp(14), dp(2), dp(6), dp(2))
            elevation = dp(6).toFloat()
        }
        etSearch = EditText(this).apply {
            hint = "Tìm điểm đến: địa điểm, đường, phường…"
            setSingleLine()
            textSize = 16f
            setTextColor(Color.BLACK)
            setHintTextColor(Color.parseColor("#80868B"))
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { onQueryChanged(s?.toString() ?: "") }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            })
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) { hideKeyboard(); true } else false
            }
        }
        btnClear = TextView(this).apply {
            text = "✕"; textSize = 20f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#5F6368"))
            visibility = View.GONE
            setOnClickListener { etSearch.setText(""); showResults(emptyList()) }
        }
        resultsList = ListView(this).apply {
            adapter = resultAdapter
            background = rounded("#F2FFFFFF", 14)
            elevation = dp(6).toFloat()
            visibility = View.GONE
            setOnItemClickListener { _, _, position, _ ->
                if (position in 0 until results.size) onResultClick(results[position])
            }
        }
        searchRow.addView(etSearch, LinearLayout.LayoutParams(0, WRAP, 1f))
        searchRow.addView(btnClear, LinearLayout.LayoutParams(dp(44), dp(44)))
        topBox.addView(searchRow, LinearLayout.LayoutParams(MATCH, WRAP))
        topBox.addView(resultsList, LinearLayout.LayoutParams(MATCH, dp(4)).apply { topMargin = dp(6) })
        topBox.addView(navBanner, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
        topBox.addView(tvAlert, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        // --- biển tốc độ giới hạn (tròn) ở góc trên bên phải
        limitSign = TextView(this).apply {
            gravity = Gravity.CENTER; setTextColor(Color.BLACK); textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            background = signNormal
            elevation = dp(6).toFloat()
            visibility = View.GONE
        }
        minSign = TextView(this).apply {
            gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            background = signCircle("#1565C0", "#FFFFFF", 3)
            elevation = dp(6).toFloat()
            visibility = View.GONE
        }
        signCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        signCol.addView(limitSign, LinearLayout.LayoutParams(dp(64), dp(64)))
        signCol.addView(minSign, LinearLayout.LayoutParams(dp(64), dp(64)).apply { topMargin = dp(8) })

        topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        topRow.addView(topBox, LinearLayout.LayoutParams(0, WRAP, 1f))
        topRow.addView(signCol, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8) })
        overlay.addView(topRow, FrameLayout.LayoutParams(MATCH, WRAP).apply {
            gravity = Gravity.TOP
            setMargins(dp(8), dp(8), dp(8), 0)
        })

        // --- khung dưới: tốc độ, giới hạn, thông tin tuyến, chọn xe, nút bắt đầu
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded("#F2FFFFFF", 20)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(6).toFloat()
        }
        val row0 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        speedBox = TextView(this).apply {
            gravity = Gravity.CENTER; setTextColor(Color.BLACK); textSize = 20f
            typeface = Typeface.DEFAULT_BOLD; background = circle("#FFFFFF", "#444444"); text = "0"
        }
        tvInfo = TextView(this).apply {
            textSize = 15f; setTextColor(Color.parseColor("#222222"))
            text = "Tìm tên ở ô phía trên hoặc nhấn giữ trên bản đồ để chọn điểm đến"
        }
        row0.addView(speedBox, LinearLayout.LayoutParams(dp(60), dp(60)))
        row0.addView(tvInfo, LinearLayout.LayoutParams(0, WRAP, 1f).apply { leftMargin = dp(12) })

        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chipMap = LinkedHashMap<Vehicle, TextView>()
        for (v in Vehicle.entries) {
            val tv = TextView(this).apply {
                text = v.label; gravity = Gravity.CENTER; textSize = 14f
                setPadding(dp(4), dp(10), dp(4), dp(10))
                setOnClickListener { selectVehicle(v) }
            }
            chipMap[v] = tv
            row1.addView(tv, LinearLayout.LayoutParams(0, WRAP, 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        chips = chipMap
        styleChips()

        btnGo = Button(this).apply {
            text = "Bắt đầu dẫn đường"; visibility = View.GONE
            setOnClickListener { if (navigating) stopNav() else startNav() }
        }
        panel.addView(row0, LinearLayout.LayoutParams(MATCH, WRAP))
        panel.addView(row1, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        panel.addView(btnGo, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
        overlay.addView(panel, FrameLayout.LayoutParams(MATCH, WRAP).apply {
            gravity = Gravity.BOTTOM
            setMargins(dp(8), 0, dp(8), dp(8))
        })

        // --- nút về vị trí của tôi
        fab = TextView(this).apply {
            text = "◎"; textSize = 26f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#1A73E8")); background = circle("#FFFFFF", null)
            elevation = dp(6).toFloat()
            setOnClickListener { follow = true; last?.let { followCamera(it) } }
        }
        overlay.addView(fab, FrameLayout.LayoutParams(dp(52), dp(52)).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            rightMargin = dp(12)
        })

        // --- thẻ tải dữ liệu
        dlCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded("#FFFFFF", 20)
            setPadding(dp(20), dp(20), dp(20), dp(20))
            elevation = dp(10).toFloat()
            visibility = View.GONE
        }
        val title = TextView(this).apply {
            text = "Tải dữ liệu bản đồ Việt Nam"; textSize = 20f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.BLACK)
        }
        tvDl = TextView(this).apply {
            textSize = 14f; setTextColor(Color.parseColor("#333333"))
            text = "Cần tải một lần (vài trăm MB, nên dùng Wi-Fi). Sau đó dùng hoàn toàn offline."
            setPadding(0, dp(8), 0, dp(8))
        }
        etUrl = EditText(this).apply {
            setSingleLine(); textSize = 13f
            setText(prefs.getString("baseUrl", BuildConfig.DATA_BASE_URL))
        }
        btnDl = Button(this).apply {
            text = "Tải về"
            setOnClickListener { startDownload(etUrl.text.toString().trim()) }
        }
        dlCard.addView(title)
        dlCard.addView(tvDl)
        dlCard.addView(etUrl, LinearLayout.LayoutParams(MATCH, WRAP))
        dlCard.addView(btnDl, LinearLayout.LayoutParams(MATCH, WRAP))
        overlay.addView(dlCard, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.CENTER })

        applyLayout()
    }

    /** Màn hình rộng (máy tính bảng, ngang): thu hẹp các khung và đặt sang trái. */
    private fun applyLayout() {
        val wide = resources.configuration.screenWidthDp >= 600
        fun adapt(v: View, gravity: Int, side: Int, vertical: Boolean) {
            val lp = v.layoutParams as FrameLayout.LayoutParams
            lp.width = if (wide) dp(420) else MATCH
            lp.gravity = if (wide) (gravity or Gravity.START) else gravity
            lp.setMargins(dp(side), if (vertical) dp(8) else 0, dp(side), if (vertical) 0 else dp(8))
            v.layoutParams = lp
        }
        adapt(topRow, Gravity.TOP, 8, true)
        adapt(panel, Gravity.BOTTOM, 8, false)
        val lpd = dlCard.layoutParams as FrameLayout.LayoutParams
        lpd.width = minOf(resources.displayMetrics.widthPixels - dp(32), dp(480))
        dlCard.layoutParams = lpd
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyLayout()
    }

    private fun styleChips() {
        for ((v, tv) in chips) {
            val sel = v == vehicle
            tv.background = rounded(if (sel) "#1A73E8" else "#E8EAED", 12)
            tv.setTextColor(if (sel) Color.WHITE else Color.parseColor("#202124"))
            tv.typeface = if (sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun setInfo(text: String) { tvInfo.text = text }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    // =====================================================================
    // Tải dữ liệu
    // =====================================================================
    private fun showDownload() {
        dlCard.visibility = View.VISIBLE
        panel.visibility = View.GONE
    }

    private fun startDownload(base: String) {
        if (!base.startsWith("https://")) { toast("Địa chỉ phải bắt đầu bằng https://"); return }
        prefs.edit().putString("baseUrl", base).apply()
        btnDl.isEnabled = false
        val files = listOf(DataFiles.MAP to true, DataFiles.ROUTING to true, DataFiles.ALERTS to false, DataFiles.PLACES to false)
        io.execute {
            try {
                for ((name, required) in files) {
                    if (DataFiles.has(this, name)) continue
                    try {
                        Downloader.download(base.trimEnd('/') + "/" + name, DataFiles.file(this, name)) { done, total ->
                            val mb = done / 1048576
                            val t = if (total > 0) " / ${total / 1048576}" else ""
                            ui.post { tvDl.text = "Đang tải $name: $mb$t MB" }
                        }
                    } catch (e: Exception) {
                        if (required) throw e
                        Log.w(TAG, "Bỏ qua $name: ${e.message}")
                    }
                }
                ui.post { dlCard.visibility = View.GONE; panel.visibility = View.VISIBLE; startWithData() }
            } catch (e: Exception) {
                ui.post {
                    tvDl.text = "Lỗi tải: ${e.message}\nBấm Tải về để tiếp tục từ chỗ dừng."
                    btnDl.isEnabled = true
                }
            }
        }
    }

    // =====================================================================
    // Bản đồ + dữ liệu
    // =====================================================================
    private fun startWithData() {
        val pm = DataFiles.file(this, DataFiles.MAP).absolutePath
        mapView.getMapAsync { m ->
            map = m
            m.setMinZoomPreference(4.0)
            // Chỉ cho xem trong khung Việt Nam (gồm Hoàng Sa, Trường Sa)
            m.setLatLngBoundsForCameraTarget(LatLngBounds.from(23.6, 117.5, 6.0, 102.0))
            m.setStyle(Style.Builder().fromJson(MapStyle.json(pm))) { s ->
                style = s
                addOverlays(s)
                val l = last
                if (l != null) followCamera(l) else m.moveCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder().target(LatLng(16.0, 106.5)).zoom(5.0).build()
                    )
                )
            }
            m.addOnMapLongClickListener { ll -> onDestination(ll); true }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) follow = false
            }
        }
        loadEngines()
    }

    private fun addOverlays(s: Style) {
        s.addSource(GeoJsonSource("route"))
        s.addSource(GeoJsonSource("dest"))
        s.addSource(GeoJsonSource("me"))
        s.addLayer(
            LineLayer("route-casing", "route").withProperties(
                lineColor("#0B3D91"), lineWidth(9f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
        s.addLayer(
            LineLayer("route-line", "route").withProperties(
                lineColor("#2F80ED"), lineWidth(6f),
                lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
        s.addLayer(
            CircleLayer("dest-circle", "dest").withProperties(
                circleRadius(9f), circleColor("#D32F2F"), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)
            )
        )
        s.addLayer(
            CircleLayer("me-circle", "me").withProperties(
                circleRadius(8f), circleColor("#1A73E8"), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)
            )
        )
    }

    private fun loadEngines() {
        setInfo("Đang nạp dữ liệu đường đi…")
        io.execute {
            try {
                val tar = DataFiles.file(this, DataFiles.ROUTING)
                if (tar.exists() && tar.length() > 0) engine = ValhallaEngine(this, tar.absolutePath)
            } catch (t: Throwable) {
                Log.e(TAG, "Valhalla", t)
                ui.post { toast("Lỗi nạp bộ máy chỉ đường: ${t.javaClass.simpleName}: ${t.message}") }
            }
            try {
                if (DataFiles.has(this, DataFiles.ALERTS)) alertDb.load(DataFiles.file(this, DataFiles.ALERTS))
            } catch (t: Throwable) {
                Log.e(TAG, "Alerts", t)
                ui.post { toast("Lỗi nạp dữ liệu cảnh báo: ${t.message}") }
            }
            val ae = AlertEngine(alertDb)
            ae.vehicle = vehicle
            alertEngine = ae
            ui.post {
                setInfo(
                    if (engine == null) "Chưa dùng được chỉ đường"
                    else "Sẵn sàng · ${alertDb.size} điểm cảnh báo. Tìm tên ở ô phía trên hoặc nhấn giữ trên bản đồ để chọn điểm đến"
                )
            }
        }
    }

    private fun setGeo(id: String, f: Feature?) {
        val src = style?.getSourceAs<GeoJsonSource>(id) ?: return
        if (f != null) src.setGeoJson(f) else src.setGeoJson(FeatureCollection.fromFeatures(emptyList<Feature>()))
    }

    // =====================================================================
    // Vị trí
    // =====================================================================
    private val locListener = object : LocationListener {
        override fun onLocationChanged(location: Location) { onFix(location) }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    @SuppressLint("MissingPermission")
    private fun requestLocation() {
        if (locationStarted) return
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOC
            )
            return
        }
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locListener, Looper.getMainLooper())
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { onFix(it) }
            locationStarted = true
        } catch (e: SecurityException) {
            toast("Cần cấp quyền vị trí CHÍNH XÁC để dẫn đường")
        } catch (e: Exception) {
            toast("Không bật được GPS: ${e.message}")
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOC && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) requestLocation()
    }

    private fun onFix(loc: Location) {
        last = loc
        val speed = if (loc.hasSpeed()) loc.speed.toDouble() else 0.0
        val heading: Double? = if (loc.hasBearing() && speed > 1.5) loc.bearing.toDouble() else null
        speedBox.text = (speed * 3.6).roundToInt().toString()
        setGeo("me", Feature.fromGeometry(Point.fromLngLat(loc.longitude, loc.latitude)))

        alertEngine?.let { ae -> handleAlerts(ae.update(loc.latitude, loc.longitude, heading, speed), ae, speed) }

        val nav = navigator
        if (navigating && nav != null) {
            val st = nav.update(loc.latitude, loc.longitude, loc.accuracy.toDouble(), speed)
            renderNav(st)
        }
        if (follow) followCamera(loc)
    }

    private fun followCamera(loc: Location) {
        val m = map ?: return
        val moving = loc.hasBearing() && loc.hasSpeed() && loc.speed > 1.5f
        val b = CameraPosition.Builder()
            .target(LatLng(loc.latitude, loc.longitude))
            .zoom(if (navigating) 17.0 else 16.0)
            .tilt(if (navigating) 50.0 else 0.0)
        if (moving) b.bearing(loc.bearing.toDouble())
        m.animateCamera(CameraUpdateFactory.newCameraPosition(b.build()), 900)
    }

    // =====================================================================
    // Cảnh báo
    // =====================================================================
    private fun handleAlerts(list: List<Alert>, ae: AlertEngine, speedMps: Double) {
        val first = list.firstOrNull()
        if (first != null) {
            tvAlert.text = "${first.icon} ${first.message()}"
            tvAlert.visibility = View.VISIBLE
            ui.removeCallbacks(hideAlert)
            ui.postDelayed(hideAlert, 7000)
            for (a in list) if (a.speakable) speech.say(a.message())
        }
        val kmh = (speedMps * 3.6).roundToInt()
        val over = ae.limitMax > 0 && kmh > ae.limitMax + 3
        if (ae.limitMax > 0) {
            limitSign.text = ae.limitMax.toString()
            limitSign.background = if (over) signOver else signNormal
            limitSign.visibility = View.VISIBLE
        } else {
            limitSign.visibility = View.GONE
        }
        if (ae.limitMin > 0) {
            minSign.text = ae.limitMin.toString()
            minSign.visibility = View.VISIBLE
        } else {
            minSign.visibility = View.GONE
        }
        signCol.visibility =
            if (limitSign.visibility == View.VISIBLE || minSign.visibility == View.VISIBLE) View.VISIBLE else View.GONE
        speedBox.setTextColor(if (over) Color.RED else Color.BLACK)
        val now = System.currentTimeMillis()
        if (over && now - lastOverspeed > 30000) {
            lastOverspeed = now
            speech.say("Bạn đang chạy quá tốc độ cho phép")
        }
    }

    // =====================================================================
    // Chọn điểm đến, tìm đường, dẫn đường
    // =====================================================================
    private fun selectVehicle(v: Vehicle) {
        vehicle = v
        prefs.edit().putString("vehicle", v.key).apply()
        alertEngine?.vehicle = v
        styleChips()
        val d = dest
        val l = last
        if (d != null && l != null) requestRoute(l, d, navigating)
    }

    private fun onDestination(ll: LatLng) {
        dest = ll
        setGeo("dest", Feature.fromGeometry(Point.fromLngLat(ll.longitude, ll.latitude)))
        val l = last
        if (l == null) { toast("Đang chờ tín hiệu GPS…"); return }
        requestRoute(l, ll, navigating)
    }

    private fun requestRoute(from: Location, to: LatLng, isReroute: Boolean) {
        val eng = engine
        if (eng == null) { toast("Chưa nạp xong dữ liệu chỉ đường"); return }
        if (routing) return
        routing = true
        setInfo("Đang tìm đường…")
        val v = vehicle
        io.execute {
            try {
                val r = eng.route(from.latitude, from.longitude, to.latitude, to.longitude, v)
                ui.post { routing = false; onRoute(r, isReroute) }
            } catch (t: Throwable) {
                Log.e(TAG, "route", t)
                ui.post {
                    routing = false
                    setInfo("Không tìm được đường")
                    toast("Không tìm được đường: ${t.message}")
                }
            }
        }
    }

    private fun onRoute(r: Route, isReroute: Boolean) {
        route = r
        val pts = ArrayList<Point>(r.lat.size)
        for (i in r.lat.indices) pts.add(Point.fromLngLat(r.lon[i], r.lat[i]))
        setGeo("route", Feature.fromGeometry(LineString.fromLngLats(pts)))
        setInfo(fmtRemain(r.totalM, r.totalS))
        btnGo.visibility = View.VISIBLE
        if (isReroute && navigating) {
            navigator = Navigator(r)
            speech.say("Đã tính lại đường")
        } else if (!navigating) {
            btnGo.text = "Bắt đầu dẫn đường"
            follow = false
            fitRoute(r)
        }
    }

    private fun fitRoute(r: Route) {
        try {
            val b = LatLngBounds.Builder()
            val step = maxOf(1, r.lat.size / 200)
            var i = 0
            while (i < r.lat.size) { b.include(LatLng(r.lat[i], r.lon[i])); i += step }
            b.include(LatLng(r.lat[r.lat.size - 1], r.lon[r.lon.size - 1]))
            map?.animateCamera(CameraUpdateFactory.newLatLngBounds(b.build(), dp(40), dp(120), dp(40), dp(260)))
        } catch (e: Exception) {
            Log.w(TAG, "fitRoute", e)
        }
    }

    private fun startNav() {
        val r = route ?: return
        navigator = Navigator(r)
        navigating = true
        follow = true
        btnGo.text = "Dừng dẫn đường"
        navBanner.visibility = View.VISIBLE
        searchRow.visibility = View.GONE
        showResults(emptyList())
        tvAction.text = "↑"
        tvSub.text = "Bắt đầu hành trình…"
        val first = r.maneuvers.getOrNull(1)
        val intro = if (first != null) {
            val d = r.cum[first.beginIdx.coerceIn(0, r.cum.size - 1)]
            "Bắt đầu hành trình. Sau ${ViText.dist(d)}, ${ViText.full(first)}"
        } else {
            "Bắt đầu hành trình"
        }
        speech.say(intro, true)
        last?.let { followCamera(it) }
    }

    private fun stopNav() {
        navigating = false
        navigator = null
        route = null
        dest = null
        follow = true
        navBanner.visibility = View.GONE
        searchRow.visibility = View.VISIBLE
        btnGo.visibility = View.GONE
        setGeo("route", null)
        setGeo("dest", null)
        setInfo("Tìm tên ở ô phía trên hoặc nhấn giữ trên bản đồ để chọn điểm đến")
        speech.stop()
    }

    private fun renderNav(st: Navigator.State) {
        val m = st.maneuver
        if (m != null) {
            tvAction.text = "${ViText.arrow(m.type)}  ${ViText.dist(st.distToNext)}"
            tvSub.text = ViText.full(m)
        }
        setInfo(fmtRemain(st.remainM, st.remainS))
        st.say?.let { speech.say(it) }
        if (st.arrived) {
            speech.say("Bạn đã đến nơi", true)
            toast("Bạn đã đến nơi")
            stopNav()
            return
        }
        if (st.offRoute) {
            val now = System.currentTimeMillis()
            val d = dest
            val l = last
            if (d != null && l != null && now - lastReroute > 10000 && !routing) {
                lastReroute = now
                speech.say("Bạn đã đi lệch đường, đang tính lại")
                requestRoute(l, d, true)
            }
        }
    }

    private fun fmtRemain(m: Double, s: Double): String {
        val d = if (m >= 1000) "%.1f km".format(Locale("vi", "VN"), m / 1000.0) else "${(m / 10).roundToInt() * 10} m"
        val min = (s / 60).roundToInt().coerceAtLeast(1)
        val t = if (min >= 60) "${min / 60} giờ ${min % 60} phút" else "$min phút"
        return "$d · $t"
    }

    // =====================================================================
    // =====================================================================
    // Tìm điểm đến
    // =====================================================================
    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etSearch.windowToken, 0)
        etSearch.clearFocus()
    }

    private fun message(title: String, sub: String): List<PlaceResult> = listOf(PlaceResult(title, sub, -1, 0.0, 0.0))

    private fun onQueryChanged(q: String) {
        if (suppressSearch) return
        ui.removeCallbacks(searchRunnable)
        btnClear.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
        if (q.trim().length < 2) {
            showResults(emptyList())
            return
        }
        ui.postDelayed(searchRunnable, 250)
    }

    private fun runSearch() {
        val q = etSearch.text.toString().trim()
        if (q.length < 2) return
        if (!DataFiles.has(this, DataFiles.PLACES)) {
            showResults(message("Chưa có dữ liệu tìm kiếm", "Bấm để tải về (vài trăm MB, nên dùng Wi-Fi)"))
            return
        }
        val seq = ++searchSeq
        val l = last
        val center: LatLng = if (l != null) LatLng(l.latitude, l.longitude) else (map?.cameraPosition?.target ?: LatLng(16.0, 106.0))
        searchIo.execute {
            try {
                val db = placeDb ?: PlaceDb(DataFiles.file(this, DataFiles.PLACES)).also { placeDb = it }
                val res = db.search(q, center.latitude, center.longitude)
                ui.post {
                    if (seq == searchSeq) showResults(if (res.isEmpty()) message("Không tìm thấy", "Thử từ khoá khác") else res)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "search", t)
                ui.post { if (seq == searchSeq) showResults(message("Lỗi tìm kiếm", t.message ?: "")) }
            }
        }
    }

    private fun showResults(list: List<PlaceResult>) {
        results.clear()
        results.addAll(list)
        resultAdapter.notifyDataSetChanged()
        val lp = resultsList.layoutParams
        lp.height = if (list.isEmpty()) dp(4) else minOf(list.size, 6) * dp(58) + dp(4)
        resultsList.layoutParams = lp
        resultsList.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun onResultClick(r: PlaceResult) {
        if (r.kind < 0) {
            if (r.sub.startsWith("Bấm")) downloadPlaces()
            return
        }
        hideKeyboard()
        suppressSearch = true
        etSearch.setText(r.name)
        suppressSearch = false
        btnClear.visibility = View.VISIBLE
        showResults(emptyList())
        val ll = LatLng(r.lat, r.lon)
        if (last == null) map?.animateCamera(CameraUpdateFactory.newLatLngZoom(ll, 15.0))
        follow = false
        onDestination(ll)
    }

    private fun downloadPlaces() {
        val base = prefs.getString("baseUrl", BuildConfig.DATA_BASE_URL) ?: BuildConfig.DATA_BASE_URL
        showResults(message("Đang tải dữ liệu tìm kiếm…", ""))
        Thread {
            try {
                Downloader.download(base.trimEnd('/') + "/" + DataFiles.PLACES, DataFiles.file(this, DataFiles.PLACES)) { done, total ->
                    val t = if (total > 0) " / ${total / 1048576}" else ""
                    ui.post { showResults(message("Đang tải dữ liệu tìm kiếm: ${done / 1048576}$t MB", "")) }
                }
                ui.post {
                    toast("Đã tải xong dữ liệu tìm kiếm")
                    onQueryChanged(etSearch.text.toString())
                }
            } catch (e: Exception) {
                Log.e(TAG, "places download", e)
                ui.post { showResults(message("Tải thất bại", "Bấm để thử lại: " + (e.message ?: ""))) }
            }
        }.start()
    }

    private inner class ResultAdapter : BaseAdapter() {
        override fun getCount(): Int = results.size
        override fun getItem(position: Int): Any = results[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = (convertView as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(8), dp(14), dp(8))
                addView(TextView(this@MainActivity).apply {
                    textSize = 16f; setTextColor(Color.BLACK); typeface = Typeface.DEFAULT_BOLD; maxLines = 1
                })
                addView(TextView(this@MainActivity).apply {
                    textSize = 13f; setTextColor(Color.parseColor("#5F6368")); maxLines = 1
                })
            }
            val r = results[position]
            (row.getChildAt(0) as TextView).text = r.name
            (row.getChildAt(1) as TextView).text = r.subtitle
            return row
        }
    }

    // =====================================================================
    private fun askInstallVietnameseVoice() {
        toast("Máy chưa có giọng đọc tiếng Việt. Hãy cài gói giọng nói tiếng Việt trong Cài đặt.")
        try {
            startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        } catch (e: Exception) {
        }
    }

    // ---- vòng đời MapView
    override fun onStart() { super.onStart(); mapView.onStart() }
    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() { mapView.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); mapView.onSaveInstanceState(outState) }

    override fun onDestroy() {
        try {
            (getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(locListener)
        } catch (e: Exception) {
        }
        speech.shutdown()
        io.shutdownNow()
        searchIo.shutdownNow()
        placeDb?.close()
        mapView.onDestroy()
        super.onDestroy()
    }
}
