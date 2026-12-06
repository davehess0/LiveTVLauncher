package com.livetvhome.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Small view helpers so every layout shares the same look and D-pad focus behaviour. */
public final class Ui {
    // ---- Colors that follow the chosen look (Settings > Home screen > Colors). See applyTheme(). ----
    public static int BG = 0xFF0A0A0C;          // the ground behind everything
    public static int GROUND_GLOW = 0;          // a soft glow from the top-right corner of the ground (0 = none)
    public static int CARD = 0x24FFFFFF;        // tiles: frosted glass
    public static int CARD_FOCUS = 0x38FFFFFF;  // focused tile: slightly brighter glass...
    public static int FOCUS_GLOW = 0xFFFFFFFF;  // ...with a glow fading out around it
    public static int GLOW_ALPHA = 0x8C;        // how bright that glow is right at the tile's edge
    public static int PANEL = 0x1FFFFFFF;       // large panels, e.g. the Guide's preview
    public static int ACCENT = 0xFF64B5F6;      // live TV details: channel names, progress bars
    /** Liquid Glass: tiles are clear lenses with bright, refracting edges (see {@link Lens}). */
    public static boolean GLASS_RIM = false;
    /** The ground takes its color from the selected show's art (From the show, Liquid Glass). */
    public static boolean GROUND_FROM_ART = false;
    /** How strongly the selected show's art shows behind the menus (0..1). */
    public static float ART_STRENGTH = 0.55f;
    /** Darkening over the art, top to bottom (alpha 0..255 of the ground color). */
    public static int[] SCRIM_ALPHA = {0x99, 0xCC, 0xF2};

    public static final String THEME_CLASSIC = "classic", THEME_MIDNIGHT = "midnight", THEME_SHOW = "show",
            THEME_TEAL = "teal", THEME_GLASS = "glass";
    public static final String[] THEMES = {THEME_CLASSIC, THEME_MIDNIGHT, THEME_SHOW, THEME_TEAL, THEME_GLASS};
    private static String theme = "";

    public static String themeName(String t) {
        switch (t) {
            case THEME_MIDNIGHT: return "Midnight blue";
            case THEME_SHOW: return "Colors from the show";
            case THEME_TEAL: return "Deep teal";
            case THEME_GLASS: return "Liquid Glass";
            default: return "Classic black";
        }
    }

    /** Sets every themed color for the chosen look. Screens built afterwards use it. */
    public static void applyTheme(String t) {
        if (t == null) t = THEME_CLASSIC;
        theme = t;
        GROUND_GLOW = 0; GLASS_RIM = false; GROUND_FROM_ART = false; ART_STRENGTH = 0.55f;
        SCRIM_ALPHA = new int[]{0x99, 0xCC, 0xF2};
        FOCUS_GLOW = 0xFFFFFFFF; GLOW_ALPHA = 0x8C; PANEL = 0x1FFFFFFF;
        switch (t) {
            case THEME_MIDNIGHT: // deep blue-black with a blue glow, blue-tinted glass (like Google TV / Plex)
                BG = 0xFF0C1424; GROUND_GLOW = 0xFF1D3A6B;
                CARD = 0x267FA2FF; CARD_FOCUS = 0x408FB0FF; FOCUS_GLOW = 0xFFA8C6FF; PANEL = 0x1C7FA2FF;
                ACCENT = 0xFF6FB3FF; ART_STRENGTH = 0.45f; SCRIM_ALPHA = new int[]{0xB3, 0xD9, 0xF5};
                break;
            case THEME_TEAL: // dark blue-green slate, teal glass and accent
                BG = 0xFF0F1719; GROUND_GLOW = 0xFF1A3236;
                CARD = 0x229FE0D8; CARD_FOCUS = 0x38AEE8E0; FOCUS_GLOW = 0xFFB4F2E9; PANEL = 0x1A9FE0D8;
                ACCENT = 0xFF5FD4C4; ART_STRENGTH = 0.45f; SCRIM_ALPHA = new int[]{0xB3, 0xD9, 0xF5};
                break;
            case THEME_SHOW: // the ground takes the color of the selected show's art; plain glass picks it up
                BG = 0xFF101826; CARD = 0x26FFFFFF; CARD_FOCUS = 0x3DFFFFFF; ACCENT = 0xFF8EC5FF;
                GROUND_FROM_ART = true; ART_STRENGTH = 0.5f; SCRIM_ALPHA = new int[]{0x8C, 0xBF, 0xEB};
                break;
            case THEME_GLASS: // tvOS 26-style: art shows through clear glass with thick, light-bending edges
                BG = 0xFF101826; CARD = 0x1AFFFFFF; CARD_FOCUS = 0x33FFFFFF; PANEL = 0x1AFFFFFF;
                ACCENT = 0xFF9CCBFF; GLASS_RIM = true; GROUND_FROM_ART = true; ART_STRENGTH = 0.7f;
                SCRIM_ALPHA = new int[]{0x66, 0xA0, 0xE0};
                GLOW_ALPHA = 0x59; // the glass edge itself shows focus; the halo stays soft
                break;
            default: // Classic black: near-black ground, grey glass
                BG = 0xFF0A0A0C; CARD = 0x24FFFFFF; CARD_FOCUS = 0x38FFFFFF; ACCENT = 0xFF64B5F6;
        }
    }

    public static String theme() { return theme; }

    /** A look's ground color tinted from a picture's average color (for the art-driven looks). */
    public static int groundFromArt(int avg) {
        float[] hsv = new float[3];
        Color.colorToHSV(avg, hsv);
        hsv[1] = Math.min(0.75f, hsv[1] * 1.3f + 0.08f); // a little richer than the average...
        hsv[2] = 0.30f;                                   // ...but always dark enough for white text
        return Color.HSVToColor(hsv);
    }

    /** The page background for screens without art (Settings, Apps): the ground with its corner glow. */
    public static android.graphics.drawable.Drawable pageBackground() {
        if (GROUND_GLOW == 0) return new android.graphics.drawable.ColorDrawable(BG);
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setColors(new int[]{GROUND_GLOW, BG});
        g.setGradientCenter(0.85f, 0f);
        g.setGradientRadius(2200f);
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new android.graphics.drawable.ColorDrawable(BG), g});
    }
    public static final int PLEX = 0xFFE5A00D;
    public static final int LIVE_RED = 0xFFE5484D;
    public static final int TEXT = 0xFFFFFFFF;
    public static final int SUB = 0xFFA1A1A6;
    public static final int DIM = 0xFF8E8E93;

    /** Left / right page margin (dp). Scrolling rows run past it to the screen edges. */
    public static final int SIDE_DP = 28;

    /** The most a focused tile grows past each edge (dp), however big it is. */
    public static final int MAX_GROW_DP = 10;

    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    /**
     * What goes in a pop-up's setView: the same side margin as its title and message (24dp), plus a
     * little above and below. Android puts a custom view right against the pop-up's edges, so a text
     * box or list touched them. A view that already has its own side padding (or whose only child
     * has, inside a ScrollView) gets just what's missing.
     */
    public static View dialogBody(View v) {
        Context c = v.getContext();
        int want = dp(c, 24), have = Math.min(v.getPaddingLeft(), v.getPaddingRight());
        if (v instanceof android.view.ViewGroup && ((android.view.ViewGroup) v).getChildCount() == 1) {
            View child = ((android.view.ViewGroup) v).getChildAt(0);
            have += Math.min(child.getPaddingLeft(), child.getPaddingRight());
        }
        int side = Math.max(0, want - have);
        android.widget.FrameLayout f = new android.widget.FrameLayout(c);
        f.setPadding(side, dp(c, 4), side, dp(c, 8));
        f.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -2));
        return f;
    }

    public static TextView text(Context c, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        // Medium/bold system sans reads closest to Apple TV's type on Android TV.
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static GradientDrawable rounded(int fill, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        if (strokePx > 0) g.setStroke(strokePx, strokeColor);
        return g;
    }

    /** Focusable card: glows, lifts and grows slightly when focused. */
    public static LinearLayout card(Context c, int orientation, int accent) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(orientation);
        styleFocusable(l, accent);
        return l;
    }

    /**
     * Text tiles and rows: glass at rest; when focused, a soft white glow around the edge that fades
     * out into the background, slightly brighter glass, lift and grow. Text keeps its colors.
     */
    public static void styleFocusable(View v, int accent) {
        styleFocusable(v, 1.06f);
    }

    public static void styleFocusable(View v, float focusScale) {
        Context c = v.getContext();
        float r = dp(c, GLASS_RIM ? 26 : 18); // Liquid Glass: rounder, closer to a pill
        v.setBackground(glassWithGlow(c, r, CARD));
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnFocusChangeListener((view, has) -> lift(view, has, focusScale));
    }

    /**
     * Image tiles (app banners, posters): the same glow. The glow is drawn outside the tile, so the
     * tile itself doesn't clip; call {@link #roundCorners} on its picture instead.
     */
    public static void styleImageFocusable(View v, float focusScale) {
        Context c = v.getContext();
        v.setBackground(glassWithGlow(c, dp(c, 16), CARD));
        v.setFocusable(true);
        v.setClickable(true);
        v.setOnFocusChangeListener((view, has) -> lift(view, has, focusScale));
    }

    /** How far (dp) scrolling keeps the selected item from the top and bottom of the screen. */
    public static final int SCROLL_CLEAR_DP = 56;

    /**
     * A page scroller that keeps the selected item well clear of the top and bottom edges, so it never
     * ends up hugging the bottom of the screen with its glow cut off. Pages should end with at least
     * SCROLL_CLEAR_DP of bottom padding so the last item can be scrolled that far up.
     */
    public static android.widget.ScrollView pageScroller(Context c) {
        android.widget.ScrollView sv = new android.widget.ScrollView(c) {
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect) {
                android.graphics.Rect roomy = new android.graphics.Rect(rect);
                roomy.inset(0, -dp(getContext(), SCROLL_CLEAR_DP));
                return super.computeScrollDeltaToGetChildRectOnScreen(roomy);
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipChildren(false);
        return sv;
    }

    /** Clips a view (e.g. a tile's picture) to rounded corners. */
    public static void roundCorners(View v, float radiusPx) {
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        v.setClipToOutline(true);
    }

    /** Glass background that also glows while its view is focused. */
    public static StateListDrawable glassWithGlow(Context c, float radiusPx, int restFill) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focusedGlass(c, radiusPx));
        s.addState(new int[]{}, glass(c, restFill, radiusPx, false));
        return s;
    }

    /** A glass surface: a translucent fill, or (Liquid Glass) a clear lens with thick, light-catching edges. */
    public static android.graphics.drawable.Drawable glass(Context c, int fill, float radiusPx, boolean focused) {
        if (!GLASS_RIM || fill == 0) return rounded(fill, radiusPx, 0, 0);
        return new Lens(fill, radiusPx, dp(c, focused ? 1.5f : 1.2f), dp(c, 11), focused);
    }

    /**
     * Liquid Glass, modeled on a slab of clear glass: the middle stays almost perfectly clear so
     * what's behind shows through, while the thick edges bend the light. That reads as a bright
     * band hugging the inside of the edge (strongest at the top-left and bottom-right corners,
     * where light would catch the curve), a faint sheen across the top, a slight shade toward the
     * bottom, and a crisp thin rim on the very outside.
     */
    public static final class Lens extends android.graphics.drawable.Drawable {
        private final int fill;
        private final float radius, rimW, maxBand;
        private final boolean bright;
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float band;
        private int steps;

        Lens(int fill, float radiusPx, float rimPx, float maxBandPx, boolean bright) {
            this.fill = fill; radius = radiusPx; rimW = rimPx; maxBand = maxBandPx; this.bright = bright;
            fillPaint.setColor(withAlpha(fill, Math.round(Color.alpha(fill) * 0.55f))); // clearer than plain glass
            bandPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStyle(Paint.Style.STROKE);
            rimPaint.setStrokeWidth(rimPx);
            glintPaint.setStyle(Paint.Style.STROKE);
            glintPaint.setStrokeWidth(rimPx * 0.7f);
            shadePaint.setStyle(Paint.Style.STROKE);
        }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            // The edge band is as thick as the curve allows: thinner on small, tight tiles.
            band = Math.max(rimW * 2, Math.min(maxBand, Math.min(radius * 0.7f, Math.min(b.width(), b.height()) * 0.22f)));
            steps = Math.max(4, Math.round(band));
            bandPaint.setStrokeWidth(band / steps);
            android.graphics.Shader.TileMode clamp = android.graphics.Shader.TileMode.CLAMP;
            // Light catches the top-left and the bottom-right; the other two corners stay quiet.
            int hi = bright ? 0xFFFFFFFF : 0xF2FFFFFF, lo = bright ? 0x26FFFFFF : 0x14FFFFFF;
            int[] diag = {hi, lo, lo, bright ? 0xE6FFFFFF : 0xCCFFFFFF};
            float[] at = {0f, 0.4f, 0.6f, 1f};
            bandPaint.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom, diag, at, clamp));
            rimPaint.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom,
                    new int[]{0xFFFFFFFF, bright ? 0x4DFFFFFF : 0x2EFFFFFF, bright ? 0x4DFFFFFF : 0x2EFFFFFF, 0xF2FFFFFF},
                    at, clamp));
            // A second, inner reflection of the light, just inside the rim, only near the lit corners.
            glintPaint.setShader(new android.graphics.LinearGradient(b.left, b.top, b.right, b.bottom,
                    new int[]{bright ? 0xCCFFFFFF : 0xA6FFFFFF, 0x00FFFFFF, 0x00FFFFFF, bright ? 0xB3FFFFFF : 0x8CFFFFFF},
                    new float[]{0f, 0.3f, 0.7f, 1f}, clamp));
            // The glass is thicker at the bottom: a little darker there, just inside the edge.
            shadePaint.setStrokeWidth(band / steps);
            shadePaint.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom,
                    new int[]{0x00000000, 0x00000000, bright ? 0x24000000 : 0x2E000000}, new float[]{0f, 0.5f, 1f}, clamp));
            // A soft sheen at the top fading to a slight shade at the bottom, like light through a lens.
            sheenPaint.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom,
                    new int[]{bright ? 0x2EFFFFFF : 0x1FFFFFFF, 0x00FFFFFF, 0x00000000, 0x1A000000},
                    new float[]{0f, 0.45f, 0.6f, 1f}, clamp));
        }

        @Override public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            r.set(b);
            canvas.drawRoundRect(r, radius, radius, fillPaint);
            canvas.drawRoundRect(r, radius, radius, sheenPaint);
            // Shade: rings stepping inward, strongest a little inside the edge, fading out both ways.
            for (int i = 0; i < steps; i++) {
                float t = (i + 0.5f) / steps, in = band * t;
                float k = t < 0.3f ? t / 0.3f : (1 - t) / 0.7f;
                shadePaint.setAlpha(Math.round(255 * k * k));
                r.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
                canvas.drawRoundRect(r, Math.max(0, radius - in), Math.max(0, radius - in), shadePaint);
            }
            // The refracting edge: thin rings stepping inward, bright at the edge and fading to clear.
            for (int i = 0; i < steps; i++) {
                float t = (i + 0.5f) / steps, in = band * t, fade = (1 - t) * (1 - t) * (1 - t);
                bandPaint.setAlpha(Math.round((bright ? 210 : 175) * fade));
                r.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
                float rr = Math.max(0, radius - in);
                canvas.drawRoundRect(r, rr, rr, bandPaint);
            }
            // The inner reflection, soft: a few faint rings around a point just inside the rim.
            for (int j = -2; j <= 2; j++) {
                float gi = rimW * (2.6f + j * 0.7f);
                glintPaint.setAlpha(j == 0 ? 150 : Math.abs(j) == 1 ? 80 : 30);
                r.set(b.left + gi, b.top + gi, b.right - gi, b.bottom - gi);
                canvas.drawRoundRect(r, Math.max(0, radius - gi), Math.max(0, radius - gi), glintPaint);
            }
            float h = rimW / 2f;
            r.set(b.left + h, b.top + h, b.right - h, b.bottom - h);
            canvas.drawRoundRect(r, radius - h, radius - h, rimPaint);
        }

        @Override public void getOutline(android.graphics.Outline outline) {
            outline.setRoundRect(getBounds(), radius);
            outline.setAlpha(0.35f); // a soft shadow under the lifted glass, not a solid one
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        // A constant state lets Android copy it (LayerDrawable / StateListDrawable do when building a
        // background); without one it logs "Invalid drawable added to LayerDrawable" with a stack trace.
        @Override public ConstantState getConstantState() {
            return new ConstantState() {
                @Override public android.graphics.drawable.Drawable newDrawable() {
                    return new Lens(fill, radius, rimW, maxBand, bright);
                }
                @Override public int getChangingConfigurations() { return 0; }
            };
        }
    }

    /** The focused look on its own: slightly brighter glass with the white glow around it. */
    public static android.graphics.drawable.Drawable focusedGlass(Context c, float radiusPx) {
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new Glow(radiusPx, dp(c, 22)), glass(c, CARD_FOCUS, radiusPx, true)});
    }

    /**
     * A soft white halo just outside its bounds: rings that fade from bright at the edge to nothing
     * {@code spreadPx} further out. Drawn as plain rings, which every Android version draws quickly.
     */
    public static final class Glow extends android.graphics.drawable.Drawable {
        private final float radius, spread;
        private final int steps;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        public Glow(float radiusPx, float spreadPx) {
            radius = radiusPx;
            spread = spreadPx;
            // One ring per pixel, edge to edge without overlapping, so the fade is smooth (no bands).
            steps = Math.max(8, Math.round(spreadPx));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(spreadPx / steps);
        }

        @Override public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            for (int i = 0; i < steps; i++) {
                float t = (i + 0.5f) / steps, out = spread * t, fade = (1 - t) * (1 - t) * (1 - t);
                paint.setColor(withAlpha(FOCUS_GLOW, Math.round(GLOW_ALPHA * fade)));
                r.set(b.left - out, b.top - out, b.right + out, b.bottom + out);
                canvas.drawRoundRect(r, radius + out, radius + out, paint);
            }
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public ConstantState getConstantState() {
            return new ConstantState() {
                @Override public android.graphics.drawable.Drawable newDrawable() { return new Glow(radius, spread); }
                @Override public int getChangingConfigurations() { return 0; }
            };
        }
    }

    public static void lift(View view, boolean has, float focusScale) {
        if (has) unclipPadding(view);
        // Wide tiles grow by at most MAX_GROW_DP on each side, so a double-width tile doesn't spill
        // into its neighbour; small tiles still get the full zoom.
        float scale = 1f;
        if (has && focusScale > 1f) {
            int w = Math.max(view.getWidth(), view.getHeight());
            float cap = w > 0 ? 1f + 2f * dp(view.getContext(), MAX_GROW_DP) / w : focusScale;
            scale = Math.min(focusScale, cap);
        }
        view.animate().scaleX(scale).scaleY(scale).translationZ(has ? dp(view.getContext(), 18) : 0)
                .setDuration(160).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    /**
     * Lets a focused tile's growth and glow show past its row. Its own row stops clipping it, and
     * every container above it stops cutting children off at its padding (they do that even when they
     * let children draw outside their bounds). Done the first time the tile is focused. Containers
     * further up that must clip, like the Guide's channel list, keep doing so.
     */
    private static void unclipPadding(View v) {
        if (Boolean.TRUE.equals(v.getTag(R_UNCLIPPED))) return;
        v.setTag(R_UNCLIPPED, Boolean.TRUE);
        if (v.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) v.getParent()).setClipChildren(false);
        for (android.view.ViewParent p = v.getParent(); p instanceof android.view.ViewGroup; p = p.getParent()) {
            android.view.ViewGroup g = (android.view.ViewGroup) p;
            if (g.getId() == android.R.id.content) break;
            g.setClipToPadding(false);
        }
    }

    private static final int R_UNCLIPPED = R.id.padding_unclipped;

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lpWeight(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, int l, int t, int r, int b) {
        p.setMargins(l, t, r, b);
        return p;
    }

    public static String time(long unixSec, boolean h24) {
        return new SimpleDateFormat(h24 ? "HH:mm" : "h:mm a", Locale.getDefault())
                .format(new Date(unixSec * 1000L));
    }

    public static String clock(boolean h24) {
        return time(System.currentTimeMillis() / 1000L, h24);
    }

    public static String range(Channel.Airing a, boolean h24) {
        return time(a.start, h24) + " – " + time(a.end, h24);
    }

    /** "45 min left", "2 hr left", "1 hr 47 min left". */
    public static String timeLeft(Channel.Airing a, long now) {
        long m = Math.max(0, (a.end - now) / 60);
        if (m < 60) return m + " min left";
        long h = m / 60, rest = m % 60;
        return h + " hr" + (rest > 0 ? " " + rest + " min" : "") + " left";
    }

    /** Big rounded "5.1" channel-number badge, used when the guide has no logo. */
    public static TextView numberBadge(Context c, String number, float sp) {
        TextView t = text(c, sp, TEXT, true);
        t.setText(number);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(0x33FFFFFF, dp(c, 12), 0, 0));
        return t;
    }

    /** A thin progress line for "how far into the show are we". */
    public static final class ProgressLine extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float progress;

        public ProgressLine(Context c, int color) {
            super(c);
            track.setColor(0x4D8E8E93); // visible on glass and on a white focused tile
            fill.setColor(color);
        }

        public void setProgress(float p) {
            progress = Math.max(0f, Math.min(1f, p));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float h = getHeight(), w = getWidth(), rad = h / 2f;
            r.set(0, 0, w, h);
            canvas.drawRoundRect(r, rad, rad, track);
            r.set(0, 0, w * progress, h);
            canvas.drawRoundRect(r, rad, rad, fill);
        }
    }

    public static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }
}
