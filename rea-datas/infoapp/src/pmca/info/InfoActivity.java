package pmca.info;

import android.app.Activity;
import android.hardware.Camera;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;

import com.sony.scalar.hardware.CameraEx;
import com.sony.scalar.sysutil.ScalarInput;
import com.sony.scalar.sysutil.ScalarProperties;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/**
 * READ-ONLY probe for the a6000/a6500 teardown (step 3).
 * Never calls setParameters / ScalarProperties.set* / any Settings setter.
 * Output: on screen + PMCAINFO.TXT in the root of the memory card + logcat tag "PMCAINFO".
 */
public class InfoActivity extends Activity {
    private final StringBuilder out = new StringBuilder();

    private void p(String s) { out.append(s).append('\n'); Log.i("PMCAINFO", s); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { probe(); } catch (Throwable t) { p("FATAL " + t); }
        try {
            File f = new File(Environment.getExternalStorageDirectory(), "PMCAINFO.TXT");
            FileOutputStream fo = new FileOutputStream(f);
            fo.write(out.toString().getBytes("UTF-8"));
            fo.close();
            p("written: " + f);
        } catch (Throwable t) { p("file write failed: " + t); }
        TextView tv = new TextView(this);
        tv.setTextSize(10);
        tv.setText(out);
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        setContentView(sv);
    }

    private void probe() {
        p("== build");
        p("SDK_INT=" + Build.VERSION.SDK_INT + " RELEASE=" + Build.VERSION.RELEASE + " MODEL=" + Build.MODEL);
        try { p("firmware=" + ScalarProperties.getFirmwareVersion()); } catch (Throwable t) { p("firmware ERR " + t); }

        p("== ScalarProperties (string keys)");
        for (Field f : ScalarProperties.class.getFields()) {
            if (!f.getName().startsWith("PROP_") || f.getType() != String.class) continue;
            try {
                String key = (String) f.get(null);
                String s = ScalarProperties.getString(key, "<null>");
                int i = ScalarProperties.getInt(key, Integer.MIN_VALUE);
                p(key + " = str:" + s + " int:" + (i == Integer.MIN_VALUE ? "-" : String.valueOf(i)));
            } catch (Throwable t) { p(f.getName() + " ERR " + t); }
        }

        p("== ScalarInput key codes");
        for (Field f : ScalarInput.class.getFields()) {
            if (!f.getName().startsWith("ISV_KEY_")) continue;
            try { p(f.getName() + "=" + f.getInt(null)); } catch (Throwable t) { /* ignore */ }
        }

        p("== CameraEx supported values (read-only)");
        CameraEx cam = null;
        try {
            cam = CameraEx.open(0, null);
            Camera.Parameters params = cam.getNormalCamera().getParameters();
            CameraEx.ParametersModifier pm = cam.createParametersModifier(params);
            Method[] ms = pm.getClass().getMethods();
            Arrays.sort(ms, new java.util.Comparator<Method>() {
                public int compare(Method a, Method b) { return a.getName().compareTo(b.getName()); }
            });
            for (Method m : ms) {
                String n = m.getName();
                boolean getter = n.startsWith("getSupported") || n.startsWith("isSupported")
                        || n.startsWith("getMax") || n.startsWith("getMin") || n.startsWith("getNumOf");
                if (!getter || m.getParameterTypes().length != 0 || Modifier.isStatic(m.getModifiers())) continue;
                try { p(n + " = " + m.invoke(pm)); } catch (Throwable t) { p(n + " ERR " + rootCause(t)); }
            }
            p("== raw Camera.Parameters.flatten()");
            p(params.flatten());
        } catch (Throwable t) {
            p("camera ERR " + rootCause(t));
        } finally {
            if (cam != null) try { cam.release(); } catch (Throwable t) { p("release ERR " + t); }
        }
    }

    private static String rootCause(Throwable t) {
        while (t.getCause() != null) t = t.getCause();
        return String.valueOf(t);
    }
}
