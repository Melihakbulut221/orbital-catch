#include "audio.hpp"

#import <AudioToolbox/AudioToolbox.h>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>

namespace spacex {

namespace {
constexpr double kSampleRate = 44100.0;
constexpr int kNumBuffers = 3;
constexpr int kFramesPerBuffer = 1024;
} // namespace

struct ProceduralAudio::Impl {
    AudioQueueRef queue = nullptr;
    AudioQueueBufferRef buffers[kNumBuffers] = {nullptr, nullptr, nullptr};
    bool running = false;

    std::atomic<float> engineIntensity{0.0f};
    std::atomic<float> engineBass{0.5f};
    std::atomic<float> rcsIntensity{0.0f};
    std::atomic<float> windIntensity{0.0f};
    std::atomic<float> hydraulicIntensity{0.0f};
    std::atomic<bool> muted{false};

    // One-shot trigger counters
    std::atomic<int> explosionTrigger{0};
    std::atomic<int> catchTrigger{0};
    std::atomic<int> touchdownTrigger{0};
    std::atomic<int> ignitionTrigger{0};

    // Audio-thread DSP state
    uint32_t rngState = 0x12345678u;
    float brownLP = 0.0f;
    float engineLP = 0.0f;
    float prevWhite = 0.0f;
    float rumblePhase = 0.0f;
    float hydraulicPhase = 0.0f;

    float explosionEnv = 0.0f;
    float catchEnv = 0.0f;
    float catchPhase = 0.0f;
    float touchdownEnv = 0.0f;
    float ignitionEnv = 0.0f;

    int seenExplosion = 0;
    int seenCatch = 0;
    int seenTouchdown = 0;
    int seenIgnition = 0;

    inline float nextNoise() {
        rngState = rngState * 1664525u + 1013904223u;
        return (static_cast<float>(rngState >> 8) / 8388608.0f) - 1.0f;
    }

    static void audioCallback(void* userData, AudioQueueRef aq, AudioQueueBufferRef buf) {
        auto* self = static_cast<Impl*>(userData);
        if (!self->running) return;

        int16_t* out = static_cast<int16_t*>(buf->mAudioData);
        int frames = kFramesPerBuffer;

        if (self->muted.load()) {
            std::memset(out, 0, frames * sizeof(int16_t));
            buf->mAudioDataByteSize = frames * sizeof(int16_t);
            AudioQueueEnqueueBuffer(aq, buf, 0, nullptr);
            return;
        }

        // Check one-shot triggers
        int exT = self->explosionTrigger.load();
        if (exT != self->seenExplosion) { self->seenExplosion = exT; self->explosionEnv = 1.0f; }
        int caT = self->catchTrigger.load();
        if (caT != self->seenCatch) { self->seenCatch = caT; self->catchEnv = 1.0f; self->catchPhase = 0.0f; }
        int tdT = self->touchdownTrigger.load();
        if (tdT != self->seenTouchdown) { self->seenTouchdown = tdT; self->touchdownEnv = 1.0f; }
        int igT = self->ignitionTrigger.load();
        if (igT != self->seenIgnition) { self->seenIgnition = igT; self->ignitionEnv = 1.0f; }

        float eng = self->engineIntensity.load();
        float bass = self->engineBass.load();
        float rcs = self->rcsIntensity.load();
        float wind = self->windIntensity.load();
        float hyd = self->hydraulicIntensity.load();

        for (int i = 0; i < frames; ++i) {
            float white = self->nextNoise();
            // Brown-ish low-passed noise for deep Raptor roar
            self->brownLP += (white - self->brownLP) * 0.032f;
            self->engineLP += (white - self->engineLP) * 0.14f;
            float highPass = white - self->prevWhite;
            self->prevWhite = white;

            float sample = 0.0f;

            // 1. Raptor / Merlin Engine Roar + Supersonic Crackle!
            if (eng > 0.005f) {
                self->rumblePhase += static_cast<float>(2.0 * kPi * (42.0 + 26.0 * eng) / kSampleRate);
                if (self->rumblePhase > 6.283185f) self->rumblePhase -= 6.283185f;
                float sub = std::sin(self->rumblePhase) * 0.25f * bass;
                // Supersonic rocket acoustic crackle (nonlinear bursts!)
                float crackle = (std::abs(white) > 0.965f) ? (white * 0.65f * bass) : 0.0f;
                sample += (self->brownLP * 2.1f + self->engineLP * 0.75f + sub + crackle) * eng * 0.62f;
            }

            // 2. Cold-Gas Nitrogen RCS Hiss
            if (rcs > 0.05f) {
                sample += highPass * rcs * 0.11f;
            }

            // 3. Atmospheric Descent Wind
            if (wind > 0.05f) {
                sample += self->engineLP * wind * 0.08f;
            }

            // 4. Mechazilla Chopsticks Hydraulic Servo Hum
            if (hyd > 0.05f) {
                self->hydraulicPhase += static_cast<float>(2.0 * kPi * 115.0 / kSampleRate);
                if (self->hydraulicPhase > 6.283185f) self->hydraulicPhase -= 6.283185f;
                sample += (std::sin(self->hydraulicPhase) * 0.5f + std::sin(self->hydraulicPhase * 2.0f) * 0.25f) *
                          hyd * 0.09f;
            }

            // 5. Ignition TEA-TEB Pop
            if (self->ignitionEnv > 0.002f) {
                sample += (self->brownLP * 2.4f + white * 0.4f) * self->ignitionEnv * 0.45f;
                self->ignitionEnv *= 0.99935f;
            }

            // 6. Mechazilla Metallic Catch Lock Clank!
            if (self->catchEnv > 0.002f) {
                self->catchPhase += static_cast<float>(2.0 * kPi / kSampleRate);
                float clang = std::sin(self->catchPhase * 210.0f) * 0.45f +
                              std::sin(self->catchPhase * 540.0f) * 0.35f +
                              std::sin(self->catchPhase * 890.0f) * 0.20f;
                sample += (clang + self->brownLP * 1.4f) * self->catchEnv * 0.55f;
                self->catchEnv *= 0.99982f;
            }

            // 7. Touchdown Hydraulic Thud
            if (self->touchdownEnv > 0.002f) {
                sample += self->brownLP * 2.6f * self->touchdownEnv * 0.55f;
                self->touchdownEnv *= 0.9996f;
            }

            // 8. RUD Explosion Shockwave Boom
            if (self->explosionEnv > 0.002f) {
                sample += (self->brownLP * 3.8f + self->engineLP * 1.2f) * self->explosionEnv * 0.85f;
                self->explosionEnv *= 0.99993f;
            }

            // Soft clip
            sample = std::tanh(sample * 1.15f);
            out[i] = static_cast<int16_t>(sample * 28000.0f);
        }

        buf->mAudioDataByteSize = frames * sizeof(int16_t);
        AudioQueueEnqueueBuffer(aq, buf, 0, nullptr);
    }
};

ProceduralAudio::ProceduralAudio() : impl_(new Impl()) {}

ProceduralAudio::~ProceduralAudio() {
    stop();
    delete impl_;
}

bool ProceduralAudio::start() {
    if (impl_->running) return true;

    AudioStreamBasicDescription fmt{};
    fmt.mSampleRate = kSampleRate;
    fmt.mFormatID = kAudioFormatLinearPCM;
    fmt.mFormatFlags = kLinearPCMFormatFlagIsSignedInteger | kLinearPCMFormatFlagIsPacked;
    fmt.mBitsPerChannel = 16;
    fmt.mChannelsPerFrame = 1;
    fmt.mBytesPerFrame = 2;
    fmt.mFramesPerPacket = 1;
    fmt.mBytesPerPacket = 2;

    OSStatus st = AudioQueueNewOutput(&fmt, Impl::audioCallback, impl_, nullptr, nullptr, 0, &impl_->queue);
    if (st != noErr || !impl_->queue) return false;

    impl_->running = true;
    for (int i = 0; i < kNumBuffers; ++i) {
        AudioQueueAllocateBuffer(impl_->queue, kFramesPerBuffer * sizeof(int16_t), &impl_->buffers[i]);
        std::memset(impl_->buffers[i]->mAudioData, 0, kFramesPerBuffer * sizeof(int16_t));
        impl_->buffers[i]->mAudioDataByteSize = kFramesPerBuffer * sizeof(int16_t);
        AudioQueueEnqueueBuffer(impl_->queue, impl_->buffers[i], 0, nullptr);
    }

    st = AudioQueueStart(impl_->queue, nullptr);
    if (st != noErr) {
        stop();
        return false;
    }
    return true;
}

void ProceduralAudio::stop() {
    if (!impl_->running) return;
    impl_->running = false;
    if (impl_->queue) {
        AudioQueueStop(impl_->queue, true);
        AudioQueueDispose(impl_->queue, true);
        impl_->queue = nullptr;
    }
}

void ProceduralAudio::update(const AudioCueState& cue) {
    impl_->engineIntensity.store(cue.engineIntensity);
    impl_->engineBass.store(cue.engineBass);
    impl_->rcsIntensity.store(cue.rcsIntensity);
    impl_->windIntensity.store(cue.windIntensity);
    impl_->hydraulicIntensity.store(cue.hydraulicIntensity);
    if (cue.triggerExplosion) impl_->explosionTrigger.fetch_add(1);
    if (cue.triggerCatchClank) impl_->catchTrigger.fetch_add(1);
    if (cue.triggerTouchdown) impl_->touchdownTrigger.fetch_add(1);
    if (cue.triggerIgnitionPop) impl_->ignitionTrigger.fetch_add(1);
}

void ProceduralAudio::toggleMute() {
    bool next = !muted_.load();
    muted_.store(next);
    impl_->muted.store(next);
}

} // namespace spacex
