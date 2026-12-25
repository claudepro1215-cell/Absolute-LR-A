package dev.absolutelr.mc.engine

import androidx.annotation.Keep

/** Reads the timestamps that lr_frames.c leaves for every presented frame. Lives in libpojavexec. */
@Keep
object FrameTrace {
    /** Copies what is new into [out] and returns how many; [lost] gets the frames that were overwritten before being read. */
    @JvmStatic
    external fun drain(out: LongArray, lost: LongArray): Int
}
