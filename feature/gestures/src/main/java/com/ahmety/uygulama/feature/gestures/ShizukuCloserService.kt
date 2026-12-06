package com.ahmety.uygulama.feature.gestures

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import kotlin.system.exitProcess

/**
 * Shizuku'nun kabuk (shell) yetkisiyle çalıştırdığı küçük kullanıcı servisi.
 *
 * Android 14'ten itibaren normal uygulamalar [android.app.ActivityManager.killBackgroundProcesses]
 * ile başka uygulamaları sonlandıramıyor; gerçek kapatma (`am force-stop`) yalnız
 * sistem/kabuk sürecinden yapılabiliyor. Shizuku bu sınıfı kendi yetkili sürecinde
 * oluşturur ve [ShizukuCloser] ona Binder üzerinden paket adını gönderir.
 */
class ShizukuCloserService : Binder() {

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        return when (code) {
            CODE_FORCE_STOP -> {
                data.enforceInterface(DESCRIPTOR)
                val pkg = data.readString().orEmpty()
                val exit = if (pkg.isNotBlank() && PKG_REGEX.matches(pkg)) {
                    runCatching {
                        Runtime.getRuntime().exec(arrayOf("am", "force-stop", pkg)).waitFor()
                    }.getOrDefault(-1)
                } else {
                    -1
                }
                reply?.writeNoException()
                reply?.writeInt(exit)
                true
            }

            CODE_DESTROY -> {
                reply?.writeNoException()
                exitProcess(0)
            }

            else -> super.onTransact(code, data, reply, flags)
        }
    }

    companion object {
        const val DESCRIPTOR = "com.ahmety.uygulama.feature.gestures.IShizukuCloser"
        const val CODE_FORCE_STOP = IBinder.FIRST_CALL_TRANSACTION + 1
        // Shizuku'nun kullanıcı servisini kapatırken kullandığı standart işlem kodu.
        private const val CODE_DESTROY = 16777114
        private val PKG_REGEX = Regex("^[a-zA-Z0-9._]+$")
    }
}
