package dev.absolutelr.system.link;

/** What LR System asks of its process with shell permissions. Nothing else can be asked. */
interface ILink {
    void destroy() = 16777114; // number fixed by Shizuku
    int uid() = 1;
    /** One of the orders of Orders.ALL. Returns its exit code, or -1 if it is not in the list. */
    int run(String order) = 2;
}
