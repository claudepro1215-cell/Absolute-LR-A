package dev.absolutelr.system

import android.app.Application
import android.content.Context
import dev.absolutelr.system.data.Prefs
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.phone.Media
import dev.absolutelr.system.phone.Modes
import dev.absolutelr.system.phone.Notices
import dev.absolutelr.system.phone.Phone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var prefs: Prefs; private set
    lateinit var phone: Phone; private set
    lateinit var media: Media; private set
    lateinit var notices: Notices; private set

    override fun onCreate() {
        super.onCreate()
        val saved = getSharedPreferences("panel", MODE_PRIVATE)
        prefs = Prefs(saved)
        Link.init(this)
        phone = Phone(this, scope, Modes(this, saved))
        media = Media(this)
        notices = Notices(this, scope)
    }

    companion object { fun get(c: Context) = c.applicationContext as App }
}
