package pmca.superapp.test;

import org.junit.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Runs the @Test methods of the classes named on the command line, a fresh instance per method as
 * JUnit 4 does. For tests ported from MIT reference repos (see org.junit shim).
 */
public final class JUnitRunner {
    public static void main(String[] classes) throws Exception {
        int n = 0, fail = 0;
        for (String name : classes) {
            Class<?> c = Class.forName(name);
            for (Method m : c.getDeclaredMethods()) {
                if (!m.isAnnotationPresent(Test.class) || Modifier.isStatic(m.getModifiers())) continue;
                n++;
                java.lang.reflect.Constructor<?> k = c.getDeclaredConstructor();
                k.setAccessible(true);
                m.setAccessible(true);
                try {
                    m.invoke(k.newInstance());
                    System.out.println("  ok   " + c.getSimpleName() + "." + m.getName());
                } catch (InvocationTargetException e) {
                    fail++;
                    System.out.println("  FAIL " + c.getSimpleName() + "." + m.getName() + ": " + e.getCause());
                }
            }
        }
        System.out.println(n + " tests, " + fail + " failed");
        System.exit(fail == 0 && n > 0 ? 0 : 1);
    }
}
