package dev.absolutelr.gaming

import android.app.Application
import android.content.Context
import dev.absolutelr.gaming.ai.Vault
import dev.absolutelr.gaming.data.Store
import dev.absolutelr.gaming.lab.Lab
import dev.absolutelr.gaming.library.Library
import dev.absolutelr.gaming.data.Reach
import dev.absolutelr.gaming.link.Link
import dev.absolutelr.gaming.link.LinkState
import dev.absolutelr.gaming.memory.Keeper
import dev.absolutelr.gaming.profile.Engine
import dev.absolutelr.gaming.session.SessionService
import dev.absolutelr.gaming.session.SessionStore
import dev.absolutelr.gaming.system.Access
import dev.absolutelr.gaming.vivid.Vivid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The pieces that live as long as the process. Each one is created when it is first used. */
class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val store by lazy { Store(this) }
    val library by lazy { Library(this, store) }
    val sessions by lazy { SessionStore(filesDir) }
    /** The other apps: who may be closed and who may not. */ val keeper by lazy { Keeper(this, store.keep) }
    val vivid by lazy { Vivid(this) }
    val engine by lazy { Engine(this, keeper, vivid) }
    /** What LR AI has learned. */ val vault by lazy { Vault(filesDir) }
    val access by lazy { Access(this) }
    val lab by lazy { Lab(this, scope) }

    override fun onCreate() {
        super.onCreate()
        if (getProcessName() != packageName) return
        Link.init(this)
        // a session that ended badly: put back whatever it left changed
        scope.launch { engine.heal() }
        // colours that are always wanted: the compositor forgets them when the phone restarts, and the link comes later. The same for what was left to put back
        scope.launch {
            Link.state.first { it == LinkState.READY || it == LinkState.CONNECTED }
            engine.heal()
            val v = store.settings.value.vivid
            if (v.on && v.reach == Reach.ALWAYS || vivid.touched && SessionService.live.value == null) { Link.hold("vivid"); try { vivid.settle(v, v.on && v.reach == Reach.ALWAYS) } finally { Link.drop("vivid") } }
        }
        if (store.settings.value.detect) SessionService.watch(this, true)
    }

    companion object { fun get(c: Context) = c.applicationContext as App }
}
