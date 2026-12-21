package cn.memoryzy.zhizhi

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import cn.memoryzy.zhizhi.core.SchemeHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 对外接口的入口：不绘制界面，解析 zhizhi:// 链接，把动作跑完，提示一句结果就结束。
 */
class SchemeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent?.data
        if (intent?.action != Intent.ACTION_VIEW || data == null) {
            finish()
            return
        }

        val appContext = applicationContext
        val userId = data.getQueryParameter("user")?.trim()?.toIntOrNull() ?: 0
        val packageName = data.getQueryParameter("package")
        val scheme = data.scheme
        val host = data.host

        lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    SchemeHandler.handle(appContext, scheme, host, packageName, userId)
                }.getOrElse { "调用失败：${it.message ?: "未知错误"}" }
            }
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
