#include "native_rules.h"

#include <cstdio>
#include <cstdlib>
#include <cmath>

static int fails = 0;

static void check(bool ok, const char* name) {
    if (ok) return;
    std::fprintf(stderr, "FAIL %s\n", name);
    ++fails;
}

int main() {
    HeardMark started = heard_advance(0, 0, 0, 1000, true);
    check(started.heard == 0 && started.anchor == 1000, "pornirea fixeaza ancora");
    HeardMark tick = heard_advance(started.heard, started.carry, started.anchor, 2500, true);
    check(tick.heard == 1 && tick.carry == 500, "primul tick");
    HeardMark paused = heard_advance(tick.heard, tick.carry, tick.anchor, 4000, false);
    check(paused.heard == 3 && paused.anchor == 0, "pauza inchide intervalul");
    HeardMark again = heard_advance(paused.heard, paused.carry, paused.anchor, 9000, true);
    check(again.heard == 3 && again.anchor == 9000, "reluarea nu numara pauza");
    HeardMark held = heard_advance(0, 0, 0, 1000, true);
    HeardMark late = heard_advance(held.heard, held.carry, held.anchor, 1000 + 90000, true);
    check(late.heard == 90 && late.carry == 0 && late.anchor == 91000, "tick intarziat");
    HeardMark back = heard_advance(5, 100, 5000, 4000, true);
    check(back.heard == 5 && back.carry == 100 && back.anchor == 4000, "delta negativ nu da timpul inapoi");

    int64_t start = 5000000;
    int64_t end = sleep_until(start, 15);
    check(end == start + 15LL * 60000LL, "termen");
    check(sleep_minutes(end, start + 30000) == 15, "minute ramase");
    check(!sleep_due(end, start + 14LL * 60000LL) && sleep_due(end, end), "sfarsit");
    check(sleep_gain(end, end - 10000, true) == 0.5f, "estompare");
    check(sleep_gain(end, end - 30000, true) == 1.0f, "inainte de estompare");
    check(sleep_gain(end, end + 1000, true) == 0.15f, "pragul de jos");
    check(!sleep_fading(end, start, false) && sleep_until(start, 0) == 0, "oprit");

    check(queue_after(0, 2, 0) == 1, "dupa prima");
    check(queue_after(1, 2, 0) == -1, "ultima opreste");
    check(queue_after(1, 2, 1) == 0, "repetare lista");
    check(queue_after(0, 2, 2) == 1, "nu reia aceeasi");
    check(queue_after(0, 1, 2) == 0, "o singura piesa");
    check(queue_skip(0, 3, 1) == 1, "inainte");
    check(queue_skip(0, 3, -1) == 2, "inapoi de la prima");
    check(queue_skip(1, 3, -1) == 0, "inapoi");

    check(mix_start(5000, 6000) && mix_start(6000, 6000), "fereastra");
    check(!mix_start(9000, 6000) && !mix_start(249, 6000) && !mix_start(250, 499), "asteapta");
    check(mix_next(0, 2, 0) == 1 && mix_next(1, 2, 0) == -1, "amestec urmator");
    check(mix_next(1, 2, 1) == 0 && mix_next(0, 1, 0) == -1 && mix_next(0, 1, 1) == 0, "capete");

    float out = 0.f;
    float in = 0.f;
    fade_gains(0.f, out, in);
    check(out == 1.f && in == 0.f, "inceputul curbei");
    fade_gains(1.f, out, in);
    check(std::fabs(out) < 0.00001f && std::fabs(in - 1.f) < 0.00001f, "sfarsitul curbei");
    fade_gains(0.5f, out, in);
    check(std::fabs((out * out + in * in) - 1.f) < 0.0001f, "putere egala");

    PulseOut pulse = pulse_out(0, 0, 1000, 2500, true, end, true);
    check(pulse.heard == 1 && pulse.carry == 500 && pulse.anchor == 2500, "pulsul numara o data");
    check((pulse.flags & 1) == 0 && (pulse.flags & 2) == 0 && pulse.gain == 1.f, "pulsul nu estompeaza devreme");
    PulseOut due = pulse_out(0, 0, 0, end, false, end, true);
    check((due.flags & 2) != 0 && due.gain == 0.15f, "pulsul vede sfarsitul");

    if (fails != 0) {
        std::fprintf(stderr, "%d verificari au cazut\n", fails);
        return 1;
    }
    std::printf("native rules ok\n");
    return 0;
}
