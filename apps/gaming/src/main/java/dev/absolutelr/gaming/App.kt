package dev.absolutelr.gaming

import android.app.Application
import android.content.Context
import dev.absolutelr.gaming.ai.Vault
import dev.absolutelr.gaming.data.Store
import dev.absolutelr.gaming.lab.Lab
import dev.absolutelr.gaming.library.Library
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.profile.Engine
import dev.absolutelr.gaming.session.SessionService
import dev.absolutelr.gaming.session.SessionStore
import dev.absolutelr.gaming.system.Access
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** The pieces that live as long as the process. Each one is created when it is first used. */
class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val store by lazy { Store(this) }
    val library by lazy { Library(this, store) }
    val sessions by lazy { SessionStore(filesDir) }
    val engine by lazy { Engine(this) }
    /** What LR AI has learned. */ val vault by lazy { Vault(filesDir) }
    val access by lazy { Access(this) }
    val lab by lazy { Lab(this, scope) }

    override fun onCreate() {
        super.onCreate()
        if (getProcessName() != packageName) return
        Link.init(this)
        // a session that ended badly: put back whatever it left changed
        scope.launch { if (SessionService.live.value == null && engine.pending) engine.restore(null) }
    }

    companion object { fun get(c: Context) = c.applicationContext as App }
}
