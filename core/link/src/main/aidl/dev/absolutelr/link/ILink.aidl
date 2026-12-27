package dev.absolutelr.link;

import android.os.ParcelFileDescriptor;

/** What LR asks of its process with shell permissions. Nothing else can be asked. */
interface ILink {
    void destroy() = 16777114; // number fixed by Shizuku
    int uid() = 1;
    /** Runs one of the orders that Orders.accepts. First line: how it ended. The rest: what it said, cut if it is long. */
    String run(in String[] order, int timeoutMs) = 2;
    /** The same, for the ones that say a lot. Null if it is not one of them. */
    ParcelFileDescriptor say(in String[] order, int timeoutMs) = 3;
    /** Every process with its memory and its processor, from /proc: only numbers and names. */
    String census() = 4;
    /** One of the files that Orders.reads. Empty if this phone does not let it be read. */
    String read(String path) = 5;

    /** Opens an app from nothing some times, one after another, and comes back to LR. What Android said of each one, one under the other. */
    String openings(String part, int times, String back) = 6;
}
