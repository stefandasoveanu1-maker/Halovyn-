#pragma once

#include <cstdint>

inline int pcm_align(int bytes, int frame) {
    int size = bytes < 0 ? 0 : bytes;
    int unit = frame < 1 ? 1 : frame;
    int over = size % unit;
    if (over == 0) return size;
    return size + (unit - over);
}

inline int pcm_bytes(int min, int rate, int channels, bool lean, bool wide) {
    int channelsSafe = channels < 1 ? 1 : channels;
    int rateSafe = rate < 1 ? 1 : rate;
    int wanted;
    if (wide) {
        wanted = static_cast<int>(static_cast<int64_t>(rateSafe) * channelsSafe);
    } else {
        wanted = static_cast<int>(static_cast<int64_t>(rateSafe) * channelsSafe * 2 / 5);
    }
    int stable = min > wanted ? min : wanted;
    int budget = stable;
    if (lean) {
        int floor = min > 1024 ? min : 1024;
        int tight = static_cast<int>(static_cast<int64_t>(floor) * 2);
        budget = tight < stable ? tight : stable;
    }
    int frameUnit = (channels < 1 ? 1 : channels) * 2;
    return pcm_align(budget, frameUnit);
}

inline int pcm_frames(int trackBytes, int channels, bool lean) {
    int cap = lean ? 512 : 1024;
    int frameBytes = (channels < 1 ? 1 : channels) * 2;
    if (trackBytes <= 0) return cap;
    int room = trackBytes / frameBytes;
    if (room < 1) room = 1;
    return room < cap ? room : cap;
}

inline float pcm_clamp(float value) {
    if (value < 0.f) return 0.f;
    if (value > 1.f) return 1.f;
    return value;
}

inline void pcm_mix(float left, float right, bool mono, float* out) {
    if (out == nullptr) return;
    if (!mono) {
        out[0] = left;
        out[1] = right;
        return;
    }
    float mid = (left + right) * 0.5f;
    out[0] = mid;
    out[1] = mid;
}

inline void pcm_gain(float volume, float duck, float sleep, int balance, bool mono, float* out) {
    float level = pcm_clamp(volume) * pcm_clamp(duck) * pcm_clamp(sleep);
    float left = level;
    float right = level;
    int pan = balance;
    if (pan < -100) pan = -100;
    if (pan > 100) pan = 100;
    if (pan > 0) {
        left = level * static_cast<float>(100 - pan) / 100.f;
    } else if (pan < 0) {
        right = level * static_cast<float>(100 + pan) / 100.f;
    }
    pcm_mix(left, right, mono, out);
}

inline float pcm_volume(int choice) {
    if (choice <= 0) return 0.25f;
    if (choice == 1) return 0.5f;
    if (choice == 2) return 0.75f;
    return 1.f;
}

inline float pcm_cap(float volume) {
    float safe = volume > 0.f ? volume : 0.f;
    return safe < 0.45f ? safe : 0.45f;
}

inline int alsa_frames(int periodFrames, int periods) {
    if (periodFrames <= 0 || periods <= 0) return 0;
    return static_cast<int>(static_cast<int64_t>(periodFrames) * periods);
}

inline int alsa_ms(int frames, int rate) {
    if (frames <= 0 || rate <= 0) return 0;
    return static_cast<int>(static_cast<int64_t>(frames) * 1000 / rate);
}

inline bool alsa_fits(int bufferFrames, int periodFrames) {
    return periodFrames > 0 && bufferFrames > 0 && bufferFrames % periodFrames == 0;
}
