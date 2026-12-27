package dev.absolutelr.link

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrdersTest {
    private fun yes(o: String) = assertTrue(o, Orders.accepts(o.split(' ')))
    private fun no(o: String) = assertFalse(o, Orders.accepts(o.split(' ')))

    @Test fun whatLrNeeds() {
        yes("settings put global window_animation_scale 0.5"); yes("settings delete global disable_window_blurs"); yes("settings put secure miui_refresh_rate 120"); yes("settings put system POWER_PERFORMANCE_MODE_OPEN 1")
        yes("cmd appops set --user 0 com.foo.bar RUN_ANY_IN_BACKGROUND ignore"); yes("cmd appops set --user 0 com.foo.bar 10008 ignore"); yes("cmd appops query-op 10008 ignore")
        yes("cmd deviceidle whitelist +com.foo.bar"); yes("cmd deviceidle whitelist"); yes("cmd power set-mode 1"); yes("cmd wifi set-scan-always-available disabled"); no("cmd wifi set-wifi-enabled disabled"); yes("cmd package compile -m speed-profile com.foo.bar"); yes("cmd package compile --reset com.foo.bar")
        yes("am kill --user 0 com.foo.bar"); yes("am force-stop --user 0 com.foo.bar"); yes("am compact full 1234"); yes("am get-standby-bucket"); yes("am start -W -S -n com.foo.bar/.Main\$Alias")
        yes("pm disable-user --user 0 com.foo.bar"); yes("pm enable --user 0 com.foo.bar"); yes("pm grant dev.absolutelr.optimizer android.permission.DUMP"); yes("pm grant dev.absolutelr.optimizer.prueba android.permission.WRITE_SECURE_SETTINGS"); yes("pm trim-caches 999G")
        yes("dumpsys activity exit-info"); yes("dumpsys -t 20 meminfo -c"); yes("dumpsys gfxinfo com.foo.bar reset"); yes("dumpsys batterystats --usage"); yes("getprop")
        yes("cmd appops set dev.absolutelr.optimizer GET_USAGE_STATS allow")
        yes("am start --activity-reorder-to-front -n dev.absolutelr.optimizer.prueba/dev.absolutelr.optimizer.MainActivity"); no("am start --activity-reorder-to-front -n com.foo.bar/com.foo.bar.Main"); no("am start --activity-reorder-to-front -n dev.absolutelr.optimizer/.work.Boot")
    }

    @Test fun nothingElse() {
        no("sh -c id"); no("rm -rf /sdcard"); no("settings put global adb_enabled 0"); no("settings put secure enabled_accessibility_services x"); no("settings put global window_animation_scale 0.5;id"); no("settings put global window_animation_scale"); no("settings list global")
        no("pm uninstall com.foo.bar"); no("pm clear com.foo.bar"); no("pm grant com.foo.bar android.permission.DUMP"); no("pm grant dev.absolutelr.optimizer android.permission.READ_SMS"); no("am start -n com.foo.bar/.Main"); no("am broadcast -a x")
        no("cmd thermalservice override-status 0"); no("cmd appops set --user 0 com.foo.bar CAMERA allow"); no("cmd package compile -m speed-profile -a"); no("dumpsys activity"); no("dumpsys notification"); no("dumpsys gfxinfo com.foo.bar reset x"); no("am compact full 1"); no("")
        no("cmd appops set com.foo.bar GET_USAGE_STATS allow"); no("input tap 1 1"); no("pm trim-caches 999G internal")
    }

    @Test fun whatThePhoneIsMadeOf_isNotTouched() {
        for (p in listOf("android", "com.android.systemui", "com.android.phone", "com.miui.securitycenter", "com.google.android.gms", "com.android.providers.contacts", "com.qualcomm.qti.foo", "com.miui.home", "nodots")) {
            no("am kill --user 0 $p"); no("am force-stop --user 0 $p"); no("pm disable-user --user 0 $p"); no("cmd appops set --user 0 $p RUN_ANY_IN_BACKGROUND ignore"); assertTrue(p, Orders.vital(p))
        }
        yes("pm enable --user 0 com.miui.securitycenter"); yes("cmd appops set --user 0 com.google.android.gms RUN_ANY_IN_BACKGROUND allow") // leaving something as it should be is always possible
        assertFalse(Orders.vital("com.whatsapp"))
    }

    @Test fun files() { assertTrue(Orders.reads("/proc/stat")); assertTrue(Orders.reads("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")); assertFalse(Orders.reads("/proc/1/environ")); assertFalse(Orders.reads("/sys/class/kgsl/kgsl-3d0/../../x")); assertFalse(Orders.reads("/data/system/packages.xml")) }
}
