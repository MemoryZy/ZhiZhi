package cn.memoryzy.zhizhi

import android.app.Application
import cn.memoryzy.zhizhi.core.MonitorStore
import cn.memoryzy.zhizhi.core.ShellDaemon
import cn.memoryzy.zhizhi.core.ShizukuState
import cn.memoryzy.zhizhi.service.ReFreezeService
import cn.memoryzy.zhizhi.ui.theme.ThemePrefs

class ZhizhiApp : Application() {

    override fun onCreate() {
        super.onCreate()
        ShizukuState.init()
        ThemePrefs.ensure(this)
        ReFreezeService.ensureChannels(this)
        val store = MonitorStore(this)
        // 每次启动都确保守护脚本是最新的：脚本升级不需要等有任务才生效，
        // 否则旧脚本可能一直被沿用到下次回冻，改了半天等于没改。
        Thread {
            runCatching {
                if (!ShizukuState.ready()) {
                    Thread.sleep(800)
                    ShizukuState.refresh()
                }
                if (ShizukuState.ready()) ShellDaemon.install(this)
                val tasks = store.all()
                if (tasks.isNotEmpty()) ShellDaemon.sync(this, tasks)
            }
        }.apply { isDaemon = true }.start()
        if (!store.isEmpty()) {
            ReFreezeService.start(this)
        }
    }
}