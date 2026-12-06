package com.ahmety.uygulama.feature.gestures

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Parcel
import rikka.shizuku.Shizuku
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

/**
 * Shizuku üzerinden başka uygulamaları sessizce kapatır (`am force-stop`).
 *
 * Shizuku kurulu değilse ya da izin verilmemişse sessizce `false` döner;
 * çağıran yer (ör. [RecentAppsPanel]) eski yola düşer ve hata göstermez.
 */
object ShizukuCloser {

    enum class Status {
        /** Shizuku çalışıyor ve My Uygulama'ya izin verilmiş. */
        READY,

        /** Shizuku çalışıyor ama henüz izin istenmemiş/verilmemiş. */
        NEED_PERMISSION,

        /** Shizuku kurulu değil ya da sunucusu başlatılmamış. */
        UNAVAILABLE,
    }

    private const val PERMISSION_REQUEST_CODE = 4071
    private val executor = Executors.newSingleThreadExecutor()
    private val pending = ConcurrentLinkedQueue<String>()

    @Volatile
    private var binder: IBinder? = null

    @Volatile
    private var binding = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            binder = service
            binding = false
            drainPending()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
            binding = false
        }
    }

    fun status(): Status {
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return Status.UNAVAILABLE
        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) Status.READY else Status.NEED_PERMISSION
    }

    /** Shizuku binder'ı geldiğinde ya da koptuğunda haberdar olmak için dinleyici ekler. */
    fun observe(onChange: (Status) -> Unit): () -> Unit {
        val received = Shizuku.OnBinderReceivedListener { onChange(status()) }
        val dead = Shizuku.OnBinderDeadListener {
            binder = null
            binding = false
            onChange(status())
        }
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(received)
            Shizuku.addBinderDeadListener(dead)
        }
        return {
            runCatching {
                Shizuku.removeBinderReceivedListener(received)
                Shizuku.removeBinderDeadListener(dead)
            }
        }
    }

    /** Shizuku çalışıyorsa uygulama içinden tek seferlik izin penceresini açar. */
    fun requestPermission(onResult: ((Boolean) -> Unit)? = null) {
        when (status()) {
            Status.READY -> {
                onResult?.invoke(true)
                return
            }

            Status.UNAVAILABLE -> {
                onResult?.invoke(false)
                return
            }

            Status.NEED_PERMISSION -> Unit
        }
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode != PERMISSION_REQUEST_CODE) return
                runCatching { Shizuku.removeRequestPermissionResultListener(this) }
                onResult?.invoke(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
        runCatching {
            Shizuku.addRequestPermissionResultListener(listener)
            Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
        }.onFailure {
            runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
            onResult?.invoke(false)
        }
    }

    /**
     * Verilen paketi Shizuku üzerinden kapatmayı dener.
     *
     * @return Shizuku hazır ve kapatma isteği kuyruğa alındıysa `true`.
     */
    fun forceStop(context: Context, pkg: String): Boolean {
        if (pkg.isBlank() || pkg == context.packageName) return false
        if (status() != Status.READY) return false

        val currentBinder = binder
        if (currentBinder != null && currentBinder.isBinderAlive) {
            executor.execute { sendForceStop(currentBinder, pkg) }
            return true
        }

        pending.add(pkg)
        ensureBound(context.applicationContext ?: context)
        return true
    }

    private fun ensureBound(appContext: Context) {
        if (binding) return
        binding = true
        val args = Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, ShizukuCloserService::class.java.name),
        )
            .daemon(true)
            .processNameSuffix("shizuku_closer")
            .debuggable(false)
            .version(1)

        runCatching {
            Shizuku.bindUserService(args, connection)
        }.onFailure {
            binding = false
            pending.clear()
        }
    }

    private fun drainPending() {
        val currentBinder = binder ?: return
        if (!currentBinder.isBinderAlive) {
            binder = null
            return
        }
        executor.execute {
            while (true) {
                val pkg = pending.poll() ?: break
                sendForceStop(currentBinder, pkg)
            }
        }
    }

    private fun sendForceStop(service: IBinder, pkg: String) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ShizukuCloserService.DESCRIPTOR)
            data.writeString(pkg)
            service.transact(ShizukuCloserService.CODE_FORCE_STOP, data, reply, 0)
            reply.readException()
        } catch (_: Throwable) {
            if (!service.isBinderAlive) binder = null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
