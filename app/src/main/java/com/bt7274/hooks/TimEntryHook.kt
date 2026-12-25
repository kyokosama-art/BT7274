package com.bt7274.hooks

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.bt7274.Config
import com.bt7274.L
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * ⑦ TIM 内部入口 —— 在 TIM「我」页二维码图标旁添加 "BT7274" 入口，点击打开模块面板。
 *
 * 移植自 QAuxiliary: me.hd.hook.TimMineAddPdFunc（TIM 我的添加频道入口），
 * 原版是加一个「频」字跳转 https://pd.qq.com/；BT7274 改为加 "BT7274" 跳转本模块 MainActivity。
 * 许可：AGPL-3.0 + QAuxiliary 通用许可协议 v2，见 NOTICE.md。
 *
 * TIM 4.1.0.4050 实证（classes9.dex）：
 *   Lcom/tencent/mobileqq/activity/tim/mine/e; 构造 (Landroid/content/Context;Landroid/view/View;)V
 *   fields: d=Lcom/tencent/mobileqq/activity/tim/mine/a/a/b;   （ViewBinding）
 *   binding a=Landroidx/constraintlayout/widget/ConstraintLayout;  d=Landroid/widget/ImageView;（二维码）
 *
 * 修改：原版直接引用 androidx.constraintlayout 类型；BT7274 无 AndroidX 依赖，改用反射调用
 * ConstraintSet.clone/connect/applyTo，逻辑与 QAuxiliary 相同（START→二维码 END，margin 16dp）。
 */
object TimEntryHook {

    private const val MINE_VH = "com.tencent.mobileqq.activity.tim.mine.e"
    private const val MODULE_PKG = "com.bt7274"
    private const val MODULE_ACT = "com.bt7274.ui.MainActivity"
    private const val TAG_KEY = "bt7274_mine_entry"

    // ConstraintSet 常量
    private const val BOTTOM = 3
    private const val TOP = 4
    private const val START = 6
    private const val END = 7

    @Volatile private var installed = false

    fun install(cl: ClassLoader) {
        if (!Config.timMineEntry || installed) return
        val c = XposedHelpers.findClass(MINE_VH, cl)
        XposedHelpers.findAndHookConstructor(c, Context::class.java, View::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(p: MethodHookParam) {
                    L.safe("entry:inject") { inject(p, cl) }
                }
            })
        installed = true
        L.log("entry: TIM「我」页 BT7274 入口已挂（$MINE_VH）")
    }

    private fun inject(p: XC_MethodHook.MethodHookParam, cl: ClassLoader) {
        val ctx = p.args[0] as? Context ?: return
        val binding = XposedHelpers.getObjectField(p.thisObject, "d") ?: return
        val root = XposedHelpers.getObjectField(binding, "a") as? ViewGroup ?: return
        val qr = XposedHelpers.getObjectField(binding, "d") as? ImageView ?: return
        if (root.findViewWithTag<View>(TAG_KEY) != null) return

        val tv = TextView(ctx).apply {
            tag = TAG_KEY
            id = View.generateViewId()
            text = "BT7274"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.04f
            setTextColor(Color.WHITE)
            // Material 3 Expressive 风格胶囊：青绿渐变 + 全圆角 + 轻投影
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF2A8C82.toInt(), 0xFF17635B.toInt())).apply {
                cornerRadius = dp(ctx, 999).toFloat()
            }
            elevation = dp(ctx, 2).toFloat()
            setPadding(dp(ctx, 14), dp(ctx, 7), dp(ctx, 14), dp(ctx, 7))
            setOnClickListener { v ->
                try {
                    val i = Intent()
                    i.setClassName(MODULE_PKG, MODULE_ACT)
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    v.context.startActivity(i)
                } catch (t: Throwable) {
                    L.log("entry: 打开 BT7274 面板失败 $t")
                }
            }
        }
        root.addView(tv)

        val csClass = XposedHelpers.findClass("androidx.constraintlayout.widget.ConstraintSet", cl)
        val cs = XposedHelpers.newInstance(csClass)
        XposedHelpers.callMethod(cs, "clone", root)
        val margin = dp(ctx, 12)
        XposedHelpers.callMethod(cs, "connect", tv.id, START, qr.id, END, margin)
        XposedHelpers.callMethod(cs, "connect", tv.id, TOP, qr.id, TOP, 0)
        XposedHelpers.callMethod(cs, "connect", tv.id, BOTTOM, qr.id, BOTTOM, 0)
        XposedHelpers.callMethod(cs, "applyTo", root)
        L.dbg("entry: BT7274 view injected next to qrCode (id=${qr.id})")
    }

    private fun dp(ctx: Context, v: Int): Int =
        (v * ctx.resources.displayMetrics.density + 0.5f).toInt()
}
