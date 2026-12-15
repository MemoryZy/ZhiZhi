package cn.memoryzy.zhizhi.core

import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

/**
 * Shizuku 连接与授权状态，全局唯一。
 */
object ShizukuState {

    const val REQUEST_CODE = 3104

    private val _binderAlive = MutableStateFlow(false)
    private val _granted = MutableStateFlow(false)

    val binderAlive: StateFlow<Boolean> = _binderAlive.asStateFlow()
    val granted: StateFlow<Boolean> = _granted.asStateFlow()

    private var initialized = false

    private val receivedListener = Shizuku.OnBinderReceivedListener { refresh() }
    private val deadListener = Shizuku.OnBinderDeadListener {
        _binderAlive.value = false
        _granted.value = false
    }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        _granted.value = grantResult == PackageManager.PERMISSION_GRANTED
        refresh()
    }

    fun init() {
        if (initialized) return
        initialized = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(receivedListener)
            Shizuku.addBinderDeadListener(deadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }
        refresh()
    }

    fun refresh() {
        val alive = ShizukuShell.binderAlive()
        _binderAlive.value = alive
        _granted.value = if (alive) {
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
                .getOrDefault(false)
        } else {
            false
        }
    }

    fun requestPermission() {
        if (!_binderAlive.value || _granted.value) return
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
    }

    fun ready(): Boolean = _binderAlive.value && _granted.value
}