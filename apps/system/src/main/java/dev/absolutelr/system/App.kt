package dev.absolutelr.system

import android.app.Application
import android.content.Context
import dev.absolutelr.system.data.Prefs
import dev.absolutelr.system.link.Link
import dev.absolutelr.system.panel.Diary
import dev.absolutelr.system.phone.Island
import dev.absolutelr.system.phone.Lock
import dev.absolutelr.system.phone.Media
import dev.absolutelr.system.phone.Modes
import dev.absolutelr.system.phone.Notices
import dev.absolutelr.system.phone.Phone
import dev.absolutelr.system.phone.Recorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var diary: Diary; private set
    lateinit var prefs: Prefs; private set
    lateinit var phone: Phone; private set
    lateinit var media: Media; private set
    lateinit var notices: Notices; private set
    lateinit var island: Island; private set
    lateinit var lock: Lock; private set

    override fun onCreate() {
        super.onCreate()
        // apart from the look of the panel: this is only about the service
        diary = Diary(this, getSharedPreferences("service", MODE_PRIVATE)).apply { begin() }
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> try { diary.fault("se cerró la app (${t.name})", e, now = true) } catch (_: Throwable) { }; before?.uncaughtException(t, e) }
        scope.launch(Dispatchers.IO) { diary.learn() }
        val saved = getSharedPreferences("panel", MODE_PRIVATE)
        prefs = Prefs(saved)
        Link.init(this)
        phone = Phone(this, scope, Modes(this, saved), Recorder(this, saved))
        media = Media(this)
        lock = Lock(this, scope)
        notices = Notices(this, scope, prefs, lock)
        island = Island(this, scope)
    }

    companion object { fun get(c: Context) = c.applicationContext as App }
}
