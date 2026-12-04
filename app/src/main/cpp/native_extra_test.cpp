#include "native_pcm.h"
#include "native_dsd.h"

#include <cstdio>
#include <cstdint>

static int fails = 0;

static void check(bool ok, const char* name) {
    if (ok) return;
    std::fprintf(stderr, "FAIL %s\n", name);
    ++fails;
}

int main() {
    check(pcm_bytes(1000, 44100, 2, false, false) == 35280, "buffer");
    check(pcm_bytes(1000, 44100, 2, true, false) == 2048, "buffer scurt");
    check(pcm_bytes(4096, 44100, 2, false, false) == 35280, "stabil");
    check(pcm_bytes(4096, 44100, 2, true, false) == 8192, "strans");
    check(pcm_bytes(1000, 44100, 2, false, true) == 88200, "pista lunga");
    check(pcm_bytes(0, 3, 1, false, false) == 2, "cadru mic");
    check(pcm_align(101, 4) == 104, "aliniere");
    check(pcm_frames(88200, 2, false) == 1024, "pcm mare");
    check(pcm_frames(8192, 2, true) == 512, "pcm strans");
    check(pcm_frames(1024, 2, false) == 256, "pcm mic");

    float ears[2] = { -1.f, -1.f };
    pcm_mix(0.2f, 0.8f, false, ears);
    check(ears[0] == 0.2f && ears[1] == 0.8f, "stereo");
    pcm_mix(0.2f, 0.8f, true, ears);
    check(ears[0] == 0.5f && ears[1] == 0.5f, "mono");
    pcm_gain(0.5f, 1.f, 1.f, 0, false, ears);
    check(ears[0] == 0.5f && ears[1] == 0.5f, "volum");
    pcm_gain(1.f, 0.3f, 1.f, 0, false, ears);
    check(ears[0] == 0.3f && ears[1] == 0.3f, "atenuare");
    pcm_gain(1.f, 1.f, 0.5f, 0, false, ears);
    check(ears[0] == 0.5f && ears[1] == 0.5f, "fade");
    pcm_gain(1.f, 1.f, 1.f, 100, false, ears);
    check(ears[0] == 0.f && ears[1] == 1.f, "balans dreapta");
    pcm_gain(1.f, 1.f, 1.f, -100, false, ears);
    check(ears[0] == 1.f && ears[1] == 0.f, "balans stanga");
    pcm_gain(2.f, -1.f, 4.f, 200, true, ears);
    check(ears[0] == 0.f && ears[1] == 0.f, "limite");

    check(pcm_volume(0) == 0.25f && pcm_volume(1) == 0.5f && pcm_volume(2) == 0.75f && pcm_volume(3) == 1.f, "trepte");
    check(pcm_cap(0.9f) == 0.45f && pcm_cap(0.2f) == 0.2f && pcm_cap(-1.f) == 0.f, "difuzor");
    check(alsa_frames(256, 2) == 512 && alsa_ms(512, 44100) == 11 && alsa_fits(512, 256), "alsa jos");
    check(alsa_ms(alsa_frames(1024, 4), 44100) == 92, "alsa birou");
    check(!alsa_fits(100, 0) && alsa_frames(0, 2) == 0 && alsa_ms(10, 0) == 0, "alsa oprit");

    check(bit_ones(0) == 0 && bit_ones(255) == 8 && bit_ones(0xA5) == 4, "biti");
    uint8_t eight[] = { 0xFF, 0xFF, 0xFF, 0xFF, 0x0F, 0x0F, 0x0F, 0x0F, 0x01 };
    check(bit_span(eight, 0, 8) == 48 && bit_span(eight, 0, 9) == 49, "popcnt");
    check(dsd_track(0, 44100, 2) == 14112 && dsd_track(20000, 44100, 2) == 20000, "buffer dsd");
    check(dsd_bytes(88200, 4096) == 90112 && dsd_bytes(8192, 2048) == 8192, "octeti dsd");
    check(dsd_fast(0, 64) && !dsd_fast(1, 64) && !dsd_fast(0, 100), "aliniat dsd");

    uint8_t block[] = { 0xFF, 0x0F, 0x00, 0x00 };
    check(dsd_ones(block, 4, false, 1, 0, 4, 0, 16, 32) == 12, "dsd octet");
    check(dsd_ones(block, 4, false, 1, 0, 4, 0, 64, 32) == -1, "peste bloc");
    uint8_t pair[] = { 0xFF, 0x00, 0x0F, 0x00 };
    check(dsd_ones(pair, 4, true, 2, 0, 2, 0, 16, 16) == 12, "dsd intercalat");
    int both[2] = { -1, -1 };
    check(dsd_both(pair, 4, true, 2, 0, 16, 16, both) && both[0] == 12 && both[1] == 0, "pereche");
    uint8_t planar[] = { 0xFF, 0x0F, 0x00, 0x00, 0x0F, 0x00, 0x00, 0x00 };
    check(dsd_both(planar, 8, false, 4, 0, 16, 32, both) && both[0] == 12 && both[1] == 4, "planar");
    check(!dsd_both(nullptr, 4, true, 2, 0, 16, 16, both) && dsd_ones(nullptr, 4, false, 1, 0, 4, 0, 16, 32) == -1, "lipsa");

    if (fails != 0) return 1;
    std::puts("native extra ok");
    return 0;
}
