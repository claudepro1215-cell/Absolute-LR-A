// Working memory of one thread, shared by the stages of a tile.
//
// Merging, cleaning, sharpening and colouring a tile need dozens of planes each, but never at the same time. If every stage kept its own,
// a phone with eight cores would hold them all eight times. Here each stage borrows what it needs and gives it back when it ends.
#pragma once

#include <cstddef>
#include <utility>
#include <vector>

namespace lrf {

class Shelf {
public:
    /**
     * A buffer of n floats with whatever was left in it. Only one of about that size is taken: a line must not carry a whole plane away.
     * One that is a little short is replaced, so that their number does not grow when the tiles do not measure the same.
     */
    std::vector<float> take(size_t n) {
        size_t fit = free_.size(), near = free_.size();
        for (size_t i = 0; i < free_.size(); ++i) {
            const size_t c = free_[i].capacity();
            if (c >= n && c <= n + n / 2 + 256) { if (fit == free_.size() || c < free_[fit].capacity()) fit = i; }
            else if (c < n && c + c / 2 >= n) near = i;
        }
        std::vector<float> v;
        const size_t one = fit < free_.size() ? fit : near;
        if (one < free_.size()) { v = std::move(free_[one]); if (one + 1 < free_.size()) free_[one] = std::move(free_.back()); free_.pop_back(); }
        if (v.capacity() < n) std::vector<float>().swap(v);   // growing would copy what nobody wants
        v.resize(n);
        return v;
    }
    void give(std::vector<float>&& v) { if (v.capacity()) free_.push_back(std::move(v)); }
    void clear() { std::vector<std::vector<float>>().swap(free_); }

    /** The one of this thread. It is emptied when the photo ends (see ShelfOf). */
    static Shelf& mine() { thread_local Shelf own; Shelf* s = current(); return s ? *s : own; }
    static Shelf*& current() { thread_local Shelf* c = nullptr; return c; }

private:
    std::vector<std::vector<float>> free_;
};

/** While it lives, what this thread borrows comes from [s], which belongs to the photo and disappears with it. */
struct ShelfOf {
    Shelf* before;
    explicit ShelfOf(Shelf& s) : before(Shelf::current()) { Shelf::current() = &s; }
    ~ShelfOf() { Shelf::current() = before; }
    ShelfOf(const ShelfOf&) = delete;
    ShelfOf& operator=(const ShelfOf&) = delete;
};

/** A borrowed buffer: it goes back by itself. */
struct Buf {
    std::vector<float> v;
    explicit Buf(size_t n) : v(Shelf::mine().take(n)) {}
    ~Buf() { Shelf::mine().give(std::move(v)); }
    Buf(const Buf&) = delete;
    Buf& operator=(const Buf&) = delete;
    float* data() { return v.data(); }
    size_t size() const { return v.size(); }
    float& operator[](size_t i) { return v[i]; }
    const float& operator[](size_t i) const { return v[i]; }
    operator std::vector<float>&() { return v; }
};

}  // namespace lrf
