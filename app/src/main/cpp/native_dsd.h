#pragma once

#include "native_pcm.h"

#include <cstdint>

inline int bit_ones(int value) {
    return __builtin_popcount(static_cast<unsigned>(value & 255));
}

inline int bit_span(const uint8_t* data, int base, int count) {
    int ones = 0;
    int i = 0;
    while (i + 8 <= count) {
        int at = base + i;
        uint64_t word = 0;
        word |= static_cast<uint64_t>(data[at]) << 0;
        word |= static_cast<uint64_t>(data[at + 1]) << 8;
        word |= static_cast<uint64_t>(data[at + 2]) << 16;
        word |= static_cast<uint64_t>(data[at + 3]) << 24;
        word |= static_cast<uint64_t>(data[at + 4]) << 32;
        word |= static_cast<uint64_t>(data[at + 5]) << 40;
        word |= static_cast<uint64_t>(data[at + 6]) << 48;
        word |= static_cast<uint64_t>(data[at + 7]) << 56;
        ones += __builtin_popcountll(word);
        i += 8;
    }
    while (i < count) {
        ones += bit_ones(data[base + i]);
        i++;
    }
    return ones;
}

inline int dsd_bytes(int trackBytes, int chunkBytes) {
    int chunk = chunkBytes < 1 ? 1 : chunkBytes;
    int budget = trackBytes < 0 ? 0 : trackBytes;
    if (budget <= chunk) return chunk;
    int slots = static_cast<int>((static_cast<int64_t>(budget) + chunk - 1) / chunk);
    return static_cast<int>(static_cast<int64_t>(slots) * chunk);
}

inline int dsd_track(int min, int rate, int channels) {
    int frame = (channels < 1 ? 1 : channels) * 2;
    int64_t rateSafe = rate < 1 ? 1 : rate;
    int64_t wanted = rateSafe * static_cast<int64_t>(frame) * 80 / 1000;
    int64_t floor = min < 0 ? 0 : static_cast<int64_t>(min);
    int64_t budget = floor > wanted ? floor : wanted;
    if (budget > INT32_MAX) budget = INT32_MAX;
    return pcm_align(static_cast<int>(budget), frame);
}

inline bool dsd_fast(int64_t bitPos, int step) {
    return step > 0 && (step & 7) == 0 && (bitPos & 7) == 0;
}

inline int dsd_ones(const uint8_t* group, int groupSize, bool interleaved, int channels, int channel, int block, int64_t bitPos, int step, int64_t blockBits) {
    if (!dsd_fast(bitPos, step) || group == nullptr || channels < 1 || blockBits <= 0) return -1;
    int64_t end = bitPos + static_cast<int64_t>(step);
    int64_t blockIndex = bitPos / blockBits;
    if (end > (blockIndex + 1) * blockBits) return -1;
    int count = step >> 3;
    int byteStart = static_cast<int>((bitPos % blockBits) >> 3);
    if (!interleaved) {
        int base = channel * block + byteStart;
        if (base < 0 || static_cast<int64_t>(base) + count > groupSize) return -1;
        return bit_span(group, base, count);
    }
    int base = byteStart * channels + channel;
    if (count > 0) {
        int last = base + (count - 1) * channels;
        if (base < 0 || last >= groupSize) return -1;
    }
    int ones = 0;
    for (int i = 0; i < count; i++) {
        ones += bit_ones(group[base + i * channels]);
    }
    return ones;
}

inline bool dsd_both(const uint8_t* group, int groupSize, bool interleaved, int block, int64_t bitPos, int step, int64_t blockBits, int* into) {
    if (into == nullptr || !dsd_fast(bitPos, step) || group == nullptr || blockBits <= 0) return false;
    int64_t end = bitPos + static_cast<int64_t>(step);
    int64_t blockIndex = bitPos / blockBits;
    if (end > (blockIndex + 1) * blockBits) return false;
    int count = step >> 3;
    int byteStart = static_cast<int>((bitPos % blockBits) >> 3);
    int left = 0;
    int right = 0;
    if (!interleaved) {
        int baseLeft = byteStart;
        int baseRight = block + byteStart;
        if (baseLeft < 0 || (count > 0 && static_cast<int64_t>(baseRight) + count > groupSize)) return false;
        left = bit_span(group, baseLeft, count);
        right = bit_span(group, baseRight, count);
    } else {
        int base = byteStart * 2;
        if (count > 0) {
            int last = base + (count - 1) * 2 + 1;
            if (base < 0 || last >= groupSize) return false;
        }
        for (int i = 0; i < count; i++) {
            int at = base + i * 2;
            left += bit_ones(group[at]);
            right += bit_ones(group[at + 1]);
        }
    }
    into[0] = left;
    into[1] = right;
    return true;
}
