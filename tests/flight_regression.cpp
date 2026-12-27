// From project root: clang++ -std=c++20 -O2 -Isrc src/game.cpp tests/flight_regression.cpp -o flight_tests
#include "game.hpp"

#include <cassert>
#include <cmath>
#include <iostream>

using namespace spacex;

namespace {

void advanceToImpact(GameSimulation& sim, int fps) {
    for (int i = 0; i < 45 * fps && sim.phase() == GamePhase::Flying; ++i) {
        sim.step(1.0 / fps, {});
        if (sim.mission().target == LandingTargetType::DroneShipOCISLY)
            assert(sim.targetLandingX() == sim.droneShip().x);
    }
    assert(sim.phase() != GamePhase::Flying);
}

void compareContact(const ScoreBreakdown& a, const ScoreBreakdown& b) {
    assert(a.cause == b.cause && a.crashReason == b.crashReason);
    assert(a.totalScore == b.totalScore && a.grade == b.grade && a.autopilotUsed == b.autopilotUsed);
    assert(a.impactVy == b.impactVy && a.impactVx == b.impactVx);
    assert(a.impactAngleDeg == b.impactAngleDeg && a.impactSpinDeg == b.impactSpinDeg);
    assert(a.alignmentErrorM == b.alignmentErrorM && a.fuelRemainingPct == b.fuelRemainingPct);
}

void checkLimits(const LandingLimits& limits) {
    const auto [down, lateral, tilt, offset, spin] = limits;
    assert(offset > 0.0);
    assert(limits.checkMotion(-down, -lateral, -tilt, -spin) == CrashCause::None);
    assert(limits.checkMotion(-down - 0.01, 0, 0, 0) == CrashCause::VerticalSpeed);
    assert(limits.checkMotion(0, lateral + 0.01, 0, 0) == CrashCause::HorizontalSpeed);
    assert(limits.checkMotion(0, 0, -tilt - 0.01, 0) == CrashCause::Tilt);
    if (spin > 0.0) {
        assert(limits.checkMotion(0, 0, 0, -spin - 0.01) == CrashCause::Spin);
        assert(offset == 4.3);
    } else {
        assert(limits.checkMotion(-7.4, 0, 0, 0) == CrashCause::VerticalSpeed);
        assert(limits.checkMotion(0, 0, 8.8, 0) == CrashCause::Tilt);
    }
}

void checkMission(const MissionConfig& mission) {
    GameSimulation sim;
    sim.loadMission(mission.id, true);
    checkLimits(sim.landingLimits());
    sim.setAutopilot(true);
    advanceToImpact(sim, 120);
    const auto expected = sim.tower().enabled ? GamePhase::CaughtSuccess : GamePhase::LandedSuccess;
    assert(sim.phase() == expected);
    const auto reference = sim.score();
    const auto time = sim.missionTime();
    assert(reference.totalScore > 0 && reference.autopilotUsed && sim.bestScore(mission.id) == 0);
    assert(reference.cause == CrashCause::None && reference.crashReason.empty());
    const auto atContact = sim.tower().enabled ? sim.rocket().catchPinCenterWorld(sim.spec())
                                              : sim.rocket().nozzleWorldPos();
    assert(reference.alignmentErrorM == std::abs(atContact.x - sim.targetLandingX()));
    assert(reference.impactVy <= sim.landingLimits().maxDescentSpeed);
    assert(reference.alignmentErrorM <= sim.landingLimits().maxOffsetM);

    // Suspension settling and moving decks must leave the result intact.
    for (int i = 0; i < 180; ++i) sim.step(1.0 / 60, {});
    compareContact(reference, sim.score());
    assert(sim.rocket().vel.length() == 0 && sim.rocket().rcsCommand == 0);
    if (mission.target == LandingTargetType::DroneShipOCISLY) {
        const double dx = std::abs(sim.rocket().nozzleWorldPos().x - sim.droneShip().x);
        assert(std::abs(dx - reference.alignmentErrorM) < 1e-9);
    }
    for (int fps : {30, 60, 90, 120, 144}) {
        sim.loadMission(mission.id, false);
        for (int i = 0; i < fps + 1; ++i) sim.step(1.0 / fps, {});
        assert(sim.phase() == GamePhase::Title && sim.missionTime() == 0.0);
        sim.setAutopilot(true);
        sim.startGame();
        assert(sim.simTime() == 0.0 && sim.droneShip().wavePhase == 0.0);
        sim.step(0, ControlInput{.steerLeft = true});
        assert(sim.autopilotEnabled());
        advanceToImpact(sim, fps);
        assert(sim.phase() == expected && sim.missionTime() == time);
        compareContact(reference, sim.score());
        sim.restartMission();
        advanceToImpact(sim, fps);
        assert(sim.phase() == expected && sim.missionTime() == time);
        compareContact(reference, sim.score());
    }
    std::cout << mission.title << " | " << reference.totalScore << " points in " << time
              << " s at 30/60/90/120/144 Hz\n";

    // Manual takeover does not erase earlier assistance, even for a crash.
    sim.restartMission();
    sim.step(1.0 / 60, ControlInput{.cutEngines = true});
    assert(!sim.autopilotEnabled());
    advanceToImpact(sim, 60);
    const auto failure = sim.score();
    assert(sim.phase() == GamePhase::Crashed && failure.autopilotUsed);
    assert(failure.cause != CrashCause::None && !failure.crashReason.empty());
    assert(failure.alignmentErrorM > 0 && failure.impactVy > 0);
    sim.step(0.05, {});
    compareContact(failure, sim.score());
}

void checkTraining() {
    GameSimulation sim;
    sim.startTraining();
    assert(sim.rocket().currentThrust > 0.0 && sim.missionTime() == 0.0);
    advanceToImpact(sim, 60);
    assert(sim.phase() == GamePhase::Crashed && sim.score().cause == CrashCause::VerticalSpeed);
    for (int delay = 0; delay <= 6; ++delay) {
        sim.restartMission();
        assert(sim.isTraining() && sim.currentWind() == 0 && sim.rocket().throttle == 0.33);
        for (int i = 0; i < 60 * delay; ++i) sim.step(1.0 / 60, {});
        sim.setDirectThrottle(0.35);
        advanceToImpact(sim, 60);
        assert(sim.phase() == GamePhase::CaughtSuccess && !sim.score().autopilotUsed);
        assert(sim.bestScore(MissionId::StarbaseIFT5) == 0);
    }
    sim.restartMission();
    for (int press = 0; press < 2; ++press) {
        for (int held = 0; held < 30; ++held) sim.step(1.0 / 60, ControlInput{.throttleUp = true});
        sim.step(1.0 / 60, {});
    }
    assert(std::abs(sim.rocket().throttle - 0.35) < 1e-9);
    advanceToImpact(sim, 60);
    assert(sim.phase() == GamePhase::CaughtSuccess);
    sim.nextMission();
    assert(!sim.isTraining() && sim.mission().id == MissionId::StarbaseIFT5);
    assert(sim.phase() == GamePhase::Flying && sim.rocket().altitudeBase == 520.0);
    assert(sim.bestScore(MissionId::StarbaseIFT5) == 0 && !sim.autopilotEnabled());
}

} // namespace

int main() {
    for (const auto& mission : getAllMissions()) checkMission(mission);
    checkTraining();
    std::cout << "Flight regressions passed\n";
}
