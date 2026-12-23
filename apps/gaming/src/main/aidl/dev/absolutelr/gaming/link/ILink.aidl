package dev.absolutelr.gaming.link;

/** What LR Gaming asks of its process with shell permissions. Nothing else can be asked. */
interface ILink {
    void destroy() = 16777114; // number fixed by Shizuku
    int uid() = 1;
    String dump(String service, in String[] args) = 2;
    String read(String path) = 3;
    String run(in String[] command, int timeoutMs) = 4;
}
