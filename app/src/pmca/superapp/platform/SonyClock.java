package pmca.superapp.platform;

import com.sony.scalar.sysutil.PlainCalendar;
import com.sony.scalar.sysutil.PlainTimeZone;
import com.sony.scalar.sysutil.TimeUtil;

import pmca.superapp.core.WallClock;
import pmca.superapp.core.WallTime;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.TimeZone;

/**
 * The camera RTC. On the bodies System.currentTimeMillis() counts from boot, so this is the only
 * real wall time. Same reading as OpenMemories-Framework DateTime.CameraDateTime (MIT, © 2016 ma1co):
 * TimeUtil's calendar is UTC, the zone gives the offset (gmtDiff + summerTimeDiff, minutes).
 * Loaded only on a Sony body (Platform.wallClock), so phones never touch com.sony.*.
 */
final class SonyClock implements WallClock {
    public WallTime now() {
        PlainCalendar c = TimeUtil.getCurrentCalendar();
        PlainTimeZone tz = TimeUtil.getCurrentTimeZone();
        if (c == null || tz == null) return null;
        Calendar utc = new GregorianCalendar(TimeZone.getTimeZone("GMT"));
        utc.clear();
        utc.set(c.year, c.month - 1, c.day, c.hour, c.minute, c.second);
        int offsetMs = (tz.gmtDiff + tz.summerTimeDiff) * 60000;
        return new WallTime(utc.getTimeInMillis(), offsetMs, WallTime.SOURCE_CAMERA);
    }
}
