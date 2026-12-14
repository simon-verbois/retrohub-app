// Single-producer, single-consumer audio ring of the Vulkan frontend.
//
// The emulation thread writes the core's samples (write); the audio callback reads them (render),
// resampling when the device does not run at the core's rate. The class is header-only and free of
// Android calls so that audio_ring_test.cpp can run it on the host.
//
// What it does on top of a plain ring:
//  * When the ring runs dry, the last sample fades out instead of dropping to zero (a step to zero is
//    an audible click) and the output stays silent until a little sound is queued again, instead of
//    chopping the sound into many tiny gaps (the "crackle" of a core that runs slightly too slowly).
//    It then fades back in.
//  * It counts underruns, silent frames and the lowest queue level, for the reports.
#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <vector>

class AudioRing {
public:
    // Frames of the fade out / fade in around an underrun (1 ms at 48 kHz).
    static constexpr int kFadeFrames = 48;

    // Not thread-safe: call before the stream starts.
    void reset(int coreRate, int deviceRate, size_t capacityFrames, size_t rebufferFrames) {
        step_ = deviceRate == coreRate ? 1.0 : static_cast<double>(coreRate) / deviceRate;
        capacity_ = capacityFrames;
        rebufferFrames_ = rebufferFrames;
        ring_.assign(capacityFrames * 2, 0);
        write_ = 0;
        read_ = 0;
        position_ = 0;
        rebuffering_ = true;
        playedOnce_ = false;
        fadeIn_ = 0;
        lastLeft_ = lastRight_ = 0;
        flush_ = false;
        underruns_ = 0;
        silentFrames_ = 0;
        droppedFrames_ = 0;
        lowWater_ = UINT64_MAX;
    }

    // Emulation thread. Returns the frames accepted; the rest is dropped when the ring is full.
    size_t write(const int16_t* samples, size_t frames) {
        const uint64_t write = write_.load(std::memory_order_relaxed);
        const uint64_t read = read_.load(std::memory_order_acquire);
        const size_t room = capacity_ - static_cast<size_t>(write - read);
        const size_t count = std::min(frames, room);
        for (size_t i = 0; i < count; ++i) {
            const size_t slot = static_cast<size_t>((write + i) % capacity_) * 2;
            ring_[slot] = samples[i * 2];
            ring_[slot + 1] = samples[i * 2 + 1];
        }
        write_.store(write + count, std::memory_order_release);
        if (count < frames) droppedFrames_.fetch_add(frames - count, std::memory_order_relaxed);
        return count;
    }

    // Frames waiting to be played.
    uint64_t queued() const { return write_.load(std::memory_order_acquire) - read_.load(std::memory_order_acquire); }

    // Any thread: the next render() throws away what is queued and waits for fresh sound.
    void flush() { flush_.store(true, std::memory_order_release); }

    // Audio callback. Always fills `frames` frames.
    void render(int16_t* out, int32_t frames) {
        const uint64_t write = write_.load(std::memory_order_acquire);
        uint64_t read = read_.load(std::memory_order_relaxed);
        if (flush_.exchange(false, std::memory_order_acq_rel)) {
            read = write;
            read_.store(read, std::memory_order_release);
            position_ = 0;
            rebuffering_ = true;
        }
        if (rebuffering_) {
            if (write - read < rebufferFrames_) {
                std::fill(out, out + static_cast<size_t>(frames) * 2, int16_t{0});
                if (playedOnce_) silentFrames_.fetch_add(frames, std::memory_order_relaxed);
                lowWater_.store(std::min<uint64_t>(lowWater_.load(std::memory_order_relaxed), write - read), std::memory_order_relaxed);
                return;
            }
            rebuffering_ = false;
            fadeIn_ = kFadeFrames;
        }

        int32_t i = 0;
        for (; i < frames; ++i) {
            const uint64_t whole = read + static_cast<uint64_t>(position_);
            if (whole + 1 >= write) break;
            const double fraction = position_ - std::floor(position_);
            const size_t a = static_cast<size_t>(whole % capacity_) * 2;
            const size_t b = static_cast<size_t>((whole + 1) % capacity_) * 2;
            double left = ring_[a] + (ring_[b] - ring_[a]) * fraction;
            double right = ring_[a + 1] + (ring_[b + 1] - ring_[a + 1]) * fraction;
            if (fadeIn_ > 0) {
                const double gain = 1.0 - static_cast<double>(fadeIn_) / kFadeFrames;
                left *= gain;
                right *= gain;
                --fadeIn_;
            }
            lastLeft_ = static_cast<int16_t>(left);
            lastRight_ = static_cast<int16_t>(right);
            out[i * 2] = lastLeft_;
            out[i * 2 + 1] = lastRight_;
            position_ += step_;
        }

        if (i < frames) {
            // Underrun: let the last sample die away, then stay silent until the ring has refilled.
            for (int32_t j = i, k = 0; j < frames; ++j, ++k) {
                const double gain = k < kFadeFrames ? 1.0 - static_cast<double>(k + 1) / kFadeFrames : 0.0;
                out[j * 2] = static_cast<int16_t>(lastLeft_ * gain);
                out[j * 2 + 1] = static_cast<int16_t>(lastRight_ * gain);
            }
            lastLeft_ = lastRight_ = 0;
            if (playedOnce_) {
                underruns_.fetch_add(1, std::memory_order_relaxed);
                silentFrames_.fetch_add(frames - i, std::memory_order_relaxed);
            }
            rebuffering_ = true;
            position_ = 0;
            read_.store(write, std::memory_order_release);
            lowWater_.store(0, std::memory_order_relaxed);
            return;
        }

        playedOnce_ = true;
        const uint64_t consumed = static_cast<uint64_t>(position_);
        position_ -= static_cast<double>(consumed);
        read_.store(read + consumed, std::memory_order_release);
        lowWater_.store(std::min<uint64_t>(lowWater_.load(std::memory_order_relaxed), write - (read + consumed)), std::memory_order_relaxed);
    }

    uint64_t underruns() const { return underruns_.load(std::memory_order_relaxed); }
    uint64_t silentFrames() const { return silentFrames_.load(std::memory_order_relaxed); }
    uint64_t droppedFrames() const { return droppedFrames_.load(std::memory_order_relaxed); }

    // Lowest number of queued frames seen by the callback since the last call (0 if it ran dry).
    uint64_t takeLowWater() {
        const uint64_t value = lowWater_.exchange(UINT64_MAX, std::memory_order_relaxed);
        return value == UINT64_MAX ? 0 : value;
    }

private:
    std::vector<int16_t> ring_;
    size_t capacity_ = 1;
    size_t rebufferFrames_ = 0;
    double step_ = 1.0;
    std::atomic<uint64_t> write_{0}, read_{0};
    std::atomic<bool> flush_{false};
    // Owned by the audio callback.
    double position_ = 0;
    bool rebuffering_ = true;
    bool playedOnce_ = false;
    int fadeIn_ = 0;
    int16_t lastLeft_ = 0, lastRight_ = 0;
    std::atomic<uint64_t> underruns_{0}, silentFrames_{0}, droppedFrames_{0};
    std::atomic<uint64_t> lowWater_{UINT64_MAX};
};
