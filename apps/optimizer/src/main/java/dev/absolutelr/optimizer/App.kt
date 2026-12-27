package dev.absolutelr.optimizer

import android.app.Application
import android.content.Context
import android.os.Build
import dev.absolutelr.capabilities.Handset
import dev.absolutelr.capabilities.PhoneGrants
import dev.absolutelr.capabilities.Proofs
import dev.absolutelr.design.space.HoleArt
import dev.absolutelr.engine.Engine
import dev.absolutelr.engine.phone.Catalogue
import dev.absolutelr.engine.phone.Doorman
import dev.absolutelr.engine.phone.Watcher
import dev.absolutelr.optimizer.phone.Battery
import dev.absolutelr.optimizer.phone.Frames
import dev.absolutelr.settingsdata.FileDisk
import dev.absolutelr.settingsdata.Journal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Puts the pieces together. There is no service, no alarm and no job: with the app out of sight, nothing of it runs. */
class App : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var grants: PhoneGrants; private set
    lateinit var doorman: Doorman; private set
    lateinit var engine: Engine; private set
    lateinit var watcher: Watcher; private set
    lateinit var battery: Battery; private set
    val frames = Frames()

    private val _handset = MutableStateFlow(Handset.quick())
    val handset: StateFlow<Handset> = _handset
    private val _art = MutableStateFlow<HoleArt?>(null)
    /** Null for the first moments, while it is worked out, and on a phone that cannot draw it. */
    val art: StateFlow<HoleArt?> = _art

    override fun onCreate() {
        super.onCreate()
        scope.launch(Dispatchers.Default) { _art.value = HoleArt.make() }
        grants = PhoneGrants(this)
        doorman = Doorman(this)
        val seen by lazy { getSharedPreferences("phone", MODE_PRIVATE) }
        engine = Engine(
            items = Catalogue(this).items, grants = grants,
            proofs = Proofs(Build.FINGERPRINT, { seen.getString("proofs", null) }, { seen.edit().putString("proofs", it).apply() }),
            journal = Journal(FileDisk(File(filesDir, "historial"))),
            scope = scope, work = Dispatchers.IO.limitedParallelism(4), find = doorman::find,
        )
        watcher = Watcher(this, engine)
        battery = Battery(this, scope)
        engine.refresh()
        scope.launch(Dispatchers.IO) { _handset.value = Handset.full() }
    }

    companion object { fun get(c: Context) = c.applicationContext as App }
}
