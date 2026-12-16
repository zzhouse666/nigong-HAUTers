package com.fengkao.timetable.data

import android.content.Context
import com.chaquo.python.android.AndroidPlatform
import com.chaquo.python.Python
import com.chaquo.python.PyObject
import kotlinx.coroutines.sync.Mutex

/**
 * Chaquopy 运行时的唯一入口。
 *
 * - Python 解释器在一个进程里只能启动一次，课表同步、桌面组件刷新、教务查询都会用到，
 *   所以启动放在这里加锁；
 * - [mutex] 供所有调用方串行执行：school_sdk 的登录会话按账号缓存在 Python 进程里，
 *   并发调用同一个会话并不安全。
 */
object PythonBridge {
    private val pyLock = Any()

    /** 会话 Cookie 的落盘目录是否已经告诉 Python 侧 */
    private var storageReady = false

    /** 所有 schedule_bridge 调用共用 */
    val mutex = Mutex()

    fun bridge(context: Context): PyObject {
        synchronized(pyLock) {
            if (!Python.isStarted()) Python.start(AndroidPlatform(context.applicationContext))
        }
        val module = Python.getInstance().getModule("schedule_bridge")
        // 只在第一次把可写目录交给 Python：Chaquopy 的 assets 是只读的，
        // 会话 Cookie 必须写进应用私有 files 目录，进程被杀后还能复用。
        if (!storageReady) {
            synchronized(pyLock) {
                if (!storageReady) {
                    // 失败就保持 false，下次调用再试一次；否则免登录续期会静默失效
                    storageReady = runCatching {
                        val dir = java.io.File(context.applicationContext.filesDir, "zf_session").absolutePath
                        module.callAttr("set_storage_dir", dir)
                    }.isSuccess
                }
            }
        }
        return module
    }
}
