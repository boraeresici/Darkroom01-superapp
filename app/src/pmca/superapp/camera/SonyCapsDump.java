package pmca.superapp.camera;

import android.hardware.Camera;

import com.sony.scalar.hardware.CameraEx;

import pmca.superapp.core.CapsFormat;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Read-only probe of the Sony API on the open camera, after pmca-timelapse CapsDumpActivity.dumpValues
 * (MIT, see app/licenses/pmca-timelapse.txt), reusing our already open CameraEx instead of opening
 * one. Calls only no-argument get* / is* methods: never set*, setParameters or anything with
 * arguments. Every call catches Throwable, and its name reaches the card before the call.
 */
final class SonyCapsDump {
    private SonyCapsDump() {}

    private static final String CAMERA_EX = "com.sony.scalar.hardware.CameraEx";
    private static final String SCALAR_INPUT = "com.sony.scalar.sysutil.ScalarInput";
    private static final String[] PROBED_CLASSES = {
            CAMERA_EX,
            CAMERA_EX + "$ParametersModifier",
            CAMERA_EX + "$AutoPictureReviewControl",
            CAMERA_EX + "$ShutterListener",
            CAMERA_EX + "$ProgramLineRangeOverListener",
            CAMERA_EX + "$FocusDriveListener",
            "com.sony.scalar.hardware.CameraSequence",
            "com.sony.scalar.hardware.DeviceBuffer",
            "com.sony.scalar.hardware.avio.DisplayManager",
            SCALAR_INPUT,
            "com.sony.scalar.sysutil.TimeUtil",
            "com.sony.scalar.sysutil.didep.Gpelibrary",
    };
    private static final String[] CONSTANT_CLASSES = {CAMERA_EX, CAMERA_EX + "$ParametersModifier"};
    private static final String[] CAMERA_EX_GETTERS = {"hasSupportedParameters", "getInhibitionInfo", "getLensInfo"};

    static void dump(CameraEx cam, CameraBackend.DumpOut out) {
        section(out, "Classes");
        Map<String, Class<?>> classes = new TreeMap<String, Class<?>>();
        for (String name : PROBED_CLASSES) {
            try {
                classes.put(name, Class.forName(name, false, SonyCapsDump.class.getClassLoader()));
                out.line("present  " + name);
            } catch (Throwable t) {
                out.line("ABSENT   " + name + " (" + CapsFormat.failure(t) + ")");
            }
        }
        out.sync();

        section(out, "Values CameraEx");
        for (String name : CAMERA_EX_GETTERS) byName(out, cam, name);
        out.sync();

        Camera.Parameters params = null;
        out.begin("getNormalCamera().getParameters()");
        try {
            params = cam.getNormalCamera().getParameters();
            out.end(" = ok");
        } catch (Throwable t) {
            out.end(" !! " + CapsFormat.failure(t));
        }
        if (params != null) {
            section(out, "Values CameraEx$ParametersModifier");
            Object pm = null;
            try { pm = cam.createParametersModifier(params); } catch (Throwable t) { out.line("createParametersModifier !! " + CapsFormat.failure(t)); }
            if (pm != null) getters(out, pm);
            out.sync();
            section(out, "Values Camera$Parameters");
            getters(out, params);
            out.sync();
            section(out, "Camera$Parameters.flatten()");
            flatten(out, params);
            out.sync();
        }

        section(out, "CameraEx.getSupportedParameters().flatten()");
        out.begin("getSupportedParameters");
        try {
            Object sup = cam.getClass().getMethod("getSupportedParameters").invoke(cam);
            out.end(sup instanceof Camera.Parameters ? " = ok" : " = " + CapsFormat.value(sup));
            if (sup instanceof Camera.Parameters) flatten(out, (Camera.Parameters) sup);
        } catch (Throwable t) {
            out.end(" !! " + CapsFormat.failure(t));
        }
        out.sync();

        Class<?> si = classes.get(SCALAR_INPUT);
        if (si != null) {
            try {
                Map<Integer, String> keys = CapsFormat.constantNames(si, "ISV_");
                section(out, "ScalarInput ISV_* constants (" + keys.size() + ")");
                for (Map.Entry<Integer, String> e : keys.entrySet()) out.line(e.getKey() + " " + e.getValue());
            } catch (Throwable t) {
                out.line("ScalarInput constants !! " + CapsFormat.failure(t));
            }
            out.sync();
        }

        for (Map.Entry<String, Class<?>> e : classes.entrySet()) {
            try {
                List<Method> methods = CapsFormat.methods(e.getValue());
                section(out, "Methods " + e.getKey() + " (" + methods.size() + ")");
                for (Method m : methods) out.line(CapsFormat.signature(m));
            } catch (Throwable t) {
                out.line("Methods " + e.getKey() + " !! " + CapsFormat.failure(t));
            }
        }
        out.sync();

        for (String name : CONSTANT_CLASSES) {
            Class<?> c = classes.get(name);
            if (c == null) continue;
            section(out, "Constants " + name);
            try {
                for (String l : CapsFormat.constants(c)) out.line(l);
            } catch (Throwable t) {
                out.line("constants !! " + CapsFormat.failure(t));
            }
            out.sync();
        }
        TreeSet<String> nested = new TreeSet<String>();
        try {
            Class<?> cx = classes.get(CAMERA_EX);
            if (cx != null) for (Class<?> c : cx.getClasses()) nested.add((c.isInterface() ? "interface " : "class ") + c.getName());
        } catch (Throwable ignored) {}
        section(out, "CameraEx nested classes (" + nested.size() + ")");
        for (String n : nested) out.line(n);
        out.sync();
    }

    private static void section(CameraBackend.DumpOut out, String title) {
        out.line("");
        out.line("== " + title);
    }

    private static void byName(CameraBackend.DumpOut out, Object target, String name) {
        Method m;
        try {
            m = target.getClass().getMethod(name);
        } catch (Throwable t) {
            out.line(name + " !! " + CapsFormat.failure(t));
            return;
        }
        out.begin(name);
        out.end(CapsFormat.result(target, m));
    }

    private static void getters(CameraBackend.DumpOut out, Object target) {
        List<Method> list;
        try {
            list = CapsFormat.getters(target.getClass());
        } catch (Throwable t) {
            out.line("getters !! " + CapsFormat.failure(t));
            return;
        }
        for (Method m : list) {
            out.begin(m.getName());
            out.end(CapsFormat.result(target, m));
        }
    }

    private static void flatten(CameraBackend.DumpOut out, Camera.Parameters p) {
        try {
            List<String> lines = CapsFormat.sortedLines(p.flatten());
            out.line(lines.size() + " keys");
            for (String l : lines) out.line(l);
        } catch (Throwable t) {
            out.line("flatten !! " + CapsFormat.failure(t));
        }
    }
}
