package dev.absolutelr.sysinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class ParsersTest {

    @Test fun cpuList_range() = assertEquals(listOf(0, 1, 2, 3), Parsers.parseCpuList("0-3"))

    @Test fun cpuList_spaces() = assertEquals(listOf(4, 5, 6), Parsers.parseCpuList("4 5 6\n"))

    @Test fun cpuList_mixed() = assertEquals(listOf(0, 1, 2, 7), Parsers.parseCpuList("0-2,7"))

    @Test fun cpuList_garbage() = assertEquals(emptyList<Int>(), Parsers.parseCpuList("x-y, ,"))

    @Test fun meminfo() {
        val m = Parsers.parseMeminfo(
            """
            MemTotal:        7654321 kB
            MemAvailable:    3000000 kB
            SwapTotal:       4194300 kB
            SwapFree:        4000000 kB
            Bogus line
            """.trimIndent(),
        )
        assertEquals(7654321L, m["MemTotal"])
        assertEquals(4194300L, m["SwapTotal"])
        assertNull(m["Bogus line"])
    }

    @Test fun zoneTemp_milli() = assertEquals(41.3f, Parsers.parseZoneTempC("41300")!!, 0.001f)

    @Test fun zoneTemp_celsius() = assertEquals(38f, Parsers.parseZoneTempC("38")!!, 0.001f)

    @Test fun zoneTemp_bad() = assertNull(Parsers.parseZoneTempC("n/a"))

    @Test fun khz() = assertEquals(3187, Parsers.khzToMhz(3_187_200L))

    @Test fun bytes() {
        assertEquals("512 B", Parsers.formatBytes(512, Locale.ROOT))
        assertEquals("1.5 KB", Parsers.formatBytes(1536, Locale.ROOT))
        assertEquals("238 GB", Parsers.formatBytes(238L * 1024 * 1024 * 1024, Locale.ROOT))
    }
}
