package pmca.superapp.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import pmca.superapp.core.Recipe;

/**
 * Stand-in for the live view when running with FakeBackend. Draws a synthetic scene and tints it
 * with a rough approximation of the recipe (style saturation, contrast, mono/sepia, EV, A-B / G-M shift,
 * toy-camera vignette; colour depth is not shown), so
 * recipe changes are visible on a laptop. It is not a colour-accurate simulation of the camera.
 */
public final class FakePreviewView extends View {
    private Recipe recipe = new Recipe();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public FakePreviewView(Context c) { super(c); }

    public void setRecipe(Recipe r) {
        recipe = r == null ? new Recipe() : r;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setColorFilter(new ColorMatrixColorFilter(matrix()));
        p.setShader(new LinearGradient(0, 0, 0, h * 0.6f, 0xFF4A90D9, 0xFFF3D6A4, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.6f, p);
        p.setShader(new LinearGradient(0, h * 0.6f, 0, h, 0xFF3F7F3A, 0xFF1E3A1C, Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.6f, w, h, p);
        p.setShader(null);
        p.setColor(0xFFFFE08A);
        c.drawCircle(w * 0.78f, h * 0.22f, h * 0.08f, p);
        p.setColor(0xFFC0392B);
        c.drawRect(w * 0.18f, h * 0.42f, w * 0.34f, h * 0.72f, p);
        p.setColor(0xFFE8C39E);
        c.drawCircle(w * 0.5f, h * 0.5f, h * 0.11f, p);
        p.setColor(0xFF2C3E50);
        c.drawRect(w * 0.44f, h * 0.6f, w * 0.56f, h * 0.9f, p);
        p.setColorFilter(null);
        if ("toy-camera".equals(recipe.pictureEffect)) {
            // the toy-camera effect's dark corners, roughly
            p.setShader(new RadialGradient(w / 2f, h / 2f, (float) Math.hypot(w, h) / 2f,
                    new int[]{0x00000000, 0x00000000, 0xB0000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
        }
        p.setColor(0x80FFFFFF);
        p.setTextSize(h / 26f);
        c.drawText("FAKE PREVIEW", w * 0.02f, h * 0.97f, p);
    }

    private ColorMatrix matrix() {
        ColorMatrix m = new ColorMatrix();
        String mode = recipe.colorMode == null ? "standard" : recipe.colorMode;
        float sat = 1f + 0.18f * nz(recipe.saturation);
        if ("vivid".equals(mode)) sat *= 1.35f;
        if ("neutral".equals(mode) || "light".equals(mode)) sat *= 0.8f;
        if ("landscape".equals(mode)) sat *= 1.2f;
        if ("portrait".equals(mode)) sat *= 0.95f;
        boolean mono = "mono".equals(mode) || "sepia".equals(mode)
                || "rough-mono".equals(recipe.pictureEffect) || "richtone-mono".equals(recipe.pictureEffect);
        m.setSaturation(mono ? 0f : Math.max(0f, sat));

        float k = 1f + 0.12f * nz(recipe.contrast);
        float t = 128f * (1f - k);
        ColorMatrix con = new ColorMatrix(new float[]{
                k, 0, 0, 0, t,
                0, k, 0, 0, t,
                0, 0, k, 0, t,
                0, 0, 0, 1, 0});
        m.postConcat(con);

        // Exposure compensation (index units, ~1/3 EV): rough brightness offset.
        Integer ev = recipe.extraInt(pmca.superapp.core.RecipeExtras.K_EXPOSURE);
        float lift = 10f * nz(ev);
        m.postConcat(new ColorMatrix(new float[]{
                1, 0, 0, 0, lift,
                0, 1, 0, 0, lift,
                0, 0, 1, 0, lift,
                0, 0, 0, 1, 0}));

        float ab = 6f * nz(recipe.wbAB), gm = 6f * nz(recipe.wbGM);
        float r = ab + gm * 0.5f, g = -gm, b = -ab + gm * 0.5f;
        if ("sepia".equals(mode)) { r += 30; g += 12; b -= 20; }
        if (recipe.colorTemp != null && Recipe.WB_COLOR_TEMP.equals(recipe.whiteBalance)) {
            float d = (recipe.colorTemp - 5500) / 100f; // higher K setting → warmer picture
            r += d; b -= d;
        }
        m.postConcat(new ColorMatrix(new float[]{
                1, 0, 0, 0, r,
                0, 1, 0, 0, g,
                0, 0, 1, 0, b,
                0, 0, 0, 1, 0}));

        // Hardware RGB matrix (07 G1), 1024 = 1.0. ⚠ Where the body applies it relative to the style is unknown.
        int[] rgb = pmca.superapp.core.RgbMatrix.parse(recipe.extra.get(pmca.superapp.core.RgbMatrix.K_MATRIX));
        if (rgb != null && "true".equalsIgnoreCase(recipe.extra.get(pmca.superapp.core.RgbMatrix.K_MODE))) {
            float[] f = new float[20];
            for (int row = 0; row < 3; row++)
                for (int col = 0; col < 3; col++) f[row * 5 + col] = rgb[row * 3 + col] / (float) pmca.superapp.core.RgbMatrix.ONE;
            f[18] = 1;
            m.postConcat(new ColorMatrix(f));
        }
        return m;
    }

    private static int nz(Integer v) { return v == null ? 0 : v; }
}
