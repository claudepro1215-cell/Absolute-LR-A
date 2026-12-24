package com.miui.powercenter.powersaver

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.miui.powercenter.Fake

/** The door that only the system and root may open. */
class PowerSaverProvider : ContentProvider() {
    override fun onCreate() = true
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val c = context!!
        Log.i(Fake.TAG, "provider: $method ${extras?.keySet()?.joinToString { "$it=${extras.get(it)}" }}")
        when (method) {
            "changePowerMode" -> Fake.put(c, Fake.SAVE, extras!!.getBoolean(Fake.SAVE))
            "changePerformanceMode" -> Fake.put(c, Fake.FAST, extras!!.getBoolean(Fake.FAST))
        }
        return Bundle()
    }
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(u: Uri) = null
    override fun insert(u: Uri, v: ContentValues?) = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}

/** The original button: touching it turns the mode around. */
class PerformanceModeTileService : TileService() {
    private fun show() { qsTile?.apply { state = if (Fake.get(this@PerformanceModeTileService, Fake.FAST)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() } }
    override fun onStartListening() = show()
    override fun onClick() { Log.i(Fake.TAG, "original button"); Fake.put(this, Fake.FAST, !Fake.get(this, Fake.FAST)); show() }
}
