#pragma once

#include "game.hpp"
#include <atomic>

namespace spacex {

class ProceduralAudio {
public:
    ProceduralAudio();
    ~ProceduralAudio();

    bool start();
    void stop();
    void update(const AudioCueState& cue);
    void toggleMute();
    bool isMuted() const { return muted_.load(); }

private:
    struct Impl;
    Impl* impl_ = nullptr;
    std::atomic<bool> muted_{false};
};

} // namespace spacex
