package com.gameforge.ai

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import rikka.shizuku.Shizuku

object ShizukuManager {

    @Volatile
    private var shellService: IShellService? = null
    var onStatusChanged: (() -> Unit)? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            shellService = IShellService.Stub.asInterface(service)
            onStatusChanged?.invoke()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shellService = null
            onStatusChanged?.invoke()
        }
    }

    fun isBinderAlive(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    fun hasPermission(): Boolean {
        return isBinderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }

    fun isConnected(): Boolean {
        val binder = shellService?.asBinder()
        return binder != null && binder.isBinderAlive
    }

    fun bind(context: Context) {
        if (!hasPermission() || isConnected()) return
        try {
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, ShellUserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shell_service")
                .debuggable(true)
                .version(1)
            Shizuku.bindUserService(args, connection)
        } catch (_: Throwable) {
        }
    }

    fun exec(cmd: String): String {
        val svc = shellService
        if (svc == null || !svc.asBinder().isBinderAlive) {
            return "ERR: Shizuku connected nahi hai"
        }
        return try {
            svc.runCommand(cmd)
        } catch (e: Throwable) {
            "ERR: ${e.message}"
        }
    }
}
