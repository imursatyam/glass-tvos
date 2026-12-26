package dev.glasstvos.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class UsbMountReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MEDIA_MOUNTED -> {
                val path = intent.data?.path ?: "External storage"
                Toast.makeText(
                    context,
                    "USB Connected ($path) — Open Files in Glass TvOs",
                    Toast.LENGTH_LONG
                ).show()
                context.sendBroadcast(Intent("dev.glasstvos.launcher.USB_EVENT").apply {
                    setPackage(context.packageName)
                    putExtra("path", path)
                })
            }
        }
    }
}
