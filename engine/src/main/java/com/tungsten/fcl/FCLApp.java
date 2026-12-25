package com.tungsten.fcl;

import android.app.Activity;
import android.content.Context;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

/** What the reused engine classes ask of their application. Same name as upstream's, because they import it. */
public final class FCLApp {
    private static Context context;
    private static WeakReference<Activity> activity = new WeakReference<>(null);

    private FCLApp() {
    }

    public static void attach(Activity current) {
        context = current.getApplicationContext();
        activity = new WeakReference<>(current);
    }

    public static Context getAppContext() {
        return context;
    }

    @Nullable
    public static Activity getActivity() {
        return activity.get();
    }
}
