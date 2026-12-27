// clang++ -std=c++20 -O2 -Isrc src/game.cpp tests/new_flights.cpp -o new_flights
#include "game.hpp"
#include <cassert>
#include <cmath>
#include <iostream>

using namespace spacex;

namespace {

void finish(GameSimulation& game, int fps = 60) {
    for (int i = 0; i < 45 * fps && game.phase() == GamePhase::Flying; ++i)
        game.step(1.0 / fps, {});
    assert(game.phase() != GamePhase::Flying);
}

void checkSuccess(const GameSimulation& game, bool assisted) {
    assert(game.phase() == (game.tower().enabled ? GamePhase::CaughtSuccess : GamePhase::LandedSuccess));
    assert(game.score().cause == CrashCause::None && game.score().totalScore > 0);
    assert(game.score().autopilotUsed == assisted);
    assert(game.bestScore(game.mission().id) == 0);
}

void checkLesson(int mode) {
    GameSimulation game;
    game.startScenario(mode, 20000);
    assert(game.isTraining() && game.scenario() == mode && game.dayKey() == 0);
    assert(game.rocket().throttle == (mode == 2 ? 0.35 : 0.33));
    if (mode == 2) {
        // Throttle, boost and direct slider input cannot bypass the governor.
        game.setDirectThrottle(0.9);
        game.step(0.05, {.throttleDown = true, .boostHold = true, .cutEngines = true});
        assert(game.rocket().throttle == 0.35 && game.rocket().activeEngines == 3);
    }
    finish(game);
    assert(game.phase() == GamePhase::Crashed);
    game.restartMission();
    game.setAutopilot(true);
    finish(game);
    checkSuccess(game, true);
    const double demoTime = game.missionTime();
    const auto demo = game.score();
    assert(demoTime > 7.5 && demoTime < 8.5);

    // Reproduce the demonstration with player controls on the same checkpoint.
    game.restartMission();
    assert(!game.autopilotEnabled() && game.scenario() == mode);
    for (int tick = 0; tick < 300; ++tick) {
        game.step(1.0 / 120, {.throttleUp = mode == 3 && (tick == 60 || tick == 120),
                             .steerLeft = tick >= 240 && tick < 258});
    }
    finish(game);
    checkSuccess(game, false);
    assert(game.missionTime() == demoTime && game.score().totalScore == demo.totalScore);
    assert(std::abs(game.score().alignmentErrorM - demo.alignmentErrorM) < 1e-8);
}

void checkScenario(int mode, int day, int baseMission) {
    GameSimulation game;
    game.startScenario(mode, day);
    assert(game.phase() == GamePhase::Flying && !game.isTraining());
    assert(static_cast<int>(game.mission().id) == baseMission);
    const auto launch = game.rocket();
    const double wind = game.currentWind();
    game.setAutopilot(true);
    finish(game, 30);
    checkSuccess(game, true);
    const int score = game.score().totalScore;
    const double time = game.missionTime();
    game.restartMission();
    assert(game.scenario() == mode && game.dayKey() == (mode == 4 ? day : 0));
    assert(game.missionTime() == 0.0 && game.currentWind() == wind);
    assert(game.rocket().pos.x == launch.pos.x && game.rocket().altitudeBase == launch.altitudeBase);
    finish(game, 144);
    checkSuccess(game, true);
    assert(game.score().totalScore == score && game.missionTime() == time);
}

void checkDaily() {
    for (int day = 20000; day < 20366; ++day) checkScenario(4, day, day % 4);
    GameSimulation game;
    const auto stockFuel = game.spec().initialFuelMass;
    game.startScenario(4, 20000);
    assert(game.rocket().fuelMass == stockFuel * 0.8);
    game.restartMission();
    assert(game.rocket().fuelMass == stockFuel * 0.8);
    game.startScenario(4, 20002);
    assert(game.landingLimits().maxOffsetM == 16.0);
    const auto original = game.mission();
    game.startScenario(4, 20006);
    assert(game.mission().id == original.id && game.mission().baseWind != original.baseWind);
    assert(game.mission().startX != original.startX && game.mission().startY != original.startY);
    game.startScenario(4, 20002);
    assert(game.mission().baseWind == original.baseWind && game.mission().startX == original.startX);

    // Even an unassisted daily landing must not overwrite a campaign record.
    game.setDirectThrottle(0.54);
    for (int tick = 0; tick < 31; ++tick) game.step(0.05, {.steerLeft = tick >= 10});
    finish(game);
    checkSuccess(game, false);
    game.restartMission();
    game.setAutopilot(true);
    game.step(0.05, {});
    game.step(0.05, {.cutEngines = true});
    assert(!game.autopilotEnabled());
    finish(game);
    assert(game.score().autopilotUsed);
    game.startTraining();
    assert(game.scenario() == 1 && game.dayKey() == 0 && game.isTraining());
    game.startScenario(4, 20003);
    game.loadMission(MissionId::StarbaseCrosswind);
    assert(game.scenario() == 0 && game.dayKey() == 0 && !game.isTraining());
    game.startScenario(0, 20002);
    assert(game.mission().id == MissionId::StarbaseCrosswind && game.phase() == GamePhase::Flying);
}

void checkPlanets() {
    GameSimulation game;
    game.startScenario(8, 0);
    const double vy = game.rocket().vel.y;
    assert(game.mission().gravity == 1.62 && game.spec().name == "LUNA");
    game.toggleSAS(); // Pure free fall, without attitude thruster forces.
    for (int i = 0; i < 60; ++i) game.step(1.0 / 60, {});
    assert(std::abs(game.rocket().vel.y - vy + 1.62) < 1e-9);
    assert(game.currentWind() == 0 && game.rocket().dynamicPressure == 0);
    assert(game.consumeAudioState().windIntensity == 0);
    game.toggleSAS();
    game.restartMission();
    game.setDirectThrottle(0.40);
    finish(game);
    checkSuccess(game, false);

    game.startScenario(9, 0);
    assert(game.mission().gravity == 3.71 && game.spec().name == "ARES");
    assert(game.rocket().dynamicPressure > 0 && game.rocket().dynamicPressure < 10);
    game.setDirectThrottle(0.46);
    for (int tick = 0; tick < 35; ++tick) game.step(0.05, {.steerRight = tick >= 20});
    finish(game);
    checkSuccess(game, false);

    game.loadMission(MissionId::Falcon9LZ1, true);
    assert(game.mission().gravity == kGravity && game.mission().surfaceDensity == 1.225);
    assert(game.spec().singleEngineThrust == getRocketSpec(VehicleType::Falcon9).singleEngineThrust);
}

} // namespace

int main() {
    assert(getAllMissions().size() == 4);
    checkLesson(2);
    checkLesson(3);
    checkDaily();
    checkScenario(5, 0, 0);
    checkScenario(6, 0, 2);
    checkScenario(7, 0, 3);
    checkScenario(8, 0, 2);
    checkScenario(9, 0, 2);
    checkPlanets();
    std::cout << "Flight lessons, 366 daily challenges and five special missions passed\n";
}
