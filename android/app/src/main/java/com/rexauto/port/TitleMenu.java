package com.rexauto.port;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * The game's settings menu, made for a handheld with real buttons: up / down picks
 * a row, left / right changes it, A steps it forward, B closes. Touch works too.
 *
 * In a game it opens with Select + Y held (as on the desktop port) or the Android
 * back button; the launcher has a button for it. Every change is saved at once;
 * each row says whether it applies now or the next time the game starts.
 */
final class TitleMenu extends Dialog {
    static final String TB2_TITLE_ID = "54540830";

    // Ids of tb2_set_option() in tb2_hooks.cpp.
    private static final int OPT_FPS60 = 0;
    private static final int OPT_DAYLIGHT = 2;
    private static final int OPT_VOICE = 3;
    private static final int OPT_VOLUME = 4;
    private static final int OPT_BLUR = 5;

    private static final String NOW = "Applies now.";
    private static final String NEXT_MATCH = "Applies from the next match.";
    private static final String NEXT_START = "Applies the next time you start the game.";

    private interface Get { int index(); }
    private interface Set { void index(int i); }

    private static final class Row {
        String label, help;
        String[] choices;   // null = an action
        Get get;
        Set set;
        Runnable action;
        View view;
        TextView labelView, valueView;
    }

    private final Activity host;
    private final boolean inGame;
    private final GraphicsSettings gs;
    private final List<Row> rows = new ArrayList<>();
    private ScrollView scroll;
    private TextView help;
    private int selected;
    private boolean closeArmed, quitArmed;
    private int hatX, hatY;

    static boolean isBigs2() { return TB2_TITLE_ID.equalsIgnoreCase(BuildConfig.TITLE_ID); }

    TitleMenu(Activity host, boolean inGame) {
        super(host, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        this.host = host;
        this.inGame = inGame;
        this.gs = new GraphicsSettings(host);
        build();
    }

    // --- rows ---------------------------------------------------------------
    private void choice(String label, String help, String[] choices, Get get, Set set) {
        Row r = new Row();
        r.label = label; r.help = help; r.choices = choices; r.get = get; r.set = set;
        rows.add(r);
    }

    /** A row of percentages; a value that is not among them shows as the nearest. */
    private void level(String label, String help, int[] steps, Get get, Set set) {
        String[] names = new String[steps.length];
        for (int i = 0; i < steps.length; i++) names[i] = steps[i] + "%";
        choice(label, help, names, () -> {
            int best = 0;
            for (int i = 1; i < steps.length; i++)
                if (Math.abs(steps[i] - get.index()) < Math.abs(steps[best] - get.index())) best = i;
            return best;
        }, i -> set.index(steps[i]));
    }

    private void action(String label, String help, Runnable run) {
        Row r = new Row();
        r.label = label; r.help = help; r.action = run;
        rows.add(r);
    }

    private static int indexOf(String[] values, String v) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(v)) return i;
        return 0;
    }

    private void addRows() {
        final String[] onOff = {"Off", "On"};
        if (isBigs2()) {
            choice("Frame rate in matches",
                    "30 is the game's own rate. 60 is experimental: go back to 30 if it stutters. " + NOW,
                    new String[]{"30 FPS", "60 FPS"},
                    () -> gs.fps60() ? 1 : 0,
                    i -> { gs.setFps60(i == 1); nativeSet(OPT_FPS60, i); });
            choice("Day lighting",
                    "Original: day games have the console's orange dusk look. Daylight: early afternoon. "
                            + NEXT_MATCH,
                    new String[]{"Original", "Daylight"},
                    () -> gs.daylight() ? 1 : 0,
                    i -> { gs.setDaylight(i == 1); nativeSet(OPT_DAYLIGHT, i); });
            choice("Scene MSAA (4x)",
                    "The console's anti-aliasing. Off is much faster; keep it off for 60 FPS. " + NEXT_START,
                    onOff, () -> gs.msaa() ? 1 : 0, i -> gs.setMsaa(i == 1));
        }
        if (isBigs2()) {
            level("Announcer volume", "The commentary, against the crowd and the game. " + NOW,
                    new int[]{70, 100, 140, 180, 240, 320}, gs::voiceVolume,
                    v -> { gs.setVoiceVolume(v); nativeSet(OPT_VOICE, v); });
            level("Overall volume", "Everything. The top steps can distort in loud moments. " + NOW,
                    new int[]{50, 75, 100, 130, 160, 200}, gs::volume,
                    v -> { gs.setVolume(v); nativeSet(OPT_VOLUME, v); });
        }
        if (isBigs2()) {
            choice("Background blur", "The soft focus behind players. Off is a trial: go back to On if something "
                            + "looks wrong. " + NOW,
                    new String[]{"On", "Off"}, () -> gs.blur() ? 0 : 1,
                    i -> { gs.setBlur(i == 0); nativeSet(OPT_BLUR, i == 0 ? 1 : 0); });
        }
        choice("Rumble", "The handheld's own motor. It buzzes when you change this. " + NOW,
                new String[]{"Off", "Light", "Medium", "Full"},
                () -> gs.rumble() <= 0 ? 0 : gs.rumble() <= 40 ? 1 : gs.rumble() <= 70 ? 2 : 3,
                i -> {
                    int percent = new int[]{0, 40, 70, 100}[i];
                    gs.setRumble(percent);
                    if (host instanceof MainActivity) ((MainActivity) host).setRumble(percent);
                });
        choice("Show FPS counter", "Small frame-rate readout in the top left corner. " + NOW,
                onOff, () -> gs.showFps() ? 1 : 0, i -> gs.setShowFps(i == 1));
        choice("Resolution", "The game draws at 720p. FSR sharpens that up to the screen; 1440p really draws "
                        + "more and is much heavier. " + NEXT_START,
                new String[]{"720p (fastest)", "1080p (FSR)", "1440p (heavy)", "2160p (very heavy)"},
                () -> gs.resolutionScale() > 1 ? gs.resolutionScale()
                        : gs.presentEffect().equals("bilinear") ? 0 : 1,
                i -> {
                    gs.setResolutionScale(Math.max(1, i));
                    gs.setPresentEffect(i == 1 ? "fsr" : "bilinear");
                });
        final int[] af = {-2, 0, 2, 3, 4, 5};
        choice("Texture filtering", "Sharpens the field and stands at a distance. " + NEXT_START,
                new String[]{"From preset", "Off", "2x", "4x", "8x", "16x"},
                () -> { for (int i = 0; i < af.length; i++) if (af[i] == gs.anisotropy()) return i; return 0; },
                i -> gs.setAnisotropy(af[i]));
        choice("Graphics shortcuts", "Skips work that shouldn't be visible. Turn it off if you see glitches. "
                        + NEXT_START,
                onOff, () -> gs.fastClears() ? 1 : 0, i -> gs.setFastClears(i == 1));
        final String[] presets = {"performance", "balanced", "accuracy"};
        choice("Performance preset", "Balanced or Accuracy can fix graphics glitches, at a cost in speed. "
                        + NEXT_START,
                new String[]{"Performance", "Balanced", "Accuracy"},
                () -> indexOf(presets, gs.preset()), i -> gs.setPreset(presets[i]));
        choice("V-Sync", "Stops tearing. " + NEXT_START, onOff,
                () -> gs.vsync() ? 1 : 0, i -> gs.setVsync(i == 1));
        choice("Aspect ratio", "Keep the game's 16:9 picture, or stretch it to fill the screen. " + NEXT_START,
                new String[]{"16:9", "Stretch"},
                () -> gs.letterbox() ? 0 : 1, i -> gs.setLetterbox(i == 0));
        final String[] touch = {"auto", "on", "off"};
        choice("On-screen touch controls", "Auto hides them on a device with built-in buttons. " + NEXT_START,
                new String[]{"Auto", "On", "Off"},
                () -> indexOf(touch, gs.touchControls()), i -> gs.setTouchControls(touch[i]));
        if (inGame) {
            action("Quit to launcher",
                    "Closes the game. Save first: anything unsaved is lost.", this::quit);
        }
        action(inGame ? "Back to the game" : "Close", "", this::dismiss);
    }

    private void quit() {
        if (!quitArmed) {
            quitArmed = true;
            help.setText("Press A again to quit. Anything unsaved is lost.");
            return;
        }
        // The recompiled game cannot be started twice in one process: end it. The
        // launcher underneath comes back in a fresh one.
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    // --- view ---------------------------------------------------------------
    private int dp(float v) { return (int) (v * getContext().getResources().getDisplayMetrics().density); }

    private TextView text(String s, float size, int color) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private void build() {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        addRows();
        LinearLayout panel = new LinearLayout(getContext());
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(14), dp(24), dp(14));

        TextView title = text(BuildConfig.GAME_TITLE + "  \u00b7  Settings", 22, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(title);

        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < rows.size(); i++) {
            final int index = i;
            Row r = rows.get(i);
            LinearLayout line = new LinearLayout(getContext());
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setMinimumHeight(dp(44));
            line.setPadding(dp(14), dp(6), dp(14), dp(6));
            r.labelView = text(r.label, 16, Color.WHITE);
            line.addView(r.labelView, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.valueView = text("", 16, Color.WHITE);
            line.addView(r.valueView);
            line.setOnClickListener(v -> { select(index); step(1, true); });
            r.view = line;
            list.addView(line);
        }
        scroll = new ScrollView(getContext());
        scroll.addView(list);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.topMargin = dp(8);
        panel.addView(scroll, lp);

        help = text("", 14, 0xFFCCD3E0);
        help.setMinLines(2);
        help.setPadding(dp(14), dp(8), dp(14), 0);
        panel.addView(help);
        panel.addView(text("D-pad: choose and change    A: change    B: close", 12, 0xFF8A93A6));

        setContentView(panel);
        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(inGame ? 0xE6060B1C : 0xFF060B1C));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        select(0);
    }

    private void refresh() {
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            boolean on = i == selected;
            r.view.setBackgroundColor(on ? 0xFFE8B83A : 0x00000000);
            int color = on ? 0xFF10131C : Color.WHITE;
            r.labelView.setTextColor(color);
            r.valueView.setTextColor(color);
            if (r.choices != null) r.valueView.setText("\u25c0  " + r.choices[r.get.index()] + "  \u25b6");
        }
    }

    private void select(int i) {
        if (i != selected) quitArmed = false;
        selected = (i + rows.size()) % rows.size();
        Row r = rows.get(selected);
        if (!quitArmed) help.setText(r.help);
        refresh();
        scroll.post(() -> {
            int top = r.view.getTop(), bottom = r.view.getBottom();
            if (top < scroll.getScrollY()) scroll.scrollTo(0, top);
            else if (bottom > scroll.getScrollY() + scroll.getHeight())
                scroll.scrollTo(0, bottom - scroll.getHeight());
        });
    }

    /** Left / right change a setting; only A (or a tap) runs an action. */
    private void step(int by, boolean activate) {
        Row r = rows.get(selected);
        if (r.choices == null) {
            if (activate) r.action.run();
            return;
        }
        int n = r.choices.length;
        r.set.index((r.get.index() + by + n) % n);
        try {
            gs.write(getContext());
        } catch (Exception e) {
            Toast.makeText(getContext(), "Could not save: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        refresh();
    }

    // --- buttons ------------------------------------------------------------
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean first = down && e.getRepeatCount() == 0;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP: if (down) select(selected - 1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (down) select(selected + 1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: if (first) step(-1, false); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (first) step(1, false); return true;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (first) step(1, true);
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
                // Close on release, and only for a press that began here: closing on
                // the press would hand its repeats to the game.
                if (first) closeArmed = true;
                else if (!down && closeArmed) dismiss();
                return true;
            default:
                // Volume, brightness and home stay the system's; the other pad
                // buttons do nothing here.
                return KeyEvent.isGamepadButton(e.getKeyCode()) || super.dispatchKeyEvent(e);
        }
    }

    /** D-pads that report as a hat, and the left stick. */
    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK
                || e.getAction() != MotionEvent.ACTION_MOVE) {
            return super.dispatchGenericMotionEvent(e);
        }
        int x = direction(e.getAxisValue(MotionEvent.AXIS_HAT_X), e.getAxisValue(MotionEvent.AXIS_X), hatX);
        int y = direction(e.getAxisValue(MotionEvent.AXIS_HAT_Y), e.getAxisValue(MotionEvent.AXIS_Y), hatY);
        if (y != hatY && y != 0) select(selected + y);
        else if (x != hatX && x != 0) step(x, false);
        hatX = x;
        hatY = y;
        return true;
    }

    /** -1 / 0 / 1, with a gap between press and release so a stick at the edge doesn't chatter. */
    private static int direction(float hat, float stick, int before) {
        if (Math.abs(hat) > 0.5f) return hat > 0 ? 1 : -1;
        float threshold = before != 0 ? 0.35f : 0.65f;
        if (Math.abs(stick) > threshold) return stick > 0 ? 1 : -1;
        return 0;
    }

    // --- native -------------------------------------------------------------
    private void nativeSet(int id, int value) {
        if (!inGame) return;  // the launcher has no game loaded; settings.txt carries it
        try { nativeSetOption(id, value); } catch (UnsatisfiedLinkError ignored) { }
    }

    static int frameCount() {
        try { return nativeFrameCount(); } catch (UnsatisfiedLinkError e) { return 0; }
    }

    private static native void nativeSetOption(int id, int value);
    private static native int nativeFrameCount();
}
