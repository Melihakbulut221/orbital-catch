// clang++ -std=c++20 -O2 -Isrc src/game.cpp tests/training_feedback.cpp -o training_feedback
#include "game.hpp"
#include <cassert>
#include <cmath>
#include <iostream>

using namespace spacex;

namespace {

constexpr double tick = 1.0 / 120.0;
constexpr int brake = static_cast<int>(Scenario::Brake);

bool near(double value, double expected) {
    return std::abs(value - expected) < 0.0001;
}

void finish(GameSimulation& sim, int fps = 60) {
    for (int i = 0; i < 45 * fps && sim.phase() == GamePhase::Flying; ++i)
        sim.step(1.0 / fps, {});
    assert(sim.phase() != GamePhase::Flying);
}

// The reference is a real campaign flight. Never steer the trainer to a
// desired outcome or adjust the catch tolerances to make the test pass.
ScoreBreakdown campaign(int burnTicks) {
    GameSimulation sim;
    sim.startGame();
    for (int i = 0; i < 600 + burnTicks; ++i) {
        if (i == 60) sim.setDirectThrottle(0.35);
        sim.step(tick, {.boostHold = i >= 600, .steerRight = i >= 120 && i < 216});
    }
    finish(sim, 120);
    const auto& result = sim.score();
    assert(!result.autopilotUsed);
    if (burnTicks == 90) { // 750 ms
        assert(result.missedArms());
        const auto& pass = result.closestPass;
        assert(near(pass.time, 12.5833) && near(pass.dx, 6.14672) && near(pass.dy, -3.95113));
        assert(near(pass.descentSpeed, 10.0324) && near(pass.vx, -3.8727));
        assert(near(pass.tiltDeg, -0.000416) && near(pass.spinDeg, 0.006443));
        assert(near(sim.missionTime(), 13.7167) && near(result.impactDx, 1.78998));
        assert(near(result.impactVy, 9.45331));
        assert(result.alignmentErrorM < sim.landingLimits().maxOffsetM);
        assert(pass.dx > sim.landingLimits().maxOffsetM);
    } else if (burnTicks == 96) { // 800 ms
        assert(sim.phase() == GamePhase::CaughtSuccess && result.totalScore == 784);
        assert(near(result.impactDx, 0.04803) && near(result.impactVy, 4.73470));
    } else if (burnTicks == 102) { // 850 ms
        assert(result.cause == CrashCause::Tower && result.closestPass.time < 0);
        assert(near(result.impactDx, -12.0151));
    }
    return result;
}

void checkBrake(int burnTicks, int fps) {
    const auto expected = campaign(burnTicks);
    GameSimulation sim;
    sim.startScenario(brake, 20000);
    assert(sim.isTraining() && sim.brakeStage() == BrakeStage::Approach);
    sim.toggleSAS();
    assert(sim.sasEnabled());
    // Other inputs cannot modify the scripted approach. Game time waits
    // indefinitely at 5.0 s until the player starts a burn.
    for (int i = 0; i < 7 * fps; ++i) {
        sim.setDirectThrottle(0.8);
        sim.step(1.0 / fps, {.cutEngines = true, .steerLeft = true});
    }
    assert(sim.brakeStage() == BrakeStage::Ready && near(sim.missionTime(), 5));
    assert(sim.rocket().throttle == 0.35);
    for (int i = 0; i < 3 * fps && sim.brakeHoldSeconds() < burnTicks / 120.0; ++i)
        sim.step(1.0 / fps, {.boostHold = true});
    assert(near(sim.brakeHoldSeconds(), burnTicks / 120.0));
    sim.step(1.0 / fps, {});
    const auto stage = burnTicks < 93 ? BrakeStage::Early :
                       burnTicks > 96 ? BrakeStage::Late : BrakeStage::OnTime;
    assert(sim.brakeStage() == stage);
    // One burn per attempt. A second press must not change the outcome.
    sim.step(0.05, {.boostHold = true});
    finish(sim, fps);
    const auto& actual = sim.score();
    assert(!actual.autopilotUsed && sim.bestScore(MissionId::StarbaseIFT5) == 0);
    assert(actual.cause == expected.cause && actual.totalScore == expected.totalScore);
    assert(actual.impactDx == expected.impactDx && actual.impactVy == expected.impactVy);
    assert(actual.closestPass.time == expected.closestPass.time);
    assert((sim.phase() == GamePhase::CaughtSuccess) == (stage == BrakeStage::OnTime));
}

void checkWindow(int fps) {
    GameSimulation sim;
    sim.startScenario(brake, 0);
    for (int i = 0; i < 6 * fps; ++i) sim.step(1.0 / fps, {});
    int releaseFrames = 0;
    for (int i = 0; i < 3 * fps; ++i) {
        sim.step(1.0 / fps, {.boostHold = true});
        if (sim.brakeStage() == BrakeStage::Release) {
            if (releaseFrames == 0) assert(std::abs((i + 1.0) / fps - 1.125) < 1.0 / fps);
            ++releaseFrames;
        }
    }
    assert(releaseFrames == fps / 2);
    assert(sim.brakeStage() == BrakeStage::Late && sim.brakeHoldSeconds() == 0.85);
    finish(sim, fps);
    assert(sim.score().cause == CrashCause::Tower);
    sim.restartManual();
    sim.setAutopilot(true);
    finish(sim, fps);
    assert(sim.score().totalScore == 784 && sim.score().autopilotUsed);
    assert(sim.brakeStage() == BrakeStage::OnTime && sim.brakeHoldSeconds() == 0.8);
}

void cleanAttempt(const GameSimulation& sim) {
    assert(sim.phase() == GamePhase::Flying && sim.missionTime() == 0);
    assert(!sim.autopilotEnabled() && !sim.usedAutopilot() && !sim.score().autopilotUsed);
    assert(sim.score().closestPass.time < 0 && sim.score().impactDx == 0);
    assert(sim.brakeStage() == BrakeStage::Approach && sim.brakeHoldSeconds() == 0);
}

void checkRestart(int mode) {
    GameSimulation sim;
    sim.setAutopilot(true);
    sim.startScenario(mode, 20003);
    cleanAttempt(sim);
    const auto launch = sim.rocket();
    sim.setAutopilot(true);
    sim.step(0.05, {});
    sim.step(0.05, {.boostHold = true, .steerLeft = true});
    assert(!sim.autopilotEnabled() && sim.usedAutopilot());
    sim.restartManual();
    cleanAttempt(sim);
    assert(sim.scenario() == mode && sim.dayKey() == (mode == 4 ? 20003 : 0));
    assert(launch.pos.x == sim.rocket().pos.x && launch.fuelMass == sim.rocket().fuelMass);
    sim.setAutopilot(true);
    finish(sim, 120);
    assert(sim.score().autopilotUsed);
    sim.restartManual();
    cleanAttempt(sim);
    sim.setAutopilot(true);
    sim.nextMission();
    cleanAttempt(sim);
}

void checkContact(MissionId mission) {
    GameSimulation sim;
    sim.setAutopilot(true);
    sim.loadMission(mission);
    sim.startGame();
    cleanAttempt(sim);
    sim.setAutopilot(true);
    finish(sim, 120);
    const auto reference = sim.tower().enabled ? sim.rocket().catchPinCenterWorld(sim.spec())
                                               : sim.rocket().nozzleWorldPos();
    const double dx = reference.x - sim.targetLandingX();
    assert(sim.score().impactDx == dx && sim.score().alignmentErrorM == std::abs(dx));
    const auto pass = sim.score().closestPass;
    assert((pass.time >= 0) == sim.tower().enabled);
    for (int i = 0; i < 180; ++i) sim.step(1.0 / 60, {});
    assert(sim.score().impactDx == dx && sim.score().closestPass.dx == pass.dx);
    assert(sim.score().closestPass.time == pass.time);
    sim.startGame();
    cleanAttempt(sim);
}

} // namespace

int main() {
    for (int n = 90; n <= 102; ++n) checkBrake(n, 120);
    for (int fps : {30, 60, 90, 120, 144}) {
        checkWindow(fps);
        for (int n : {90, 93, 94, 95, 96, 102}) checkBrake(n, fps);
    }
    for (int mode = 0; mode <= brake; ++mode) checkRestart(mode);
    for (const auto& mission : getAllMissions()) checkContact(mission.id);
    std::cout << "750/800/850 ms and intermediate burns, 500 ms release window, "
                 "contact snapshots and clean manual restarts passed\n";
}
