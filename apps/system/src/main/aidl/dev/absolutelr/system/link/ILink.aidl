package dev.absolutelr.system.link;

/** What LR System asks of its process with shell permissions. Nothing else can be asked. */
interface ILink {
    void destroy() = 16777114; // number fixed by Shizuku
    int uid() = 1;
    /** One of the orders that Orders.accepts. Returns its exit code, or -1 if it is not one of them. */
    int run(String order) = 2;
    /** What the recorder of Xiaomi has running, as Awake writes it. Empty if it could not be read. */
    String recorder() = 3;
}
