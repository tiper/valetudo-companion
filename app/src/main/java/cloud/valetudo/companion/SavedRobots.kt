package cloud.valetudo.companion

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.core.net.toUri
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * A robot added by address. Unlike mDNS discovery, this works across VPNs and routed networks,
 * since the app talks to the robot directly by IP or hostname.
 *
 * [name], [id] and [version] are what the robot last reported, so the list stays readable while it's offline.
 */
data class SavedRobot(
    val baseUrl: String,
    val name: String = "",
    val id: String = "",
    val version: String = ""
) {
    fun toInstance(status: RobotStatus) = DiscoveredValetudoInstance(
        id = id,
        model = "",
        manufacturer = "",
        valetudoVersion = version,
        host = baseUrl.toUri().host ?: baseUrl,
        serviceName = "",
        name = name,
        savedUrl = baseUrl,
        status = status
    )
}

enum class RobotStatus(@StringRes val label: Int) {
    CHECKING(R.string.status_checking),
    ONLINE(R.string.status_online),
    LOGIN_REQUIRED(R.string.status_login_required),
    OFFLINE(R.string.status_offline)
}

/**
 * Brackets an IPv6 literal (escaping a zone id like %wlan0), so a host can go into a URL.
 * Hosts that are already bracketed, as android.net.Uri returns them, are left alone.
 */
fun urlHost(host: String) =
    if (':' in host && !host.startsWith('[')) "[${host.replace("%", "%25")}]" else host

object SavedRobots {
    private const val PREFS = "saved_robots"
    private const val KEY = "robots"
    private const val TAG = "cloud.valetudo"

    /**
     * Turns user input such as "192.168.1.50", "robot.lan:8080" or "http://192.168.1.50/"
     * into a base URL without a trailing slash. Returns null if it can't be parsed.
     */
    fun normalize(input: String): String? {
        val text = input.trim().let {
            when {
                "://" in it -> it
                it.count { c -> c == ':' } > 1 -> "http://${urlHost(it)}" // a bare IPv6 address
                else -> "http://$it"
            }
        }
        val uri = text.toUri()
        val scheme = uri.scheme?.lowercase()
        val host = uri.host
        if ((scheme != "http" && scheme != "https") || host.isNullOrEmpty()) return null

        val port = if (uri.port != -1) ":${uri.port}" else ""
        return "$scheme://${urlHost(host)}$port${uri.path.orEmpty().trimEnd('/')}"
    }

    fun load(context: Context): List<SavedRobot> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        val array = try {
            JSONArray(raw)
        } catch (e: JSONException) {
            Log.w(TAG, "Saved robots are unreadable", e)
            return emptyList()
        }
        return (0 until array.length()).mapNotNull {
            try {
                val o = array.getJSONObject(it)
                SavedRobot(o.getString("url"), o.optString("name"), o.optString("id"), o.optString("version"))
            } catch (e: JSONException) {
                Log.w(TAG, "Skipping unreadable saved robot $it", e)
                null
            }
        }
    }

    /** Adds [robot], or replaces the saved robot with the same URL. Returns the new list. */
    fun put(context: Context, robot: SavedRobot): List<SavedRobot> {
        val robots = load(context)
        val index = robots.indexOfFirst { it.baseUrl == robot.baseUrl }
        return save(context, if (index == -1) robots + robot else robots.toMutableList().also { it[index] = robot })
    }

    fun remove(context: Context, baseUrl: String): List<SavedRobot> =
        save(context, load(context).filter { it.baseUrl != baseUrl })

    private fun save(context: Context, robots: List<SavedRobot>): List<SavedRobot> {
        val array = JSONArray()
        robots.forEach {
            array.put(JSONObject().put("url", it.baseUrl).put("name", it.name).put("id", it.id).put("version", it.version))
        }
        prefs(context).edit { putString(KEY, array.toString()) }
        return robots
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * Asks the robot's Valetudo API who it is, and returns its status with [robot] updated from
     * what it reported. Blocking: call it off the main thread.
     * The requests come from this app, so per-app VPN routing applies to them.
     */
    fun probe(robot: SavedRobot): Pair<RobotStatus, SavedRobot> {
        val base = robot.baseUrl
        val (code, info) = getJson("$base/api/v2/robot")
        if (code == 401) return RobotStatus.LOGIN_REQUIRED to robot
        if (info == null) return RobotStatus.OFFLINE to robot

        // A follow-up request can fail on a flaky tunnel; keep what we knew rather than blanking it.
        val version = getJson("$base/api/v2/valetudo/version").json?.optString("release").orEmpty()
            .ifEmpty { robot.version }
        val friendlyName = getJson("$base/api/v2/valetudo/config/customizations").json?.optString("friendlyName").orEmpty()
        // The id never changes, so only ask once.
        // "valetudo-examplerobotname.local" -> "examplerobotname", the same id mDNS uses
        val id = robot.id.ifEmpty {
            getJson("$base/api/v2/networkadvertisement/properties").json?.optString("zeroconfHostname").orEmpty()
                .removePrefix("valetudo-").removeSuffix(".local")
        }
        val name = friendlyName.ifEmpty { "${info.optString("manufacturer")} ${info.optString("modelName")}".trim() }
            .ifEmpty { robot.name }

        return RobotStatus.ONLINE to robot.copy(name = name, id = id, version = version)
    }

    private data class Response(val code: Int, val json: JSONObject?)

    private fun getJson(url: String): Response {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 4000
            connection.readTimeout = 4000
            val code = connection.responseCode
            val json = if (code == 200) JSONObject(connection.inputStream.bufferedReader().use { it.readText() }) else null
            Response(code, json)
        } catch (e: Exception) {
            Response(-1, null)
        } finally {
            connection?.disconnect()
        }
    }
}
