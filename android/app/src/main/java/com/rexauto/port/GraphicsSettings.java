package com.rexauto.port;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Graphics / performance options exposed by the launcher. Each maps 1:1 to a
 * ReXGlue runtime cvar; the native side reads settings.txt and hands every
 * line over as --key=value before the runtime is constructed.
 */
public final class GraphicsSettings {
    private final SharedPreferences prefs;

    public GraphicsSettings(Context ctx) {
        prefs = ctx.getSharedPreferences("graphics", Context.MODE_PRIVATE);
    }

    // --- knobs (defaults tuned for a mid-range Adreno/Mali phone) -----------
    /** Internal render scale: 1 = native 720p (fastest), 2 = 2x, 3 = 3x. */
    public int resolutionScale() { return prefs.getInt("resolution_scale", 1); }
    public void setResolutionScale(int v) { prefs.edit().putInt("resolution_scale", Math.max(1, Math.min(3, v))).apply(); }

    public boolean vsync() { return prefs.getBoolean("vsync", true); }
    public void setVsync(boolean v) { prefs.edit().putBoolean("vsync", v).apply(); }

    /** bilinear (cheap) | cas (sharpen) | fsr (upscale) */
    public String presentEffect() { return prefs.getString("present_effect", "fsr"); }
    public void setPresentEffect(String v) { prefs.edit().putString("present_effect", v).apply(); }

    /** Guest video mode (what the game thinks the TV is). 720p is the safe pick. */
    public int videoWidth() { return prefs.getInt("video_mode_width", 1280); }
    public int videoHeight() { return prefs.getInt("video_mode_height", 720); }
    public void setVideoMode(int w, int h) { prefs.edit().putInt("video_mode_width", w).putInt("video_mode_height", h).apply(); }

    /** Keep 4:3/16:9 letterbox instead of stretching to the phone's aspect. */
    public boolean letterbox() { return prefs.getBoolean("present_letterbox", true); }
    public void setLetterbox(boolean v) { prefs.edit().putBoolean("present_letterbox", v).apply(); }

    /** Tolerant dispatcher: log-and-return on an unregistered indirect call
     *  instead of aborting (what the desktop `play <name>.cmd` does). */
    public boolean tolerant() { return prefs.getBoolean("tolerant", true); }
    public void setTolerant(boolean v) { prefs.edit().putBoolean("tolerant", v).apply(); }

    /** Screen orientation while playing: landscape (default) | portrait | auto. */
    public String orientation() { return prefs.getString("orientation", "landscape"); }
    public void setOrientation(String v) { prefs.edit().putString("orientation", v).apply(); }

    /**
     * Performance preset. Each one is a bundle of runtime cvars on top of the
     * knobs above; "performance" is the default because a phone GPU is roughly a
     * tenth of the Xenos+CPU budget the game was tuned for.
     *
     *   performance  -- 720p guest mode, 1x scale, 8x anisotropic filtering, no
     *                   memexport readback (GPU->CPU sync stall every frame),
     *                   occlusion queries answered with a constant instead of a
     *                   GPU round-trip, vsync via FIFO (no tearing, no busy loop),
     *                   texture cache capped so it never evicts mid-level.
     *   balanced     -- like performance but real occlusion
     *                   queries (some games use them for lens flares / LOD).
     *   accuracy     -- SDK defaults (what the desktop port runs).
     */
    public String preset() { return prefs.getString("preset", "performance"); }
    public void setPreset(String v) { prefs.edit().putString("preset", v).apply(); }

    /** Frame-rate cap 0 = off. 30 halves GPU work for games that already ran at 30 on the 360. */
    public int fpsCap() { return prefs.getInt("fps_cap", 0); }
    public void setFpsCap(int v) { prefs.edit().putInt("fps_cap", v).apply(); }

    // --- the game's settings menu (TitleMenu) ------------------------------
    // commit(), not apply(): "Quit to launcher" ends the process.
    /** 60 fps in matches instead of the game's 30. */
    public boolean fps60() { return prefs.getBoolean("tb2_fps60", true); }
    public void setFps60(boolean v) {
        prefs.edit().putBoolean("tb2_fps60", v).commit();
        if (v && fpsCap() > 0 && fpsCap() < 60) prefs.edit().putInt("fps_cap", 0).commit();
    }

    public boolean msaa() { return prefs.getBoolean("tb2_msaa", false); }
    public void setMsaa(boolean v) { prefs.edit().putBoolean("tb2_msaa", v).commit(); }

    public boolean daylight() { return prefs.getBoolean("tb2_daylight", false); }
    public void setDaylight(boolean v) { prefs.edit().putBoolean("tb2_daylight", v).commit(); }

    /** Percent of the SDK's own level for the commentary (centre) channel / everything. */
    public int voiceVolume() { return prefs.getInt("tb2_voice", 100); }
    public void setVoiceVolume(int v) { prefs.edit().putInt("tb2_voice", v).commit(); }
    public int volume() { return prefs.getInt("tb2_volume", 100); }
    public void setVolume(int v) { prefs.edit().putInt("tb2_volume", v).commit(); }

    /** Clears without copying what they overwrite, and with the GPU's hierarchical depth. */
    public boolean fastClears() { return prefs.getBoolean("fast_clears", true); }
    public void setFastClears(boolean v) { prefs.edit().putBoolean("fast_clears", v).commit(); }

    /** The game's background blur (depth of field). */
    public boolean blur() { return prefs.getBoolean("tb2_blur", true); }
    public void setBlur(boolean v) { prefs.edit().putBoolean("tb2_blur", v).commit(); }

    /** Percent of full strength for the device's own motor, 0 = off. */
    public int rumble() { return prefs.getInt("rumble", 100); }
    public void setRumble(int v) { prefs.edit().putInt("rumble", v).commit(); }

    public boolean showFps() { return prefs.getBoolean("show_fps", false); }
    public void setShowFps(boolean v) { prefs.edit().putBoolean("show_fps", v).commit(); }

    /** anisotropic_override value (0 off, 2 = 2x, 3 = 4x, 4 = 8x, 5 = 16x); -2 = the preset's. */
    public int anisotropy() { return prefs.getInt("anisotropy", -2); }
    public void setAnisotropy(int v) { prefs.edit().putInt("anisotropy", v).commit(); }

    /** On-screen pad: auto (only without a physical controller) | on | off. */
    public String touchControls() { return prefs.getString("touch_controls", "auto"); }
    public void setTouchControls(String v) { prefs.edit().putString("touch_controls", v).commit(); }

    public boolean showTouchPad() {
        String v = touchControls();
        return v.equals("on") || (v.equals("auto") && !hasPhysicalGamepad());
    }

    private static boolean hasPhysicalGamepad() {
        for (int id : android.view.InputDevice.getDeviceIds()) {
            android.view.InputDevice d = android.view.InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;
            int gamepad = android.view.InputDevice.SOURCE_GAMEPAD;
            int joystick = android.view.InputDevice.SOURCE_JOYSTICK;
            if ((d.getSources() & gamepad) == gamepad && (d.getSources() & joystick) == joystick) return true;
        }
        return false;
    }

    /** Extra raw cvars (advanced): "key=value" per line. */
    public String extra() { return prefs.getString("extra", ""); }
    public void setExtra(String v) { prefs.edit().putString("extra", v == null ? "" : v).apply(); }

    public Map<String, String> asCvars() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("resolution_scale", Integer.toString(resolutionScale()));
        m.put("draw_resolution_scale_x", Integer.toString(resolutionScale()));
        m.put("draw_resolution_scale_y", Integer.toString(resolutionScale()));
        m.put("vsync", Boolean.toString(vsync()));
        m.put("vulkan_fast_clears", Boolean.toString(fastClears()));
        m.put("present_fsr_sharpness_reduction", "0");  // as sharp as it goes
        m.put("present_effect", presentEffect());
        m.put("video_mode_width", Integer.toString(videoWidth()));
        m.put("video_mode_height", Integer.toString(videoHeight()));
        m.put("present_letterbox", Boolean.toString(letterbox()));

        // --- preset bundle -------------------------------------------------
        String p = preset();
        if (!p.equals("accuracy")) {
            // no per-frame GPU->CPU copy of memexport buffers; almost no title
            // reads them back on the CPU, and the sync costs a full frame stall
            m.put("readback_memexport", "false");
            m.put("vulkan_readback_memexport", "false");
            m.put("vulkan_readback_resolve", "false");
            // texture cache: keep well under what a 4-6 GB phone can give us
            m.put("texture_cache_memory_limit_soft", "192");
            m.put("texture_cache_memory_limit_hard", "384");
            m.put("texture_cache_memory_limit_render_to_texture", "16");
            // shader compile off the render thread; skip presenting frames the
            // GPU could not finish in time instead of queueing them up
            m.put("async_shader_compilation", "true");
            // leave cores to the game while it plays on
            m.put("vulkan_pipeline_creation_threads", "3");
            m.put("vulkan_async_skip_incomplete_frames", "true");
            // present: FIFO only (mailbox/immediate keep the GPU busy rendering
            // frames the panel never shows -- pure heat on a phone)
            m.put("vulkan_allow_present_mode_immediate", "false");
            m.put("vulkan_allow_present_mode_mailbox", "false");
            m.put("vulkan_allow_present_mode_fifo_relaxed", "true");
            // log I/O on the render/guest threads is not free
            m.put("log_level", "warning");
            m.put("log_high_frequency_kernel_calls", "false");
            m.put("vulkan_log_debug_messages", "false");
            m.put("gpu_debug_markers", "false");
            // dynamic rendering: no VkRenderPass objects, fewer pipeline variants
            m.put("vulkan_dynamic_rendering", "true");
        }
        if (p.equals("performance")) {
            m.put("anisotropic_override", "4");          // 8x
            m.put("occlusion_query_enable", "false");    // constant answer, no GPU round-trip
            m.put("native_2x_msaa", "false");            // resolve 2xMSAA as 1x
            m.put("gamma_render_target_as_unorm16", "false"); // 8-bit gamma RTs: half the bandwidth
        } else if (p.equals("balanced")) {
            m.put("anisotropic_override", "4");          // 8x
        }
        if (anisotropy() != -2) m.put("anisotropic_override", Integer.toString(anisotropy()));
        m.put("env.TB2_FPS60", fps60() ? "1" : "0");
        m.put("env.TB2_MSAA", msaa() ? "1" : "0");
        m.put("env.TB2_DAYLIGHT", daylight() ? "1" : "0");
        m.put("env.TB2_BLUR", blur() ? "1" : "0");
        m.put("env.TB2_VOICE", Integer.toString(voiceVolume()));
        m.put("env.TB2_VOLUME", Integer.toString(volume()));
        m.put("env.REXPORT_TOUCH_PAD", showTouchPad() ? "1" : "0");
        if (fpsCap() > 0) m.put("env.REX_FPS_CAP", Integer.toString(fpsCap()));
        // "env.NAME=value" lines are exported as environment variables by the
        // native side (the dispatcher reads REX_HEAL_DISCOVER via getenv).
        if (tolerant()) m.put("env.REX_HEAL_DISCOVER", "1");
        for (String line : extra().split("\n")) {
            line = line.trim();
            int eq = line.indexOf('=');
            if (line.startsWith("#") || eq <= 0) continue;
            m.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
        return m;
    }

    /** Writes settings.txt for the native side. */
    public void write(Context ctx) throws IOException {
        File f = GameFiles.settingsFile(ctx);
        File parent = f.getParentFile();
        if (parent != null) parent.mkdirs();
        try (PrintWriter w = new PrintWriter(new FileWriter(f, false))) {
            w.println("# written by the rexauto Android launcher - one cvar per line");
            for (Map.Entry<String, String> e : asCvars().entrySet()) {
                w.println(e.getKey() + "=" + e.getValue());
            }
        }
    }
}
