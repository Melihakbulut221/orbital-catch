#include "game.hpp"
#include <cassert>
#include <cmath>
#include <iostream>

using namespace spacex;

namespace {
constexpr double step = 1.0 / 120.0;
bool near(double a, double b) { return std::abs(a - b) < 1.e-5; }

void finish(GameSimulation& sim, int fps = 120) {
    for (int i = 0; i < 45 * fps && sim.phase() == GamePhase::Flying; ++i)
        sim.step(1.0 / fps, {});
    assert(sim.phase() != GamePhase::Flying);
}

void checkScore(const GameSimulation& sim) {
    const auto& s = sim.score();
    assert(s.totalScore > 0 && s.cause == CrashCause::None);
    assert(s.speedPoints >= 0 && s.speedPoints <= 320);
    assert(s.anglePoints >= 0 && s.anglePoints <= 280);
    assert(s.centerPoints >= 0 && s.centerPoints <= 260);
    assert(s.fuelPoints >= 0 && s.fuelPoints <= 140);
    assert(s.totalScore == s.speedPoints + s.anglePoints + s.centerPoints + s.fuelPoints);
}

void guidance(int fps) {
    GameSimulation sim;
    sim.startGame();
    bool burn = false, released = false;
    for (int frame = 0; frame < fps * 24 && sim.phase() == GamePhase::Flying; ++frame) {
        if (frame == fps / 2) sim.setDirectThrottle(.35);
        const auto& g = sim.burnGuidance();
        const auto t = sim.missionTime();
        if (t < 4.999) assert(g.cue != BurnCue::Press);
        if (near(t, 2.5)) {
            assert(sim.rocket().suicideBurnAlt > 230.0);
            assert(g.altitude < 115 && g.eta > 2.0);
        }
        if (g.cue == BurnCue::Press) {
            assert(near(t, 5.0) && !released);
            burn = true;
        }
        if (g.cue == BurnCue::Release) {
            assert(burn && near(t, 5.8));
            burn = false;
            released = true;
        }
        sim.step(1.0 / fps, {.boostHold = burn, .steerRight = frame >= fps && frame < 9 * fps / 5});
    }
    const auto& score = sim.score();
    assert(released && score.totalScore == 784 && !score.autopilotUsed);
    assert(score.fuelPoints == 121 && score.speedPoints == 126 && score.centerPoints == 257);
    checkScore(sim);
}

void variableGuidance() {
    // A cue must not be a hidden five-second timer.
    for (int throttle : {0, 35, 60}) {
        GameSimulation sim;
        sim.startGame();
        for (int tick = 0; tick < 1200 && sim.phase() == GamePhase::Flying; ++tick) {
            if (tick == 60) sim.setDirectThrottle(throttle * .01);
            sim.step(step, {.steerRight = tick >= 120 && tick < 216});
            if (sim.burnGuidance().cue == BurnCue::Press) break;
        }
        if (throttle == 0) assert(sim.missionTime() < 5.0);
        if (throttle == 35) assert(near(sim.missionTime(), 5.0));
        if (throttle == 60) assert(sim.missionTime() > 5.0);
    }
}

void decks() {
    GameSimulation sim;
    sim.loadMission(MissionId::Falcon9DroneShip);
    const auto limits = sim.landingLimits();
    assert(limits.maxDescentSpeed == 7.2);
    // Recorded 1.4 world-frame contacts. The retuned guidance now flies a
    // different trajectory, so check both original velocities explicitly.
    DroneShip deck;
    deck.velocity = {0.0, -1.55141};
    auto v = deck.relative({0.597769, -7.54939});
    assert(near(v.y, -5.99798) && limits.checkMotion(v.y, v.x, 2.01, 0) == CrashCause::None);
    deck.velocity = {0.0, 1.90527};
    v = deck.relative({1.99149, -6.05438});
    assert(near(v.y, -7.95965) && limits.checkMotion(v.y, v.x, 2.30, 0) == CrashCause::VerticalSpeed);
    for (int scenario : {0, 7, 13}) {
        if (scenario == 0) sim.loadMission(MissionId::Falcon9DroneShip, true);
        else sim.startScenario(scenario, 0);
        sim.setAutopilot(true);
        finish(sim);
        checkScore(sim);
        const double amp = sim.mission().waveAmplitude;
        const double time = sim.missionTime();
        const double vy = sim.rocket().vel.y - 1.15 * amp * std::cos(1.15 * time);
        const double vx = sim.rocket().vel.x - .54 * amp * std::cos(.45 * time);
        assert(near(sim.score().impactVy, std::abs(vy)) && near(sim.score().impactVx, std::abs(vx)));
        assert(near(sim.score().signedImpactVx, vx));
        assert(sim.score().speedPoints == std::lround(320 * (1.0 - std::abs(vy) / 7.2)));
    }
}

void deckCutoffs() {
    // Re-run the original experiment. The new storm controller touches
    // down before 20.9 s, so also bracket the new threshold at 13.4/13.45.
    for (int sample = 0; sample < 4; ++sample) {
        GameSimulation sim;
        if (sample == 0) sim.loadMission(MissionId::Falcon9DroneShip, true);
        else sim.startScenario(7, 0);
        sim.setAutopilot(true);
        constexpr int cut[] = {1608, 2508, 1608, 1614};
        constexpr int scores[] = {532, 684, 0, 526};
        constexpr double relative[] = {6.971891, 3.254684, 7.3734, 6.73787};
        for (int i = 0; i < 3600 && sim.phase() == GamePhase::Flying; ++i)
            sim.step(step, {.cutEngines = i >= cut[sample]});
        assert(sim.score().totalScore == scores[sample]);
        assert(near(sim.score().impactVy, relative[sample]));
        assert(sim.score().cause == (sample == 2 ? CrashCause::VerticalSpeed : CrashCause::None));
        assert((sim.missionTime() < cut[sample] * step) == (sample == 1));
    }
}

// Recorded inputs for the two F9 goals. Flight 01 is covered by guidance().
void manualSeriesFinals() {
    for (bool ship : {false, true}) {
        GameSimulation sim;
        sim.loadMission(ship ? MissionId::Falcon9DroneShip : MissionId::Falcon9LZ1,true);
        sim.setDirectThrottle(ship ? .56f : .54f);
        for(int i=0;i<2600 && sim.phase()==GamePhase::Flying;++i) {
            sim.step(step,{.steerLeft=!ship && i>=120 && i<246,
                           .steerRight=ship && i>=84 && i<228});
        }
        checkScore(sim);
        assert(!sim.usedAutopilot());
        if(ship) assert(sim.score().totalScore==731 && sim.score().impactVy<=4.5);
        else assert(sim.score().totalScore==625 && sim.score().alignmentErrorM<5.0);
    }
}

void fuelDistribution() {
    // Same 375 cases as the 1.4 review, including 366 consecutive UTC dates.
    int low = 141, high = -1, full = 0, sum = 0;
    for (int i = 0; i < 375; ++i) {
        GameSimulation sim;
        if (i < 4) sim.loadMission(static_cast<MissionId>(i), true);
        else if (i < 9) sim.startScenario(i + 1, 0);
        else sim.startScenario(4, 20454 + i - 9);
        sim.setAutopilot(true);
        finish(sim);
        checkScore(sim);
        const int points = sim.score().fuelPoints;
        low = std::min(low, points);
        high = std::max(high, points);
        full += points == 140;
        sum += points;
    }
    assert(low == 95 && high == 137 && full == 0);
    std::cout << "375 recoveries: fuel " << low << "-" << high << ", mean " << sum / 375.0
              << ", full marks " << full << "\n";
}

void practice() {
    GameSimulation sim;
    for (int mode : {11, 12, 13, 14, 15}) {
        sim.startScenario(mode, 0);
        assert(sim.isTraining() == (mode != 14));
        sim.setAutopilot(true);
        finish(sim, 30);
        checkScore(sim);
        assert(sim.score().autopilotUsed);
        const int target = sim.score().totalScore;
        sim.restartManual();
        assert(!sim.usedAutopilot() && sim.missionTime() == 0.0 && sim.scenario() == mode);
        if (mode >= 14) continue;
        for (int i = 0; i < 3000 && sim.phase() == GamePhase::Flying; ++i) {
            if (mode != 11) {
                if (i == 60 || i == 90 || i == 120) sim.setDirectThrottle(sim.rocket().throttle + .01);
                if (i == 180) sim.toggleLegsCommand();
            }
            sim.step(step, {.boostHold = mode == 11 && i >= 570 && i < 681});
        }
        assert(sim.score().totalScore == target && !sim.usedAutopilot());
        assert(sim.bestScore(sim.mission().id) == 0);
        if (mode == 11) assert(near(sim.brakeHoldSeconds(), .8));
    }
    sim.startScenario(11, 0);
    finish(sim);
    assert(sim.phase() == GamePhase::Crashed); // the instructor cannot fly it alone
    for (int premature : {0, 569}) {
        sim.restartManual();
        for (int i = 0; i < 1500 && sim.phase() == GamePhase::Flying; ++i) {
            sim.step(step, {.boostHold = i >= premature});
            if (i == 570) assert(sim.burnGuidance().cue == BurnCue::Release);
        }
        finish(sim);
        assert(sim.phase() == GamePhase::Crashed && sim.brakeHoldSeconds() == 0.0);
    }
    // Releasing a premature press restores normal controls immediately.
    sim.restartManual();
    for (int i = 0; i < 900; ++i) {
        sim.step(step, {.boostHold = i < 572 || (i >= 588 && i < 686)});
        if (i == 572) assert(sim.burnGuidance().cue == BurnCue::Press);
    }
    finish(sim);
    assert(sim.score().totalScore == 784 && !sim.usedAutopilot());
    sim.restartManual();
    sim.setDirectThrottle(.2);
    for (int i = 0; i < 120; ++i) sim.step(step, {});
    assert(near(sim.rocket().throttle, .2));
    sim.startScenario(11, 0);
    for (int i = 0; i < 900; ++i) sim.step(step, {.boostHold = i >= 580});
    finish(sim);
    assert(sim.score().totalScore == 784 && near(sim.brakeHoldSeconds(), .8));
}

void lastIgnition() {
    GameSimulation sim;
    sim.startScenario(14, 0);
    assert(sim.ignition() == 1 && sim.mission().baseWind > 0);
    sim.setDirectThrottle(.43);
    sim.step(.05, {});
    assert(sim.ignition() == 0 && sim.rocket().currentThrust > 0);
    sim.step(.05, {.boostHold = true});
    sim.step(.05, {});
    assert(sim.ignition() == 0 && near(sim.rocket().throttle, .43));
    sim.setDirectThrottle(.02f);
    sim.step(.05, {});
    assert(sim.ignition() == 0);
    sim.step(.05, {.cutEngines = true});
    sim.setDirectThrottle(.8);
    sim.setAutopilot(true);
    for (int i = 0; i < 60; ++i) sim.step(step, {.boostHold = i > 30});
    assert(sim.ignition() == -1 && sim.rocket().currentThrust == 0.0);
    for (bool simultaneous : {false, true}) {
        sim.restartManual();
        sim.setDirectThrottle(.54f);
        for (int i = 0; i < 120; ++i) sim.step(step, {});
        const double fuel = sim.rocket().fuelMass;
        sim.step(step, {.boostHold = simultaneous, .cutEngines = true});
        assert(sim.ignition() == -1 && sim.rocket().currentThrust == 0);
        for (int i = 0; i < 30; ++i) {
            sim.step(step, {.boostHold = true});
            assert(sim.ignition() == -1 && sim.rocket().activeEngines == 0);
            assert(sim.rocket().fuelMass == fuel);
        }
    }
    sim.restartManual();
    sim.setDirectThrottle(.02f);
    for (int i = 0; i < 120; ++i) sim.step(step, {});
    assert(sim.ignition() == 0 && sim.rocket().currentThrust > 0.0);
    sim.setDirectThrottle(.05f);
    sim.step(step, {.throttleDown = true});
    assert(sim.ignition() == 0 && sim.rocket().throttle > .02 && sim.rocket().throttle < .05);
    sim.setDirectThrottle(.019f);
    sim.step(step, {});
    assert(sim.ignition() == -1 && sim.rocket().currentThrust == 0);
    sim.restartManual();
    assert(sim.ignition() == 1 && !sim.usedAutopilot());
    sim.setDirectThrottle(.54f);
    for (int tick = 0; tick < 2400 && sim.phase() == GamePhase::Flying; ++tick)
        sim.step(step, {.steerLeft = tick >= 96 && tick < 228});
    assert(!sim.usedAutopilot() && sim.score().totalScore == 496);
    sim.restartManual();
    sim.setAutopilot(true);
    finish(sim);
    checkScore(sim);
}

void freeIgnition() {
    GameSimulation sim;
    for (int mission = 0; mission < 4; ++mission) {
        sim.freeFlight(mission, 450, 81, 0, 1, 9.81, 100, true);
        for (int retry = 0; retry < 2; ++retry) {
            assert(sim.isTraining() && sim.scenario() == 15 && sim.ignition() == 1);
            assert(near(sim.fuelFraction(), .81));
            sim.setDirectThrottle(.45);
            sim.step(.05, {});
            assert(sim.ignition() == 0 && sim.rocket().currentThrust > 0);
            sim.step(step, {.boostHold = true, .cutEngines = true});
            const double left = sim.fuelFraction();
            sim.setDirectThrottle(.7);
            sim.step(.05, {.boostHold = true});
            assert(sim.ignition() == -1 && sim.rocket().currentThrust == 0);
            assert(sim.fuelFraction() == left && sim.bestScore(sim.mission().id) == 0);
            sim.restartManual();
        }
        // Returning to standard practice restores unlimited relights.
        sim.freeFlight(mission, 450, 81, 0, 1);
        sim.setDirectThrottle(.5);
        sim.step(.05, {});
        sim.step(.05, {.cutEngines = true});
        sim.step(.05, {.boostHold = true});
        assert(sim.ignition() == 0 && sim.rocket().currentThrust > 0);
    }
    sim.freeFlight(0, 520, 100, 1, 0, kGravity, 100, true);
    for (int i = 0; i < 2400 && sim.phase() == GamePhase::Flying; ++i) {
        if (i == 60) sim.setDirectThrottle(.35);
        sim.step(step, {.boostHold = i >= 600 && i < 696, .steerRight = i >= 120 && i < 216});
    }
    assert(sim.isTraining() && !sim.usedAutopilot() && sim.score().totalScore > 0);
    assert(sim.bestScore(MissionId::StarbaseIFT5) == 0);
}

void custom() {
    GameSimulation sim;
    for (int mission = 0; mission < 4; ++mission) {
        sim.freeFlight(mission, 520, 100, 0, 1.35, 9.81, 100);
        assert(sim.scenario() == 15 && sim.isTraining());
        sim.setAutopilot(true);
        finish(sim);
        checkScore(sim);
    }
    for (int fuel : {30, 55, 81, 100}) {
        sim.freeFlight(2, 250, fuel, -1, 0);
        assert(near(sim.fuelFraction() * 100, fuel));
        sim.setDirectThrottle(.1);
        finish(sim);
        assert(sim.score().fuelRemainingPct < fuel);
        assert(near(sim.score().fuelRemainingPct, sim.fuelFraction() * 100));
        sim.restartManual();
        assert(near(sim.fuelFraction() * 100, fuel));
    }
    sim.startScenario(4, 20456);
    assert(near(sim.fuelFraction(), 1.0)); // scored reduced-fuel challenge is unchanged
    sim.freeFlight(3, 250, 55, -7.5, 2.5, 3.71, 110);
    const auto f9 = getRocketSpec(VehicleType::Falcon9);
    for (int i = 0; i < 2; ++i) {
        assert(sim.mission().startY == 250 && sim.mission().gravity == 3.71);
        assert(sim.currentWind() == -7.5 && sim.mission().waveAmplitude == 2.5);
        assert(near(sim.spec().initialFuelMass, .55 * f9.initialFuelMass));
        assert(near(sim.spec().singleEngineThrust, 1.1 * f9.singleEngineThrust));
        sim.step(.05, {.boostHold = true});
        sim.restartManual();
    }
    sim.freeFlight(99, 1, -1, -50, 8, 0, 0);
    assert(sim.mission().startY == 120 && sim.mission().gravity == 1.62 && sim.currentWind() == -15);
    assert(sim.mission().waveAmplitude == 4 && near(sim.spec().initialFuelMass, .30 * f9.initialFuelMass));
    sim.loadMission(MissionId::Falcon9LZ1);
    assert(sim.spec().singleEngineThrust == f9.singleEngineThrust && sim.mission().gravity == kGravity);
}
} // namespace

int main() {
    for (int fps : {30, 60, 90, 120}) guidance(fps);
    variableGuidance();
    decks();
    deckCutoffs();
    manualSeriesFinals();
    fuelDistribution();
    practice();
    lastIgnition();
    freeIgnition();
    custom();
    std::cout << "Full-thrust timing, deck-relative contact, component scores and modes 11-15 passed\n";
}
