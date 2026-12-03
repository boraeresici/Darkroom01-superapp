// Adapted from nathanrcast/pmca-timelapse @ 30bbb55, test/java/io/github/nathanrcast/timelapse/core/ShotLogCsvTest.java
// MIT: (c) 2017 Jonas Juffinger, (c) 2023 Frosbe, (c) 2026 nathanrcast and TimeLapse+ contributors.
// Full license: app/licenses/pmca-timelapse.txt. Changed: package; settingsJson and Scheduler-decision tests removed. Runs on test/src/org/junit (shim).
package pmca.superapp.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class ShotLogCsvTest {
    @Test
    public void columnHeaderIsStable() {
        assertEquals("run_id,slot,scheduled_ms,actual_ms,capture_done_ms,result,skip_reason,ss,iso,ev,"
                + "bracket_idx,battery_pct,free_mb", ShotLogCsv.columnHeader());
    }

    @Test
    public void escapeQuotesOnlyWhenNeeded() {
        assertEquals("plain", ShotLogCsv.escape("plain"));
        assertEquals("", ShotLogCsv.escape(null));
        assertEquals("\"a,b\"", ShotLogCsv.escape("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", ShotLogCsv.escape("say \"hi\""));
        assertEquals("\"a\nb\"", ShotLogCsv.escape("a\nb"));
        assertEquals("\"a\rb\"", ShotLogCsv.escape("a\rb"));
    }

    @Test
    public void rowKeepsColumnOrderAndEmptiesMissingFields() {
        ShotRecord fire = new ShotRecord("20260101-120000", 3, 30000, 30012, ShotRecord.NONE,
                ShotRecord.Result.FIRE, null, "1/250", "400", "-0.33", 0, 87, 12000);
        assertEquals("20260101-120000,3,30000,30012,,FIRE,,1/250,400,-0.33,0,87,12000", ShotLogCsv.row(fire));
        ShotRecord skip = new ShotRecord("r", 4, 40000, ShotRecord.NONE, ShotRecord.NONE, ShotRecord.Result.SKIP,
                "BUSY", null, null, null, ShotRecord.NONE, ShotRecord.NONE, ShotRecord.NONE);
        assertEquals("r,4,40000,,,SKIP,BUSY,,,,,,", ShotLogCsv.row(skip));
    }

    @Test
    public void rowEscapesTextFields() {
        ShotRecord r = new ShotRecord("a,b", 0, 0, 0, ShotRecord.NONE, ShotRecord.Result.FIRE, null, "1\"2", "", "",
                0, 0, 0);
        assertEquals("\"a,b\",0,0,0,,FIRE,,\"1\"\"2\",,,0,0,0", ShotLogCsv.row(r));
    }

    @Test
    public void withEnvironmentOnlyChangesBatteryAndFreeSpace() {
        ShotRecord r = new ShotRecord("r", 1, 2, 3, ShotRecord.NONE, ShotRecord.Result.FIRE, null, "1/60", "100", "",
                0, ShotRecord.NONE, ShotRecord.NONE);
        assertEquals("r,1,2,3,,FIRE,,1/60,100,,0,55,900", ShotLogCsv.row(r.withEnvironment(55, 900)));
    }

    @Test
    public void runHeaderIsCommentLinesOnOneLineEach() {
        WallTime wall = new WallTime(1761899041000L, -6 * 3600000, WallTime.SOURCE_CAMERA);
        String h = ShotLogCsv.runHeader("run1", "ILCE-6500", "fw\n1.0", "4.1.2/16", "1.4.0 (5)", wall,
                1000000L, "{\"a\":1}", "on");
        assertEquals("# run_id=run1\n# model=ILCE-6500\n# firmware=fw 1.0\n# android=4.1.2/16\n"
                + "# app_version=1.4.0 (5)\n# clock=camera\n# utc_offset_min=-360\n"
                + "# uptime_to_wall_ms=1761898041000\n# settings={\"a\":1}\n# lenr=on\n", h);
        for (String line : h.split("\n"))
            assertTrue(line.startsWith("# "));
    }

    @Test
    public void runHeaderNamesTheSystemClockWhenTheCameraOneFailed() {
        WallTime wall = new WallTime(5000L, 0, WallTime.SOURCE_SYSTEM);
        String h = ShotLogCsv.runHeader("r", "m", "f", "2.3.7/10", "v", wall, 1000L, "{}", "off");
        assertTrue(h, h.contains("# clock=system\n"));
        assertTrue(h, h.contains("# uptime_to_wall_ms=4000\n"));
    }
}
