#pragma once

#include <cstdint>
#include <cmath>
#include <cstring>

inline int queue_after(int index, int count, int repeat) {
    if (count <= 0 || index < 0 || index >= count) return -1;
    if (count > 1 && repeat == 2) repeat = 0;
    if (repeat == 2) return index;
    int next = index + 1;
    if (next < count) return next;
    if (repeat == 1) return 0;
    return -1;
}

inline int queue_skip(int index, int count, int direction) {
    if (count <= 0) return -1;
    if (count == 1) return 0;
    if (index < 0 || index >= count) index = 0;
    int next = index + (direction < 0 ? -1 : 1);
    if (next < 0) return count - 1;
    if (next >= count) return 0;
    return next;
}

inline bool mix_start(int left, int window) {
    if (window < 500 || left < 250) return false;
    return left <= window;
}

inline int mix_next(int index, int count, int repeat) {
    if (count <= 0 || index < 0 || index >= count) return -1;
    if (repeat == 2) return index;
    if (count == 1) return repeat == 0 ? -1 : 0;
    int next = index + 1;
    if (next < count) return next;
    if (repeat == 1) return 0;
    return -1;
}

inline int64_t sleep_until(int64_t now, int minutes) {
    if (minutes <= 0) return 0;
    int64_t start = now < 0 ? 0 : now;
    return start + static_cast<int64_t>(minutes) * 60000LL;
}

inline bool sleep_due(int64_t until, int64_t now) {
    return until > 0 && now >= until;
}

inline bool sleep_fading(int64_t until, int64_t now, bool quiet) {
    return quiet && until > 0 && until - now < 20000;
}

inline float sleep_gain(int64_t until, int64_t now, bool quiet) {
    if (!sleep_fading(until, now, quiet)) return 1.0f;
    float gain = static_cast<float>(until - now) / 20000.0f;
    return gain < 0.15f ? 0.15f : gain;
}

inline int sleep_minutes(int64_t until, int64_t now) {
    if (until <= 0) return 0;
    int64_t left = until - now;
    if (left <= 0) return 0;
    return static_cast<int>((left + 59999LL) / 60000LL);
}

struct HeardMark {
    int heard;
    int64_t carry;
    int64_t anchor;
};

inline void heard_add(int& heard, int64_t& carry, int64_t delta) {
    if (delta <= 0) return;
    carry += delta;
    int gained = static_cast<int>(carry / 1000LL);
    if (gained > 0) {
        carry -= static_cast<int64_t>(gained) * 1000LL;
        heard += gained;
    }
}

inline HeardMark heard_advance(int heard, int64_t carry, int64_t anchor, int64_t now, bool playing) {
    HeardMark mark{heard, carry, 0};
    if (!playing) {
        if (anchor != 0) heard_add(mark.heard, mark.carry, now - anchor);
        return mark;
    }
    if (anchor == 0) {
        mark.anchor = now;
        return mark;
    }
    heard_add(mark.heard, mark.carry, now - anchor);
    mark.anchor = now;
    return mark;
}

inline void fade_gains(float t, float& out, float& in) {
    if (t < 0.f) t = 0.f;
    if (t > 1.f) t = 1.f;
    double angle = static_cast<double>(t) * 1.5707963267948966;
    out = static_cast<float>(std::cos(angle));
    in = static_cast<float>(std::sin(angle));
}

inline uint64_t fade_packed(float t) {
    float out;
    float in;
    fade_gains(t, out, in);
    uint32_t left;
    uint32_t right;
    std::memcpy(&left, &out, 4);
    std::memcpy(&right, &in, 4);
    return static_cast<uint64_t>(left) | (static_cast<uint64_t>(right) << 32);
}

struct PulseOut {
    int32_t heard;
    int32_t pad;
    int64_t carry;
    int64_t anchor;
    int32_t flags;
    float gain;
};

inline PulseOut pulse_out(int heard, int64_t carry, int64_t anchor, int64_t now, bool playing, int64_t until, bool quiet) {
    HeardMark mark = heard_advance(heard, carry, anchor, now, playing);
    PulseOut out{};
    out.heard = mark.heard;
    out.carry = mark.carry;
    out.anchor = mark.anchor;
    if (sleep_fading(until, now, quiet)) out.flags |= 1;
    if (sleep_due(until, now)) out.flags |= 2;
    out.gain = sleep_gain(until, now, quiet);
    return out;
}
