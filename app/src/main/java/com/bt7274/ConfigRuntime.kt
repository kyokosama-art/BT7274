package com.bt7274

import android.content.Context

/**
 * 进程内保存的真实 Context，供配置类动态钩子查询 Provider 使用。
 *
 * 仅在 TIM 进程启动、Application.attachBaseContext 阶段写入；不保存 Activity，
 * 不跨进程共享。
 */
object ConfigRuntime {
    @Volatile var appContext: Context? = null
}
