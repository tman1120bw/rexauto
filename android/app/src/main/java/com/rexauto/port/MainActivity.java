package com.rexauto.port;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.rexauto.port.gamepad.PadSettings;
import com.rexauto.port.gamepad.VirtualPadView;

import org.libsdl.app.SDLActivity;
import org.libsdl.app.SDLControllerManager;

import java.util.Locale;

/** SDL3 activity hosting the recompiled game (SDL is linked statically into libmain.so). */
public class MainActivity extends SDLActivity {
    private VirtualPadView mGamepad;

    // --- settings menu: Select + Y held, or the Android back button ---------
    private static final long MENU_HOLD_MS = 700;
    private final Handler mUi = new Handler(Looper.getMainLooper());
    private TitleMenu mMenu;
    private KeyEvent mSelectDown, mYDown;
    private final Runnable mOpenMenu = () -> {
        // The menu takes the key releases: give the game its own first, or both
        // buttons stay pressed behind the menu.
        KeyEvent select = mSelectDown, y = mYDown;
        mSelectDown = mYDown = null;
        if (select != null) super.dispatchKeyEvent(KeyEvent.changeAction(select, KeyEvent.ACTION_UP));
        if (y != null) super.dispatchKeyEvent(KeyEvent.changeAction(y, KeyEvent.ACTION_UP));
        openMenu();
    };

    private void openMenu() {
        if (isFinishing() || (mMenu != null && mMenu.isShowing())) return;
        mMenu = new TitleMenu(this, true);
        mMenu.setOnDismissListener(d -> {
            hideSystemBars();
            updateFpsCounter();
        });
        mMenu.show();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean pad = SDLControllerManager.isDeviceSDLJoystick(e.getDeviceId());
        // Some pads send BACK for Select; SDL reads both as the same button.
        boolean select = code == KeyEvent.KEYCODE_BUTTON_SELECT || (pad && code == KeyEvent.KEYCODE_BACK);
        if (select || code == KeyEvent.KEYCODE_BUTTON_Y) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) {
                    if (select) mSelectDown = new KeyEvent(e); else mYDown = new KeyEvent(e);
                    if (mSelectDown != null && mYDown != null) mUi.postDelayed(mOpenMenu, MENU_HOLD_MS);
                }
            } else {
                if (select) mSelectDown = null; else mYDown = null;
                mUi.removeCallbacks(mOpenMenu);
            }
        }
        return super.dispatchKeyEvent(e);
    }

    /** Back opens the menu (which can quit) instead of dropping out of the game. */
    @Override
    public void onBackPressed() { openMenu(); }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    // --- rumble ---------------------------------------------------------------
    // SDL rumbles pads that have motors of their own. On a handheld with built-in
    // controls the motor belongs to the device, like a phone's.
    private static volatile int sRumblePercent = 100;

    /** Called by the native side (android_main.cpp) when the game changes the vibration, 0..65535. */
    public static void onRumble(int low, int high, boolean padRumbled) {
        SDLActivity self = mSingleton;
        if (!(self instanceof MainActivity)) return;
        MainActivity a = (MainActivity) self;
        a.mUi.post(() -> {
            if (padRumbled && hasExternalPad()) return;
            android.util.Log.i("rumble", low + " " + high);
            // One motor for the pad's two, the heavy left and the light right one: the
            // shares SDL uses.
            a.rumble(0.6f * motor(low) + 0.4f * motor(high));
        });
    }

    /** Games let a rumble fade out. A console pad's motors stop turning at about a seventh
     *  of full strength; this one would go on buzzing. */
    private static float motor(int speed) {
        float v = speed / 65535f;
        return v < 0.15f ? 0f : v;
    }

    // The Odin 2's motor is a spinning weight (ERM), like a pad's but only one. It runs on
    // for a while by itself, and every new command gives it another push. So: few commands,
    // and none for the second half of a fade.
    private static final int RUMBLE_STEPS = 6;
    private float mRumbleLast, mRumblePeak;
    private int mRumbleStep;
    private long mRumbleTime;

    private void rumble(float v) {
        // Growing, or held (the native side repeats a held value 3 times a second).
        if (v >= mRumbleLast) mRumblePeak = v;
        mRumbleLast = v;
        int step = v < 0.5f * mRumblePeak ? 0 : (int) Math.ceil(v * RUMBLE_STEPS);
        long now = android.os.SystemClock.uptimeMillis();
        if (step == mRumbleStep && (step == 0 || now - mRumbleTime < 250)) return;
        mRumbleStep = step;
        mRumbleTime = now;
        vibrate((float) step / RUMBLE_STEPS, 600);
    }

    /** Sets the strength and lets it be felt. */
    void setRumble(int percent) {
        sRumblePercent = percent;
        vibrate(1f, 200);
    }

    private void vibrate(float strength, long ms) {
        Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (v == null || !v.hasVibrator()) return;
        float level = Math.min(1f, strength) * sRumblePercent / 100f;
        try {
            if (level <= 0.01f) {
                v.cancel();
            } else if (v.hasAmplitudeControl()) {
                v.vibrate(VibrationEffect.createOneShot(ms, Math.round(50 + 205 * level)));  // less doesn't start it
            } else {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (RuntimeException e) {
            android.util.Log.w("rumble", e);
        }
    }

    private static boolean hasExternalPad() {
        if (android.os.Build.VERSION.SDK_INT < 29) return true;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && !d.isVirtual() && d.isExternal()
                    && (d.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD) return true;
        }
        return false;
    }

    // --- FPS counter --------------------------------------------------------
    private TextView mFps;
    private int mFpsFrames;
    private long mFpsTime;
    private final Runnable mFpsTick = new Runnable() {
        @Override
        public void run() {
            int frames = TitleMenu.frameCount();
            long now = SystemClock.elapsedRealtime();
            if (mFpsTime != 0 && now > mFpsTime) {
                mFps.setText(String.format(Locale.US, " %.0f FPS ", (frames - mFpsFrames) * 1000.0 / (now - mFpsTime)));
            }
            mFpsFrames = frames;
            mFpsTime = now;
            mUi.postDelayed(this, 1000);
        }
    };

    private void installFpsCounter() {
        View content = SDLActivity.getContentView();
        if (!(content instanceof ViewGroup)) return;
        mFps = new TextView(this);
        mFps.setTextSize(14);
        mFps.setTextColor(0xFFFFE070);
        mFps.setBackgroundColor(0x99000000);
        ((ViewGroup) content).addView(mFps, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        updateFpsCounter();
    }

    private void updateFpsCounter() {
        if (mFps == null) return;
        boolean on = new GraphicsSettings(this).showFps();
        mFps.setVisibility(on ? View.VISIBLE : View.GONE);
        mUi.removeCallbacks(mFpsTick);
        mFpsTime = 0;
        if (on) mUi.post(mFpsTick);
    }

    @Override
    protected void onDestroy() {
        mUi.removeCallbacksAndMessages(null);
        if (mMenu != null) mMenu.dismiss();
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (!GameFiles.hasValidGameRoot(this)) {
            startActivity(new Intent(this, SetupActivity.class));
            finish();
            return;
        }
        super.onCreate(savedInstanceState);
        applyOrientation();
        // Never dim while playing. (No setSustainedPerformanceMode: it trades top clocks
        // for a temperature a phone can hold, which a handheld with a fan doesn't need.)
        android.view.Window w = getWindow();
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.preferredRefreshRate = 0;
            w.setAttributes(lp);
        }
        if (PadSettings.get(this).enabled() && new GraphicsSettings(this).showTouchPad()) {
            mGamepad = VirtualPadView.install(this);
        }
        sRumblePercent = new GraphicsSettings(this).rumble();
        installFpsCounter();
    }

    /** Orientation chosen in the launcher (Graphics dialog); landscape by default. */
    private void applyOrientation() {
        String o = new GraphicsSettings(this).orientation();
        int req;
        switch (o) {
            case "portrait": req = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; break;
            case "auto": req = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER; break;
            default: req = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        }
        setRequestedOrientation(req);
    }

    @Override
    protected void onPause() {
        if (mGamepad != null) mGamepad.onHostPause();
        vibrate(0f, 0);
        super.onPause();
    }

    @Override
    protected String[] getLibraries() {
        return new String[]{"main"};
    }

    public static ParcelFileDescriptor openContentFd(String uri, String mode) {
        SDLActivity self = mSingleton;
        if (self == null || uri == null) return null;
        try {
            return self.getContentResolver().openFileDescriptor(Uri.parse(uri), mode == null ? "r" : mode);
        } catch (Exception e) {
            return null;
        }
    }
}
