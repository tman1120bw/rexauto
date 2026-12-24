package com.rexauto.port;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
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
        // Ask the OS for the sustained (thermally stable) clock profile instead of
        // the burst-then-throttle default, and never dim while playing.
        android.view.Window w = getWindow();
        w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 24) w.setSustainedPerformanceMode(true);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.preferredRefreshRate = 0;
            w.setAttributes(lp);
        }
        if (PadSettings.get(this).enabled() && new GraphicsSettings(this).showTouchPad()) {
            mGamepad = VirtualPadView.install(this);
        }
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
