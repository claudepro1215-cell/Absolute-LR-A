package dev.absolutelr.gaming.ui

import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

fun number(v: Float?, decimals: Int = 0): String = if (v == null || !v.isFinite()) "—" else if (decimals == 0) v.roundToInt().toString() else String.format(Locale.getDefault(), "%.${decimals}f", v)

fun gb(bytes: Long): String = String.format(Locale.getDefault(), "%.1f GB", bytes / 1_073_741_824.0)

/** 2 h 14 min, 45 min, 50 s */
fun span(seconds: Long): String = when {
    seconds >= 3600 -> "${seconds / 3600} h" + (if (seconds / 60 % 60 > 0) " ${seconds / 60 % 60} min" else "")
    seconds >= 60 -> "${seconds / 60} min"
    else -> "$seconds s"
}

fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
    val m = (now - at) / 60_000
    return when { m < 2 -> "recién"; m < 60 -> "hace $m min"; m < 24 * 60 -> "hace ${m / 60} h"; m < 48 * 60 -> "ayer"; m < 30L * 1440 -> "hace ${m / 1440} días"; else -> "hace más de un mes" }
}

fun day(at: Long, now: Long = System.currentTimeMillis()): String {
    fun mid(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    val hour = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
    return when (((mid(now) - mid(at)) / 86_400_000.0).roundToInt()) { 0 -> "Hoy, $hour"; 1 -> "Ayer, $hour"; else -> SimpleDateFormat("d MMM", Locale("es")).format(Date(at)) + ", $hour" }
}
