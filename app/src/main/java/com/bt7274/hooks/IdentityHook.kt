package com.bt7274.hooks

import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ① 身份局部伪装
 *
 * 证据链（TIM 4.1.0.4050）：
 *   BaseApplicationImpl.getQua()  -> cooperation.qzone.QUA.getQUA3()
 *   BaseApplicationImpl.getAppId() -> com.tencent.common.config.AppSetting.f() -> 537298353
 *   LoginServiceImpl.<clinit> 装配 InitLoginConfig{appid, qua} 交给 NT native
 *
 * 策略：QUA 全局伪装（版本串不是鉴权材料），AppID 默认不动；
 *      若用户显式开启 AppID，只在登录/鉴权栈之外生效（局部伪装）。
 */
object IdentityHook {

    private const val TIM_QUA = "V1_AND_SQ_9.0.95_4050_TIM_D"
    private const val QQ_QUA = "V1_AND_SQ_9.5.0_17430_YYB_D"

    private const val TIM_APPID = 537298353
    private const val QQ_APPID = 537413087

    private const val QUA_CLASS = "cooperation.qzone.QUA"
    private const val APP_IMPL = "com.tencent.common.app.BaseApplicationImpl"
    private const val APP_SETTING = "com.tencent.common.config.AppSetting"
    private const val LOGIN_SVC = "com.tencent.qqnt.kernel.api.impl.LoginServiceImpl"
    private const val INIT_CFG = "com.tencent.qqnt.kernel.nativeinterface.InitLoginConfig"

    fun install(cl: ClassLoader) {
        if (Config.spoofQua) {
            hookQua3(cl)
            hookCoreInQua(cl)
            hookAppImplQua(cl)
            rewriteInitLoginConfig(cl)
        }
        if (Config.spoofAppId) hookAppId(cl)
    }

    // ---------- QUA ----------

    /** QUA.getQUA3() 返回完整 QUA —— 最上游、覆盖 NT 初始化与经典层 */
    private fun hookQua3(cl: ClassLoader) = L.safe("id:getQUA3") {
        val c = XposedHelpers.findClass(QUA_CLASS, cl)
        XposedHelpers.findAndHookMethod(c, "getQUA3", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                p.result = QQ_QUA
            }
        })
        L.log("id: getQUA3 -> $QQ_QUA")
    }

    /** getCoreInQua() = QUA.substring(3,25)，空间/图片域名要用，必须同步伪装 */
    private fun hookCoreInQua(cl: ClassLoader) = L.safe("id:getCoreInQua") {
        val c = XposedHelpers.findClass(QUA_CLASS, cl)
        val core = QQ_QUA.substring(3, 25)
        XposedHelpers.findAndHookMethod(c, "getCoreInQua", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                p.result = core
            }
        })
        L.log("id: getCoreInQua -> $core")
    }

    private fun hookAppImplQua(cl: ClassLoader) = L.safe("id:appImplQua") {
        val c = XposedHelpers.findClass(APP_IMPL, cl)
        XposedHelpers.findAndHookMethod(c, "getQua", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                p.result = QQ_QUA
            }
        })
        L.log("id: BaseApplicationImpl.getQua -> $QQ_QUA")
    }

    /**
     * 双保险：NT 内核在 initConfig 时把字段灌给 native。
     * 若 LoginServiceImpl 的 <clinit> 早于我们的 Hook 执行，此处直接把字段改掉。
     */
    private fun rewriteInitLoginConfig(cl: ClassLoader) = L.safe("id:initLoginConfig") {
        val cfgCls = XposedHelpers.findClass(INIT_CFG, cl)
        val svcCls = XposedHelpers.findClass(LOGIN_SVC, cl)
        XposedHelpers.findAndHookMethod(svcCls, "initConfig",
            XposedHelpers.findClass("com.tencent.qqnt.kernel.nativeinterface.InitLoginConfig", cl),
            object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    try {
                        val cfg = p.args[0] ?: return
                        XposedHelpers.setObjectField(cfg, "qua", QQ_QUA)
                        if (Config.spoofAppId && !authGuarded()) {
                            XposedHelpers.setLongField(cfg, "appid", QQ_APPID.toLong())
                        }
                        L.dbg("initConfig patched qua/appid")
                    } catch (t: Throwable) {
                        L.log("initConfig patch fail: $t")
                    }
                }
            })
        // 兜底 getter：某些调用方直接读字段副本
        XposedHelpers.findAndHookMethod(cfgCls, "getQua", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                p.result = QQ_QUA
            }
        })
        L.log("id: InitLoginConfig patched")
    }

    // ---------- AppID（可选，默认关闭）----------

    private fun hookAppId(cl: ClassLoader) = L.safe("id:appId") {
        val setting = XposedHelpers.findClass(APP_SETTING, cl)
        // TIM: f()I   (平板分支回落 g:I)
        XposedHelpers.findAndHookMethod(setting, "f", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                if (authGuarded()) return
                if ((p.result as? Int) == TIM_APPID) p.result = QQ_APPID
            }
        })
        L.log("id: AppSetting.f -> $QQ_APPID (auth-guarded=${Config.spoofOnlyOutsideAuth})")
    }

    private fun authGuarded(): Boolean = Config.spoofOnlyOutsideAuth && L.inAuthStack()
}
