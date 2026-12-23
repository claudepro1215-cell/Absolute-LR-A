package dev.absolutelr.system

import android.app.Application
import android.content.Context
import dev.absolutelr.system.data.Prefs
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.phone.Media
import dev.absolutelr.system.phone.Phone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var prefs: Prefs; private set
    lateinit var phone: Phone; private set
    lateinit var media: Media; private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(getSharedPreferences("panel", MODE_PRIVATE))
        Link.init(this)
        phone = Phone(this, scope)
        media = Media(this)
    }

    companion object { fun get(c: Context) = c.applicationContext as App }
}
