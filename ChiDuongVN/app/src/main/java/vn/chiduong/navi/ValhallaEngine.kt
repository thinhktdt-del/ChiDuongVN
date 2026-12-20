package vn.chiduong.navi

import android.content.Context
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * Bọc thư viện valhalla-mobile (chỉ đường offline).
 *
 * Cố ý dùng reflection: tên gói của các lớp model/config trong thư viện chưa được kiểm chứng
 * lúc viết mã này. Sau khi bản build đầu chạy được, có thể đổi sang API có kiểu (typed) cho gọn:
 *   val valhalla = Valhalla(context, ValhallaConfigBuilder().withTileExtract(path).build())
 *   val resp = valhalla.route(RouteRequest(locations = ..., costing = ...))
 * Mọi chỗ cần sửa nằm trong tệp này.
 */
class ValhallaEngine(ctx: Context, tarPath: String) {
    private val moshi: Moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
    private val instance: Any
    private val routeMethod: Method

    init {
        val builderCls = firstClass(
            "com.valhalla.valhalla.config.ValhallaConfigBuilder",
            "com.valhalla.config.ValhallaConfigBuilder",
            "com.valhalla.valhalla.ValhallaConfigBuilder",
            "com.valhalla.config.models.ValhallaConfigBuilder"
        )
        val builder = builderCls.getDeclaredConstructor().newInstance()
        val withTile = builderCls.getMethod("withTileExtract", String::class.java)
        val builder2 = withTile.invoke(builder, tarPath) ?: builder
        val config = builder2.javaClass.getMethod("build").invoke(builder2)
            ?: error("ValhallaConfigBuilder.build() trả về null")

        val vCls = Class.forName("com.valhalla.valhalla.Valhalla")
        instance = newValhalla(vCls, ctx, config)
        routeMethod = vCls.methods.first { it.name == "route" && it.parameterTypes.size == 1 }
    }

    private fun firstClass(vararg names: String): Class<*> {
        for (n in names) {
            try {
                return Class.forName(n)
            } catch (e: ClassNotFoundException) {
            }
        }
        throw ClassNotFoundException("Không thấy lớp nào trong: " + names.joinToString())
    }

    private fun newValhalla(cls: Class<*>, ctx: Context, config: Any): Any {
        val app = ctx.applicationContext
        cls.constructors.firstOrNull { it.parameterTypes.size == 2 }?.let { return it.newInstance(app, config) }
        // Hàm khởi tạo "tổng hợp" của Kotlin cho tham số mặc định:
        // (Context, Config, Manager, Moshi, mask, marker); mask 12 = dùng mặc định cho 2 tham số cuối
        val syn = cls.constructors.first { it.parameterTypes.size == 6 }
        return syn.newInstance(app, config, null, null, 12, null)
    }

    private fun requestJson(fLat: Double, fLon: Double, tLat: Double, tLon: Double, v: Vehicle, withOptions: Boolean): String {
        val loc = JSONArray()
            .put(JSONObject().put("lat", fLat).put("lon", fLon))
            .put(JSONObject().put("lat", tLat).put("lon", tLon))
        val req = JSONObject().put("locations", loc).put("costing", v.costing).put("language", "en-US")
        if (withOptions && v == Vehicle.MOTORCYCLE) {
            // Cao tốc cấm mô tô/xe máy ở Việt Nam: hạ mức ưu tiên đường cao tốc
            req.put("costing_options", JSONObject().put("motorcycle", JSONObject().put("use_highways", 0.0)))
        }
        return req.toString()
    }

    private fun call(json: String): String {
        val reqType = routeMethod.parameterTypes[0]
        val req = moshi.adapter<Any>(reqType).fromJson(json) ?: error("Không tạo được RouteRequest")
        val raw: Any? = try {
            routeMethod.invoke(instance, req)
        } catch (e: InvocationTargetException) {
            throw (e.cause ?: e)
        }
        val resp = raw ?: error("Valhalla trả về null")
        val body = resp.javaClass.getMethod("getJsonResponse").invoke(resp) ?: error("Phản hồi không phải JSON")
        return moshi.adapter<Any>(body.javaClass).toJson(body)
    }

    @Synchronized
    fun route(fLat: Double, fLon: Double, tLat: Double, tLon: Double, v: Vehicle): Route {
        val json = try {
            call(requestJson(fLat, fLon, tLat, tLon, v, true))
        } catch (first: Throwable) {
            // thử lại không kèm tuỳ chọn costing (phòng lệch cấu trúc model)
            call(requestJson(fLat, fLon, tLat, tLon, v, false))
        }
        return RouteParser.parse(json)
    }
}
