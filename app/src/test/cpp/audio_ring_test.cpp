// Host test of the Vulkan frontend's audio ring (no Android needed):
//   g++ -std=c++17 -O1 -Wall -Wextra -Werror app/src/test/cpp/audio_ring_test.cpp -o /tmp/audio_ring_test && /tmp/audio_ring_test
// (also: scripts/test.sh native)
//
// It feeds a sine wave the way a core does (one burst per video frame) and drains it the way an AAudio
// callback does (small bursts), then checks the output sample by sample: a click is a jump between two
// consecutive samples that a sine cannot make.
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <vector>

#include "../../main/cpp/audio_ring.h"

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr double kAmplitude = 12000;
// A 440 Hz sine at 12000 peaks at about 690 per sample at 48 kHz; fades add a few hundred more.
// A hard cut to zero would jump by up to the full amplitude.
constexpr int kMaxStep = 1500;

int failures = 0;

void check(bool ok, const char* what) {
    std::printf("%s  %s\n", ok ? "ok  " : "FAIL", what);
    if (!ok) ++failures;
}

struct Rig {
    AudioRing ring;
    int coreRate, deviceRate;
    double phase = 0;
    std::vector<int16_t> output;

    Rig(int core, int device) : coreRate(core), deviceRate(device) {
        ring.reset(core, device, static_cast<size_t>(core) * 2, static_cast<size_t>(core) / 40);
    }

    void feed(int frames) {
        std::vector<int16_t> buffer(static_cast<size_t>(frames) * 2);
        for (int i = 0; i < frames; ++i) {
            const auto sample = static_cast<int16_t>(kAmplitude * std::sin(phase));
            phase += 2 * kPi * 440.0 / coreRate;
            buffer[static_cast<size_t>(i) * 2] = buffer[static_cast<size_t>(i) * 2 + 1] = sample;
        }
        ring.write(buffer.data(), static_cast<size_t>(frames));
    }

    void drain(int frames, int burst = 192) {
        std::vector<int16_t> buffer(static_cast<size_t>(burst) * 2);
        for (int done = 0; done < frames; done += burst) {
            ring.render(buffer.data(), burst);
            output.insert(output.end(), buffer.begin(), buffer.end());
        }
    }

    double credit = 0;

    // The host keeps about three video frames of sound queued before it lets the core run on.
    void prime() {
        for (int i = 0; i < 3; ++i) feed(coreRate / 60);
    }

    // One core frame (1/60 s) of sound in, one video frame of callbacks out.
    void play(int videoFrames) {
        for (int f = 0; f < videoFrames; ++f) {
            feed(coreRate / 60);
            credit += deviceRate / 60.0;
            while (credit >= 192) {
                drain(192);
                credit -= 192;
            }
        }
    }

    int maxStep(size_t from = 0) const {
        // Left channel only (both are identical): even indices of the interleaved output.
        int worst = 0;
        for (size_t i = from * 2 + 2; i < output.size(); i += 2) {
            worst = std::max(worst, std::abs(output[i] - output[i - 2]));
        }
        return worst;
    }
};

}  // namespace

int main() {
    {
        Rig rig(48000, 48000);
        rig.prime();
        rig.play(120);
        // Skip the start-up (the first callbacks find nothing to play).
        check(rig.ring.underruns() == 0, "steady feed: no underrun");
        check(rig.maxStep(2000) < kMaxStep, "steady feed: no click");
    }
    {
        Rig rig(32000, 48000);
        rig.prime();
        rig.play(120);
        check(rig.ring.underruns() == 0, "32 kHz core on a 48 kHz device: no underrun");
        check(rig.maxStep(2000) < kMaxStep, "32 kHz core on a 48 kHz device: no click");
    }
    {
        // The core stalls for 100 ms (a shader compile, a slow frame), then catches up.
        Rig rig(48000, 48000);
        rig.prime();
        rig.play(60);
        const size_t before = rig.output.size();
        rig.drain(4800);  // nothing fed for 100 ms
        check(rig.ring.underruns() == 1, "stall: exactly one underrun, not a burst of small ones");
        rig.play(60);
        check(rig.maxStep(2000) < kMaxStep, "stall and recovery: no click anywhere");
        // Silence must be real silence, not residual noise, once the fade is over.
        bool silent = true;
        // The queue (about 50 ms) plays out first; the last 20 ms of the 100 ms hole are well past it.
        const size_t end = before + 4800 * 2;
        for (size_t i = end - 1920; i < end; ++i) silent = silent && rig.output[i] == 0;
        check(silent, "stall: silent until refilled");
        check(rig.ring.silentFrames() > 3000, "stall: silent frames counted");
    }
    {
        // The core runs a little slow: every few frames a frame arrives late by a few ms.
        Rig rig(48000, 48000);
        rig.prime();
        rig.play(30);
        int stutters = 0;
        for (int f = 0; f < 120; ++f) {
            if (f % 7 == 3) {
                rig.drain(960);  // a 20 ms hole: late frame
                ++stutters;
            }
            rig.play(1);
        }
        check(rig.ring.underruns() <= static_cast<uint64_t>(stutters), "slow core: at most one underrun per late frame");
        check(rig.maxStep(2000) < kMaxStep, "slow core: no click");
    }
    {
        // flush(), used when the sound is switched off and on, drops the queue without a click.
        Rig rig(48000, 48000);
        rig.prime();
        rig.play(30);
        rig.feed(4000);
        rig.ring.flush();
        rig.drain(960);
        rig.play(30);
        check(rig.maxStep(2000) < kMaxStep, "flush: no click");
    }
    {
        AudioRing ring;
        ring.reset(48000, 48000, 1000, 100);
        std::vector<int16_t> samples(2400, 1);
        check(ring.write(samples.data(), 1200) == 1000, "full ring accepts only what fits");
        check(ring.droppedFrames() == 200, "dropped frames counted");
    }
    std::printf(failures == 0 ? "all passed\n" : "%d FAILED\n", failures);
    return failures == 0 ? 0 : 1;
}
