package com.tungsten.fcl.control.keyboard;

/** Upstream closes its own text box here before SDL opens another. This app has none: text always goes through SDL or GLFW. */
public final class TouchCharInput {
    private TouchCharInput() {
    }

    public static void disableActiveInput() {
    }
}
