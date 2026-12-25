package com.tungsten.fclauncher.bridge;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;

import com.tungsten.fcl.FCLApp;

/**
 * Bridge between the native code and the app. The package and the names are fixed by the native side
 * (libfcl, libpojavexec, libpojavexec_awt), which finds them by name; the class itself is Absolute LR's and has none of
 * upstream's interface in it.
 */
@Keep
public final class FCLBridge {
    public static final int CursorEnabled = 1;
    public static final int CursorDisabled = 0;

    /** Called from threads of the game: the implementation decides where to go. */
    public interface Listener {
        void onLog(String text);

        void onCursor(boolean grabbed);

        void onExit(int code);
    }

    static {
        System.loadLibrary("fcl");
        System.loadLibrary("pojavexec_awt");
    }

    private final Listener listener;

    public FCLBridge(Listener listener) {
        this.listener = listener;
    }

    public native int redirectStdio(String path);

    public native int chdir(String path);

    public native void setenv(String key, String value);

    public native long dlopen(String path);

    public native void setLdLibraryPath(String path);

    public native void setupExitTrap(FCLBridge bridge);

    public static native void initializeHooks();

    public static native long getJavaVMPointer();

    @Nullable
    public static native String jObjectToString(@Nullable Object object);

    public static native void nativeClipboardReceived(String data, String mimeTypeSub);

    // ---- Called from native code or from the game ----

    @Keep
    public void receiveLog(String text) {
        listener.onLog(text);
    }

    @Keep
    public void onExit(int code) {
        listener.onExit(code);
    }

    public void setCursorMode(int mode) {
        listener.onCursor(mode == CursorDisabled);
    }

    @Keep
    public static void openLink(String link) {
        Activity activity = FCLApp.getActivity();
        // Only web pages: a mod must not be able to open files or other apps through here.
        if (activity == null || link == null || !(link.startsWith("https://") || link.startsWith("http://"))) return;
        activity.runOnUiThread(() -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
            } catch (ActivityNotFoundException e) {
                Log.w("LR-engine", "No hay navegador para abrir el enlace");
            }
        });
    }

    @Keep
    public static void querySystemClipboard() {
        Activity activity = FCLApp.getActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            ClipData clip = clipboard().getPrimaryClip();
            CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
            nativeClipboardReceived(text == null ? null : text.toString(), text == null ? null : "plain");
        });
    }

    @Keep
    public static void putClipboardData(String data, String mimeType) {
        Activity activity = FCLApp.getActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> clipboard().setPrimaryClip(ClipData.newPlainText("Minecraft", data)));
    }

    private static ClipboardManager clipboard() {
        return (ClipboardManager) FCLApp.getAppContext().getSystemService(Context.CLIPBOARD_SERVICE);
    }
}
