#pragma once

#include "physics.hpp"
#include <random>
#include <string>
#include <vector>

namespace spacex {

// Android scenario codes. Keep separate from the four campaign mission IDs.
enum class Scenario {
    Campaign = 0, Throttle = 1, Steering = 2, FinalApproach = 3,
    Daily = 4, Night = 5, Fog = 6, Storm = 7, Moon = 8, Mars = 9, Brake = 10,
    FullSpeed = 11, PadApproach = 12, ShipApproach = 13, LastIgnition = 14, FreeFlight = 15
};

// Exposed through FlightData.BRAKE_STAGE.
enum class BrakeStage {
    Approach = 0, Ready = 1, Holding = 2, Release = 3, Early = 4, OnTime = 5, Late = 6
};

enum class BurnCue { None, Prepare, Press, Hold, Release, Finished };

struct BurnGuidance {
    BurnCue cue = BurnCue::None;
    double eta = -1.0;
    double altitude = 0.0;
};

struct AudioCueState {
    float engineIntensity = 0.0f;   // 0..1 overall thrust sound
    float engineBass = 0.0f;        // higher for 13-engine Super Heavy rumble
    float rcsIntensity = 0.0f;      // 0..1 nitrogen hiss
    float windIntensity = 0.0f;     // 0..1 aero wind rush
    float hydraulicIntensity = 0.0f;// 0..1 chopstick movement hum
    bool triggerExplosion = false;
    bool triggerCatchClank = false;
    bool triggerTouchdown = false;
    bool triggerIgnitionPop = false;
};

class GameSimulation {
public:
    GameSimulation();

    void loadMission(MissionId id, bool startImmediately = false);
    void startGame();
    void startTraining();
    void startScenario(int mode, int day);
    void freeFlight(int mission, double altitude, double fuelPct, double wind, double wave,
                    double gravity = kGravity, double powerPct = 100.0, bool singleIgnition = false);
    void restartMission(); // Repeat original mode for simulation runs.
    void restartManual();  // New attempt with a clean assistance history.
    void nextMission();

    void step(double dt, const ControlInput& input);

    // Toggles
    void toggleSAS() { if (scenario_ != Scenario::Brake) sasEnabled_ = !sasEnabled_; }
    void toggleAutopilot();
    void cycleCameraMode();
    void setAutopilot(bool enabled);
    void setDirectThrottle(double t) {
        if (scenario_ == Scenario::Steering || scenario_ == Scenario::Brake) return;
        if (scenario_ == Scenario::FullSpeed) bridgeThrottle_ = false;
        // Preserve an exact 2% command crossing the float JNI boundary.
        if (usesSingleIgnition() && std::abs(t - 0.02) < 1.e-6) t = 0.02;
        rocket_.throttle = ignition_ < 0 ? 0.0 : clamp(t, 0.0, 1.0);
    }
    void toggleLegsCommand() {
        if (spec_.type == VehicleType::Falcon9) rocket_.legsCommanded = !rocket_.legsCommanded;
    }

    // Getters
    GamePhase phase() const { return phase_; }
    const MissionConfig& mission() const { return mission_; }
    const RocketSpec& spec() const { return spec_; }
    const RocketState& rocket() const { return rocket_; }
    const ChopstickTower& tower() const { return tower_; }
    const DroneShip& droneShip() const { return droneShip_; }
    const CameraState& camera() const { return camera_; }
    const ScoreBreakdown& score() const { return score_; }
    const std::vector<Particle>& particles() const { return particles_; }
    const std::vector<Shockwave>& shockwaves() const { return shockwaves_; }

    int scenario() const { return static_cast<int>(scenario_); }
    int dayKey() const { return dayKey_; }
    bool isTraining() const {
        return isTrimLesson() || scenario_ == Scenario::Brake || scenario_ == Scenario::FullSpeed ||
               scenario_ == Scenario::PadApproach || scenario_ == Scenario::ShipApproach ||
               scenario_ == Scenario::FreeFlight;
    }
    BrakeStage brakeStage() const;
    double brakeHoldSeconds() const { return brakeHeld_ / 120.0; }
    const BurnGuidance& burnGuidance() const { return guidance_; }
    Vec2 relativeVelocity() const { return droneShip_.relative(rocket_.vel); }
    int ignition() const { return ignition_; }
    double fuelTarget() const;
    // Practice sliders choose the fraction of the original mission tank.
    // In scored missions the reference remains the actual launch load.
    double fuelFraction() const {
        const double fraction = rocket_.fuelMass / spec_.initialFuelMass;
        return clamp(scenario_ == Scenario::FreeFlight ? fraction * freeFuel_ : fraction, 0.0, 1.0);
    }
    bool usedAutopilot() const { return autopilotEverUsed_; }
    LandingLimits landingLimits() const;
    bool sasEnabled() const { return sasEnabled_; }
    bool autopilotEnabled() const { return autopilotEnabled_; }
    double simTime() const { return simTime_; }
    double missionTime() const { return missionTime_; }
    double currentWind() const { return currentWind_; }
    int bestScore(MissionId id) const { return bestScores_[static_cast<int>(id)]; }

    AudioCueState consumeAudioState();

    // Helpful telemetry queries for HUD
    bool isWithinCatchEnvelope() const;
    double targetLandingX() const;
    double targetLandingY() const; // catch pin target Y or pad surface Y

private:
    bool usesSingleIgnition() const {
        return scenario_ == Scenario::LastIgnition ||
               (scenario_ == Scenario::FreeFlight && freeSingleIgnition_);
    }
    bool isTrimLesson() const { return scenario_ >= Scenario::Throttle && scenario_ <= Scenario::FinalApproach; }
    bool isFinalLesson() const {
        return scenario_ == Scenario::Steering || scenario_ == Scenario::FinalApproach;
    }
    void prepareMission(bool startImmediately);
    void resetClock();
    void stepFixed(double dt, const ControlInput& input);
    void stepBrake(double dt, bool boostHeld);
    void updateBurnGuidance(bool boosting);
    void updateMassProperties();
    void computeAutopilot(double dt, double& cmdThrottle, double& cmdSteer, bool& wantHighBurn);
    void stepPhysics(double dt, double cmdSteer, bool wantHighBurn);
    void updateChopsticks(double dt);
    void updateDroneShip(double dt);
    void checkCollisionsAndLanding(double dt);
    void recordContact();
    void triggerCrash(CrashCause cause, const std::string& reason);
    void triggerSuccess(bool caughtByChopsticks);
    void emitParticles(double dt);
    void updateParticles(double dt);
    void updateCamera(double dt, bool snap = false);
    double randRange(double lo, double hi);

    MissionConfig mission_;
    RocketSpec spec_;
    RocketState rocket_;
    ChopstickTower tower_;
    DroneShip droneShip_;
    CameraState camera_;
    ScoreBreakdown score_;

    GamePhase phase_ = GamePhase::Title;
    Scenario scenario_ = Scenario::Campaign;
    int dayKey_ = 0;
    bool sasEnabled_ = true;
    bool autopilotEnabled_ = false;
    bool autopilotEverUsed_ = false;

    double simTime_ = 0.0;
    double missionTime_ = 0.0;
    double currentWind_ = 0.0;
    double physicsAccum_ = 0.0;
    double landedOffsetX_ = 0.0;
    double caughtSpringTime_ = 0.0;
    double prevThrottle_ = 0.0;
    double prevArmClosure_ = 0.0;
    double prevCarriageY_ = 104.0;
    int previousTrim_ = 0;
    int brakeTick_ = 0;
    int brakeHeld_ = 0;
    bool brakeReleased_ = false;
    bool bridgeThrottle_ = true;
    bool bridgeSteering_ = true;
    bool bridgeEarlyHold_ = false;
    int ignition_ = 0;
    BurnGuidance guidance_{};
    bool freeSingleIgnition_ = false;
    double freeFuel_ = 1.0;
    double freePower_ = 1.0;
    bool prevLegsToggle_ = false;
    bool prevEngineToggle_ = false;

    int bestScores_[4] = {0, 0, 0, 0};

    std::vector<Particle> particles_;
    std::vector<Shockwave> shockwaves_;
    AudioCueState audioState_;
    std::mt19937 rng_;
};

} // namespace spacex
