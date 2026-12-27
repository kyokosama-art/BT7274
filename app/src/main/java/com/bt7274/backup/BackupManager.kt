package com.bt7274.backup

import android.content.Context
import android.content.SharedPreferences
import com.bt7274.ui.data.FeatureRegistry
import org.json.JSONObject

/**
 * 配置备份/恢复（Stage 5，schema=1）。
 *
 * 白名单：
 *   toggles     41 个 FeatureRegistry 布尔开关
 *   linkRules   linkPkgBili / linkPkgXhs / linkOpenRules（保持原始多行字符串）
 *   appearance  uiStyle / colorMode / monet / themeSeed
 *   settings    autoUpdate
 * 明确不包含：诊断事件/心跳、lastRunVersionCode、appliedSnapshot、安装包、账号、票据、Cookie、设备标识或任何运行态数据。
 */
object BackupManager {
    const val SCHEMA = 1
    const val APP = "BT7274"
    const val KEY_LINK_BILI = "linkPkgBili"
    const val KEY_LINK_XHS = "linkPkgXhs"
    const val KEY_LINK_RULES = "linkOpenRules"
    const val KEY_UI_STYLE = "uiStyle"
    const val KEY_COLOR_MODE = "colorMode"
    const val KEY_MONET = "monet"
    const val KEY_THEME_SEED = "themeSeed"
    const val KEY_AUTO_UPDATE = "autoUpdate"

    data class BackupData(
        val schema: Int,
        val appVersion: String,
        val toggles: Map<String, Boolean>,
        val linkRules: Map<String, String>,
        val appearance: Map<String, Any>,
        val settings: Map<String, Any>,
        val unknownKeys: List<String>,
        val typeErrors: List<String>
    )

    data class ParseResult(val data: BackupData?, val error: String?)

    fun build(ctx: Context, prefs: SharedPreferences): String {
        val toggles = JSONObject()
        for (t in FeatureRegistry.toggles) toggles.put(t.key, prefs.getBoolean(t.key, t.defaultOn))
        val links = JSONObject().apply {
            put(KEY_LINK_BILI, prefs.getString(KEY_LINK_BILI, "") ?: "")
            put(KEY_LINK_XHS, prefs.getString(KEY_LINK_XHS, "") ?: "")
            put(KEY_LINK_RULES, prefs.getString(KEY_LINK_RULES, "") ?: "")
        }
        val appearance = JSONObject().apply {
            put(KEY_UI_STYLE, prefs.getString(KEY_UI_STYLE, "miuix") ?: "miuix")
            put(KEY_COLOR_MODE, prefs.getString(KEY_COLOR_MODE, "system") ?: "system")
            put(KEY_MONET, prefs.getBoolean(KEY_MONET, true))
            put(KEY_THEME_SEED, prefs.getInt(KEY_THEME_SEED, 0))
        }
        val settings = JSONObject().apply {
            put(KEY_AUTO_UPDATE, prefs.getBoolean(KEY_AUTO_UPDATE, true))
        }
        val appVersion = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }
        return JSONObject().apply {
            put("schema", SCHEMA)
            put("app", APP)
            put("appVersion", appVersion)
            put("exportedAt", System.currentTimeMillis())
            put("toggles", toggles)
            put("linkRules", links)
            put("appearance", appearance)
            put("settings", settings)
        }.toString(2)
    }

    fun parse(text: String): ParseResult {
        val root = try { JSONObject(text) } catch (t: Throwable) { return ParseResult(null, "不是有效的 JSON 配置文件") }
        val schema = root.optInt("schema", -1)
        if (schema != SCHEMA) return ParseResult(null, "不支持的备份版本 schema=${if (schema < 0) "缺失" else schema}，需要 schema=$SCHEMA")
        if (root.optString("app", "") != APP) return ParseResult(null, "不是 BT7274 的备份文件（app 字段不匹配）")

        val unknown = ArrayList<String>()
        val errors = ArrayList<String>()
        val toggles = LinkedHashMap<String, Boolean>()
        root.optJSONObject("toggles")?.let { o ->
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                if (FeatureRegistry.toggle(k) == null) { unknown.add("toggles.$k"); continue }
                val v = o.opt(k)
                if (v is Boolean) toggles[k] = v else errors.add("toggles.$k 应为布尔值，已跳过")
            }
        } ?: errors.add("缺少 toggles 对象")

        val linkRules = LinkedHashMap<String, String>()
        root.optJSONObject("linkRules")?.let { o ->
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                if (k !in listOf(KEY_LINK_BILI, KEY_LINK_XHS, KEY_LINK_RULES)) { unknown.add("linkRules.$k"); continue }
                val v = o.opt(k)
                if (v is String) linkRules[k] = v else errors.add("linkRules.$k 应为字符串，已跳过")
            }
        } ?: errors.add("缺少 linkRules 对象")

        val appearance = LinkedHashMap<String, Any>()
        root.optJSONObject("appearance")?.let { o ->
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = o.opt(k)
                when (k) {
                    KEY_UI_STYLE -> if (v is String && (v == "miuix" || v == "material")) appearance[k] = v else errors.add("appearance.uiStyle 仅支持 miuix / material，已跳过")
                    KEY_COLOR_MODE -> if (v is String && (v == "system" || v == "light" || v == "dark")) appearance[k] = v else errors.add("appearance.colorMode 仅支持 system / light / dark，已跳过")
                    KEY_MONET -> if (v is Boolean) appearance[k] = v else errors.add("appearance.monet 应为布尔值，已跳过")
                    KEY_THEME_SEED -> if (v is Number) appearance[k] = v.toInt() else errors.add("appearance.themeSeed 应为整数颜色值，已跳过")
                    else -> unknown.add("appearance.$k")
                }
            }
        } ?: errors.add("缺少 appearance 对象")

        val settings = LinkedHashMap<String, Any>()
        root.optJSONObject("settings")?.let { o ->
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = o.opt(k)
                if (k == KEY_AUTO_UPDATE) {
                    if (v is Boolean) settings[k] = v else errors.add("settings.autoUpdate 应为布尔值，已跳过")
                } else unknown.add("settings.$k")
            }
        } ?: errors.add("缺少 settings 对象")

        return ParseResult(
            BackupData(schema, root.optString("appVersion", ""), toggles, linkRules, appearance, settings, unknown, errors),
            null
        )
    }

    /** 备份中为 true 的高风险/带副作用项（需要额外确认，不能被静默导入）。 */
    fun warningToggles(data: BackupData): List<FeatureRegistry.ToggleSpec> =
        data.toggles.filter { it.value }.keys.mapNotNull { FeatureRegistry.toggle(it) }.filter { it.warning || it.risk != FeatureRegistry.Risk.LOW }
}
