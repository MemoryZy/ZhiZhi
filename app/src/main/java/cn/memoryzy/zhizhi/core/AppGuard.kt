package cn.memoryzy.zhizhi.core

import android.content.Context
import android.provider.Settings

/**
 * 系统关键应用不允许冻结：知止自己、系统界面、当前输入法一旦被冻，设备就没法正常操作了。
 * 手动冻结、接口调用、自检补冻共用这一份判断。
 */
object AppGuard {

    fun isProtected(context: Context, packageName: String): Boolean {
        val app = context.applicationContext
        if (packageName == app.packageName) return true
        if (packageName == "com.android.systemui") return true
        val defaultIme = runCatching {
            Settings.Secure.getString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore("/")
        }.getOrNull()
        return !defaultIme.isNullOrBlank() && packageName == defaultIme
    }
}
