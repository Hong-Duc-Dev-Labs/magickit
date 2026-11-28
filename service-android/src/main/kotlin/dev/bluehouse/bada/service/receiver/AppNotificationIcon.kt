package dev.bluehouse.bada.service.receiver

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas

internal object AppNotificationIcon {
    @Volatile
    private var cached: Bitmap? = null

    fun getLargeIcon(context: Context): Bitmap? {
        cached?.let { return it }
        val app = context.applicationContext
        val drawable = runCatching { app.packageManager.getApplicationIcon(app.packageName) }.getOrNull()
            ?: return null
        val sizePx = 128
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        cached = bitmap
        return bitmap
    }
}
