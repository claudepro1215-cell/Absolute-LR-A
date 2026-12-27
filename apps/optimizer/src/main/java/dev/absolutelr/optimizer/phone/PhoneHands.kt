package dev.absolutelr.optimizer.phone

import android.content.Context
import android.os.Build
import android.provider.Settings
import dev.absolutelr.engine.Refused
import dev.absolutelr.engine.phone.Hands
import dev.absolutelr.link.Link

/** Writes what Android reserves: LR by itself, if it was given that permission once, and the bridge for the rest. */
class PhoneHands(context: Context, private val secure: () -> Boolean) : Hands {
    private val r = context.applicationContext.contentResolver
    private val xiaomi = Build.MANUFACTURER.equals("Xiaomi", true)

    override fun put(table: Hands.Table, key: String, value: String?) {
        // what each maker keeps in «system» is closed to every app, whatever permission it has: that one is only for the bridge
        if (table != Hands.Table.SYSTEM && secure()) {
            if (if (table == Hands.Table.GLOBAL) Settings.Global.putString(r, key, value) else Settings.Secure.putString(r, key, value)) return
        }
        val t = table.name.lowercase()
        if (value == null) run("settings", "delete", t, key) else run("settings", "put", t, key, value)
    }

    override fun run(vararg order: String) {
        val said = Link.run(*order)
        if (said.denied) throw if (xiaomi) Refused("HyperOS no lo dejó. En Opciones de desarrollador, activá «Depuración USB (ajustes de seguridad)» y probá de nuevo.") else SecurityException(said.text)
        if (!said.ok) throw IllegalStateException(said.text.ifEmpty { "sin respuesta" })
    }
}
