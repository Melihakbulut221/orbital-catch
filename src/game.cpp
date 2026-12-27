#include "game.hpp"
#include <cmath>

namespace spacex {

std::vector<MissionConfig> getAllMissions() {
    return {
        MissionConfig{
            MissionId::StarbaseIFT5,
            "MISSION 1: STARBASE IFT-5",
            "Super Heavy Booster  |  Mechazilla Chopstick Catch",
            VehicleType::SuperHeavy,
            LandingTargetType::MechazillaChopsticks,
            /*startX*/ 88.0,
            /*startY*/ 520.0,
            /*startVx*/ -11.0,
            /*startVy*/ -70.0,
            /*startAngleDeg*/ -6.0,
            /*startOmegaDeg*/ 0.0,
            /*baseWind*/ 1.0,
            /*windGustAmp*/ 0.8,
            /*waveAmplitude*/ 0.0
        },
        MissionConfig{
            MissionId::StarbaseCrosswind,
            "MISSION 2: CROSSWIND STARBASE",
            "Super Heavy Booster  |  Heavy Crosswind & Fast Approach",
            VehicleType::SuperHeavy,
            LandingTargetType::MechazillaChopsticks,
            /*startX*/ 120.0,
            /*startY*/ 590.0,
            /*startVx*/ -14.5,
            /*startVy*/ -82.0,
            /*startAngleDeg*/ -9.0,
            /*startOmegaDeg*/ 1.0,
            /*baseWind*/ -4.8,
            /*windGustAmp*/ 3.2,
            /*waveAmplitude*/ 0.0
        },
        MissionConfig{
            MissionId::Falcon9LZ1,
            "MISSION 3: FALCON 9 LZ-1",
            "Falcon 9 First Stage  |  Cape Canaveral Concrete Pad",
            VehicleType::Falcon9,
            LandingTargetType::LandingZonePad,
            /*startX*/ -85.0,
            /*startY*/ 490.0,
            /*startVx*/ 18.0,
            /*startVy*/ -72.0,
            /*startAngleDeg*/ 9.0,
            /*startOmegaDeg*/ 0.0,
            /*baseWind*/ 2.5,
            /*windGustAmp*/ 1.8,
            /*waveAmplitude*/ 0.0
        },
        MissionConfig{
            MissionId::Falcon9DroneShip,
            "MISSION 4: OCISLY DRONE SHIP",
            "Falcon 9 First Stage  |  Rolling Ocean Platform",
            VehicleType::Falcon9,
            LandingTargetType::DroneShipOCISLY,
            /*startX*/ 95.0,
            /*startY*/ 540.0,
            /*startVx*/ -21.0,
            /*startVy*/ -78.0,
            /*startAngleDeg*/ -10.0,
            /*startOmegaDeg*/ -1.0,
            /*baseWind*/ -4.8,
            /*windGustAmp*/ 3.2,
            /*waveAmplitude*/ 1.35
        }
    };
}

RocketSpec getRocketSpec(VehicleType type) {
    if (type == VehicleType::SuperHeavy) {
        return RocketSpec{
            VehicleType::SuperHeavy,
            "SUPER HEAVY B12",
            /*height*/ 71.0,
            /*diameter*/ 9.0,
            /*dryMass*/ 230000.0,
            /*maxFuelMass*/ 95000.0,
            /*initialFuelMass*/ 85000.0,
            /*totalEngines*/ 33,
            /*highBurnEngines*/ 13,
            /*hoverEngines*/ 3,
            /*singleEngineThrust*/ 2250000.0, // 2.25 MN Raptor 2
            /*isp*/ 330.0,
            /*maxGimbalRad*/ 15.0 * kDegToRad,
            /*rcsTorque*/ 28000000.0,         // Crisp attitude authority
            /*rcsLateralForce*/ 220000.0,
            /*dragCoeffAxial*/ 0.85,
            /*dragCoeffNormal*/ 1.65,
            /*gridFinAuthority*/ 55000.0,
            /*catchPinHeightFromBase*/ 61.5,
            /*legSpanHeight*/ 0.0,
            /*legWidth*/ 9.0
        };
    }
    return RocketSpec{
        VehicleType::Falcon9,
        "FALCON 9 B1080",
        /*height*/ 47.0,
        /*diameter*/ 3.7,
        /*dryMass*/ 25600.0,
        /*maxFuelMass*/ 10500.0,
        /*initialFuelMass*/ 9200.0,
        /*totalEngines*/ 9,
        /*highBurnEngines*/ 3,
        /*hoverEngines*/ 1,
        /*singleEngineThrust*/ 845000.0, // 845 kN Merlin 1D
        /*isp*/ 282.0,
        /*maxGimbalRad*/ 13.0 * kDegToRad,
        /*rcsTorque*/ 2400000.0,
        /*rcsLateralForce*/ 28000.0,
        /*dragCoeffAxial*/ 0.72,
        /*dragCoeffNormal*/ 1.45,
        /*gridFinAuthority*/ 7500.0,
        /*catchPinHeightFromBase*/ 0.0,
        /*legSpanHeight*/ 2.6,
        /*legWidth*/ 18.0
    };
}

GameSimulation::GameSimulation()
    : rng_(133742) {
    loadMission(MissionId::StarbaseIFT5, false);
}

double GameSimulation::randRange(double lo, double hi) {
    std::uniform_real_distribution<double> dist(lo, hi);
    return dist(rng_);
}

void GameSimulation::loadMission(MissionId id, bool startImmediately) {
    auto missions = getAllMissions();
    int idx = clamp(static_cast<int>(id), 0, static_cast<int>(missions.size()) - 1);
    mission_ = missions[idx];
    scenario_ = Scenario::Campaign;
    dayKey_ = 0;
    setAutopilot(false);
    prepareMission(startImmediately);
}

void GameSimulation::startTraining() {
    startScenario(static_cast<int>(Scenario::Throttle), 0);
}

void GameSimulation::freeFlight(int mission, double altitude, double fuelPct, double wind, double wave,
                                double gravity, double powerPct, bool singleIgnition) {
    const auto missions = getAllMissions();
    mission_ = missions[std::clamp(mission, 0, 3)];
    scenario_ = Scenario::FreeFlight;
    dayKey_ = 0;
    // For a short final, move the start closer to the target and reduce entry speed
    // rather than dropping the player into the standard 70+ m/s dive 120 m up.
    const double y = clamp(altitude, 120.0, 1200.0);
    const double scale = std::min(1.0, y / mission_.startY);
    mission_.startY = y;
    mission_.startX *= scale;
    mission_.startVx *= scale;
    mission_.startVy *= scale;
    mission_.startAngleDeg *= scale;
    mission_.startOmegaDeg *= scale;
    mission_.gravity = clamp(gravity, 1.62, 12.0);
    mission_.baseWind = clamp(wind, -15.0, 15.0);
    mission_.windGustAmp = 0.0;
    mission_.waveAmplitude = mission_.target == LandingTargetType::DroneShipOCISLY
                               ? clamp(wave, 0.0, 4.0) : 0.0;
    freeSingleIgnition_ = singleIgnition;
    freeFuel_ = clamp(fuelPct, 30.0, 100.0) * 0.01;
    freePower_ = clamp(powerPct, 70.0, 130.0) * 0.01;
    prepareMission(false);
    startGame();
}

void GameSimulation::startScenario(int mode, int day) {
    scenario_ = static_cast<Scenario>(mode);
    dayKey_ = scenario_ == Scenario::Daily ? day : 0;
    const auto missions = getAllMissions();
    switch (scenario_) {
    case Scenario::Throttle:
    case Scenario::Steering:
    case Scenario::FinalApproach: {
        // The last two lessons share one checkpoint. Keep the same mass, catch
        // rules and controls so a short correction transfers to manual flight.
        const bool trimOnly = scenario_ == Scenario::Throttle;
        mission_ = {
            MissionId::StarbaseIFT5, "TRAINING: TOWER CATCH",
            trimOnly ? "Throttle practice" : scenario_ == Scenario::Steering
                ? "Steering practice" : "Final approach",
            VehicleType::SuperHeavy, LandingTargetType::MechazillaChopsticks,
            0.0, trimOnly ? 125.0 : 108.0, trimOnly ? 0.0 : 0.69, trimOnly ? -6.0 : -6.5,
            0.0, 0.0, 0.0, 0.0, 0.0
        };
        break;
    }
    case Scenario::FreeFlight:
        freeFlight(0, 520, 100, 1, 0);
        return;
    case Scenario::PadApproach:
    case Scenario::ShipApproach: {
        const bool sea = scenario_ == Scenario::ShipApproach;
        mission_ = missions[sea ? 3 : 2];
        mission_.title = sea ? "DECK APPROACH" : "PAD APPROACH";
        mission_.startY = 150.0;
        mission_.startX = sea ? 6.0 : -4.0;
        mission_.startVx = sea ? -0.52 : 0.36;
        mission_.startVy = sea ? -15.55 : -15.9;
        mission_.startAngleDeg = mission_.startOmegaDeg = 0.0;
        mission_.baseWind = sea ? -1.0 : 0.0;
        mission_.windGustAmp = sea ? 0.4 : 0.0;
        mission_.waveAmplitude = sea ? 1.2 : 0.0;
        break;
    }
    case Scenario::LastIgnition:
        mission_ = missions[2];
        mission_.title = "LAST IGNITION";
        mission_.baseWind = 5.9;
        mission_.windGustAmp = 2.2;
        break;
    case Scenario::FullSpeed:
    case Scenario::Brake:
        // The same mission, engine and collision limits as the real first catch.
        mission_ = missions[0];
        break;
    case Scenario::Daily: {
        // UTC day is supplied by the host. Use raw standardized engine outputs
        // instead of implementation-specific distributions or the particles RNG.
        mission_ = missions[static_cast<uint32_t>(day) % missions.size()];
        std::mt19937 seed(static_cast<uint32_t>(day));
        const auto variation = [&seed] { return seed() / 2147483648.0 - 1.0; };
        mission_.startX += 6.0 * variation();
        mission_.startY += 14.0 * variation();
        mission_.baseWind += 1.8 * variation();
        mission_.windGustAmp *= 1.0 + 0.30 * variation();
        mission_.waveAmplitude *= 1.0 + 0.25 * variation();
        break;
    }
    case Scenario::Night:
        mission_ = missions[0];
        mission_.title = "NIGHT CATCH";
        mission_.baseWind = -2.4;
        mission_.windGustAmp = 1.6;
        break;
    case Scenario::Fog:
        mission_ = missions[2];
        mission_.title = "FOG LANDING";
        mission_.baseWind = -1.2;
        mission_.windGustAmp = 1.1;
        break;
    case Scenario::Storm:
        mission_ = missions[3];
        mission_.title = "STORM LANDING";
        mission_.baseWind = -7.5;
        mission_.windGustAmp = 5.0;
        mission_.waveAmplitude = 2.25;
        break;
    case Scenario::Moon:
        mission_ = {MissionId::Falcon9LZ1, "LUNA", "Lunar landing",
                    VehicleType::Falcon9, LandingTargetType::LandingZonePad,
                    -40.0, 155.0, 4.0, -17.0, 4.0, 0.0, 0.0, 0.0, 0.0, 1.62, 0.0};
        break;
    case Scenario::Mars:
        mission_ = {MissionId::Falcon9LZ1, "ARES", "Mars landing",
                    VehicleType::Falcon9, LandingTargetType::LandingZonePad,
                    60.0, 205.0, -7.0, -26.0, -6.0, 0.0, 1.4, 0.8, 0.0, 3.71, 0.020};
        break;
    case Scenario::Campaign:
    default:
        loadMission(mission_.id, false);
        startGame();
        return;
    }
    prepareMission(false);
    startGame();
}

void GameSimulation::resetClock() {
    // Title animation and partial frames must not shift the launch conditions.
    simTime_ = missionTime_ = physicsAccum_ = 0.0;
    currentWind_ = mission_.baseWind + mission_.windGustAmp * 0.35 * std::sin(1.4);
    tower_.beaconPhase = droneShip_.wavePhase = 0.0;
    updateDroneShip(0.0);
    rng_.seed(133742);
}

void GameSimulation::prepareMission(bool startImmediately) {
    spec_ = getRocketSpec(mission_.vehicle);
    if (scenario_ == Scenario::FreeFlight) {
        spec_.initialFuelMass *= freeFuel_;
        spec_.singleEngineThrust *= freePower_;
    }
    if (scenario_ == Scenario::Daily && mission_.id == MissionId::StarbaseIFT5) {
        // Fuel-limited rotation. Keep tank capacity unchanged so mass and COM reflect the smaller load.
        spec_.initialFuelMass *= 0.80;
    }
    if (scenario_ == Scenario::Moon || scenario_ == Scenario::Mars) {
        // Common landing gear and hull, with propulsion sized for each gravity.
        const bool moon = scenario_ == Scenario::Moon;
        spec_.name = moon ? "LUNA" : "ARES";
        spec_.dryMass = moon ? 20500.0 : 27000.0;
        spec_.initialFuelMass = spec_.maxFuelMass = moon ? 3500.0 : 5000.0;
        spec_.totalEngines = spec_.highBurnEngines = 3;
        spec_.singleEngineThrust = moon ? 120000.0 : 320000.0;
        spec_.isp = moon ? 355.0 : 330.0;
        spec_.gridFinAuthority = 0.0;
    }

    rocket_ = RocketState{};
    rocket_.fuelMass = spec_.initialFuelMass;
    updateMassProperties();

    // startY is the base (nozzle) altitude above ground
    rocket_.angle = mission_.startAngleDeg * kDegToRad;
    rocket_.omega = mission_.startOmegaDeg * kDegToRad;
    rocket_.pos.x = mission_.startX + rocket_.comFromBase * std::sin(rocket_.angle);
    rocket_.pos.y = mission_.startY + rocket_.comFromBase * std::cos(rocket_.angle);
    rocket_.vel = {mission_.startVx, mission_.startVy};
    rocket_.altitudeBase = mission_.startY;
    rocket_.throttle = 0.0;
    rocket_.actualThrottle = 0.0;
    rocket_.activeEngines = 0;

    // Configure tower / drone ship
    tower_ = ChopstickTower{};
    tower_.enabled = (mission_.target == LandingTargetType::MechazillaChopsticks);
    tower_.carriageY = tower_.defaultCarriageY;
    tower_.armClosure = 0.0;
    tower_.state = ChopstickState::OpenWaiting;
    tower_.waterDelugeIntensity = 0.0;

    droneShip_ = DroneShip{};

    particles_.clear();
    shockwaves_.clear();
    score_ = ScoreBreakdown{};
    audioState_ = AudioCueState{};

    resetClock();
    previousTrim_ = 0;
    brakeTick_ = brakeHeld_ = 0;
    brakeReleased_ = false;
    bridgeThrottle_ = bridgeSteering_ = true;
    bridgeEarlyHold_ = false;
    guidance_ = {};
    ignition_ = usesSingleIgnition() ? 1 : 0;
    prevLegsToggle_ = prevEngineToggle_ = false;
    landedOffsetX_ = 0.0;
    caughtSpringTime_ = 0.0;
    prevThrottle_ = 0.0;
    prevArmClosure_ = 0.0;
    prevCarriageY_ = tower_.carriageY;
    if (!startImmediately) {
        // A new launch from the menu starts in manual mode and in the wide view.
        setAutopilot(false);
        sasEnabled_ = true;
        camera_.mode = CameraMode::DynamicAuto;
    }
    autopilotEverUsed_ = autopilotEnabled_;

    phase_ = startImmediately ? GamePhase::Flying : GamePhase::Title;
    if (isTrimLesson()) {
        rocket_.throttle = rocket_.actualThrottle = prevThrottle_ =
            scenario_ == Scenario::Steering ? 0.35 : 0.33;
    }
    // Keep launch and retry telemetry identical without advancing time.
    if (scenario_ == Scenario::PadApproach || scenario_ == Scenario::ShipApproach)
        rocket_.throttle = rocket_.actualThrottle = prevThrottle_ = 0.29;
    if (scenario_ != Scenario::Campaign && scenario_ != Scenario::Brake && scenario_ != Scenario::FullSpeed)
        stepPhysics(0.0, 0.0, false);

    // Initial camera framing (keeps OLM/ground cleanly above bottom HUD bar)
    camera_.center = {10.0, 92.0};
    camera_.viewHeightMeters = 310.0;
    camera_.shakeMagnitude = 0.0;
    camera_.shakeOffset = {0.0, 0.0};
    if (startImmediately) updateCamera(0.0, true);
}

void GameSimulation::startGame() {
    if (phase_ == GamePhase::Title) {
        resetClock();
        phase_ = GamePhase::Flying;
        updateCamera(0.0, true);
    } else if (phase_ != GamePhase::Flying) {
        restartManual();
    }
}

void GameSimulation::restartMission() {
    // Training retries always hand the controls back to the player.
    prepareMission(!isTraining());
    if (isTraining()) startGame();
}

void GameSimulation::restartManual() {
    // Reuse the exact mission and UTC seed, even for an archived daily run.
    prepareMission(false);
    startGame();
}

void GameSimulation::nextMission() {
    if (isTraining()) {
        loadMission(MissionId::StarbaseIFT5, false);
        startGame();
        return;
    }
    int next = (static_cast<int>(mission_.id) + 1) % 4;
    loadMission(static_cast<MissionId>(next), true);
}

void GameSimulation::toggleAutopilot() {
    setAutopilot(!autopilotEnabled_);
}

void GameSimulation::setAutopilot(bool enabled) {
    autopilotEnabled_ = enabled;
    if (enabled) {
        autopilotEverUsed_ = true;
    }
}

void GameSimulation::cycleCameraMode() {
    int next = (static_cast<int>(camera_.mode) + 1) % 3;
    camera_.mode = static_cast<CameraMode>(next);
}

void GameSimulation::updateMassProperties() {
    double fuelFrac = clamp(rocket_.fuelMass / spec_.maxFuelMass, 0.0, 1.0);
    rocket_.mass = spec_.dryMass + rocket_.fuelMass;
    // Center of mass shifts slightly lower when tanks have liquid propellant at the bottom
    double emptyCom = spec_.height * 0.44;
    double fullCom = spec_.height * 0.33;
    rocket_.comFromBase = lerp(emptyCom, fullCom, fuelFrac);

    // Cylinder rod inertia approximation: (1/12) m L^2
    rocket_.momentOfInertia = (1.0 / 12.0) * rocket_.mass * spec_.height * spec_.height * 0.85;
}

LandingLimits GameSimulation::landingLimits() const {
    if (tower_.enabled) return {7.8, 5.2, 9.5, 4.3, 18.0};
    const double padRadius = scenario_ == Scenario::Daily ? 16.0 : 24.0;
    const double halfWidth = mission_.target == LandingTargetType::DroneShipOCISLY
                                 ? droneShip_.width * 0.5 - 2.0 : padRadius;
    return {7.2, 4.5, 8.5, halfWidth, 0.0};
}

double GameSimulation::targetLandingX() const {
    if (mission_.target == LandingTargetType::MechazillaChopsticks) {
        return tower_.catchTargetX;
    }
    if (mission_.target == LandingTargetType::DroneShipOCISLY) return droneShip_.x;
    return 0.0;
}

double GameSimulation::targetLandingY() const {
    if (mission_.target == LandingTargetType::MechazillaChopsticks) {
        return tower_.carriageY;
    }
    if (mission_.target == LandingTargetType::DroneShipOCISLY) {
        return droneShip_.currentY + droneShip_.deckHeight;
    }
    return 1.2; // Concrete pad deck height
}

bool GameSimulation::isWithinCatchEnvelope() const {
    if (mission_.target != LandingTargetType::MechazillaChopsticks) {
        return false;
    }
    Vec2 pinPos = rocket_.catchPinCenterWorld(spec_);
    double dx = std::abs(pinPos.x - tower_.catchTargetX);
    double dy = std::abs(pinPos.y - tower_.carriageY);
    const auto limits = landingLimits();
    // Illuminate the guide a few metres before actual pin contact.
    return dx <= limits.maxOffsetM && dy >= -4.0 && dy <= 5.5 && rocket_.vel.y <= 1.8 &&
           limits.checkMotion(rocket_.vel.y, rocket_.vel.x, rocket_.angle * kRadToDeg,
                              rocket_.omega * kRadToDeg) == CrashCause::None;
}

void GameSimulation::computeAutopilot(double /*dt*/, double& cmdThrottle, double& cmdSteer, bool& wantHighBurn) {
    // Authentic SpaceX-style PD + glideslope + hoverslam guidance controller
    double targetX = targetLandingX();
    Vec2 refPoint = (mission_.target == LandingTargetType::MechazillaChopsticks)
                        ? rocket_.catchPinCenterWorld(spec_)
                        : rocket_.nozzleWorldPos();

    double targetY = targetLandingY();
    if (mission_.target != LandingTargetType::MechazillaChopsticks) {
        targetY += spec_.legSpanHeight;
    }

    double altErr = refPoint.y - targetY; // meters remaining above catch pins / pad

    // Real SpaceX Flight 5 safety: when approaching Mechazilla tower (on the left at x=-17m),
    // aim offshore (+X) during high-speed descent so the booster NEVER clips the tower,
    // then translate smoothly from +24m -> 0m straight between the open chopsticks!
    double aimX = targetX;
    if (tower_.enabled && !isTrimLesson()) {
        if (altErr > 68.0) {
            aimX = targetX + 24.0;
        } else if (altErr > 14.0) {
            double blend = clamp((altErr - 14.0) / 54.0, 0.0, 1.0);
            aimX = targetX + 24.0 * blend;
        }
    }

    double xErr = aimX - refPoint.x; // + means aim point is to our right
    double trueXErr = std::abs(targetX - refPoint.x);

    // Kinematic square-root braking velocity law: stops cleanly at aimX with ZERO overshoot!
    double maxLatSpeed = (altErr > 90.0) ? 13.0 : (altErr > 30.0 ? 7.5 : 4.2);
    double brakeAccel = 1.15; // m/s^2 conservative lateral deceleration budget
    double absX = std::abs(xErr);
    double desiredSpeed = (absX < 2.5)
                              ? (absX * 0.72)
                              : std::min(maxLatSpeed, std::sqrt(2.0 * brakeAccel * absX));
    double desiredVx = (xErr >= 0.0) ? desiredSpeed : -desiredSpeed;

    // Hard tower-protection wall on the left side of Mechazilla!
    if (tower_.enabled && refPoint.x < targetX + 3.0 && desiredVx < 0.0) {
        desiredVx = std::max(desiredVx, -1.2);
    }
    if (tower_.enabled && refPoint.x < targetX - 1.5) {
        desiredVx = std::max(desiredVx, 3.5);
    }

    // Track platform velocity only on final approach. Following every ocean
    // oscillation at high altitude invites unnecessary steering reversals.
    const double deckWeight = clamp((40.0 - altErr) / 30.0, 0.0, 1.0);
    const Vec2 closing = rocket_.vel - droneShip_.velocity * deckWeight;
    double vxErr = desiredVx - closing.x;

    // Vertical guidance: compute safe hoverslam profile
    double hoverMaxThrust = spec_.hoverEngines * spec_.singleEngineThrust;
    double highMaxThrust = spec_.highBurnEngines * spec_.singleEngineThrust;
    double hoverNetAccel = std::max(2.0, (hoverMaxThrust / rocket_.mass) * 0.72 - mission_.gravity);

    // If still aligning laterally near the target, hover briefly above the catch/pad envelope
    double alignTol = tower_.enabled ? 3.2 : 10.0;
    double holdOffset = 0.0;
    if (trueXErr > alignTol && altErr < 32.0) {
        holdOffset = 14.0;
    }

    double effAlt = std::max(0.0, altErr - holdOffset);
    double desiredVy = -2.0;
    if (effAlt > 2.5) {
        desiredVy = -std::sqrt(2.0 * hoverNetAccel * effAlt * 0.54);
        desiredVy = clamp(desiredVy, -88.0, -2.0);
    } else if (holdOffset > 0.1) {
        // Hold altitude cleanly while translating laterally into catch corridor
        desiredVy = clamp((holdOffset - altErr) * 0.55, -2.2, 2.2);
    } else {
        // Final gentle settle onto chopsticks / pad
        desiredVy = -2.1;
    }

    double vyErr = desiredVy - closing.y; // positive = need more upward thrust
    double requiredAccel = mission_.gravity + vyErr * 1.45;
    double cosTheta = std::max(0.5, std::cos(rocket_.angle));
    double requiredThrust = std::max(0.0, rocket_.mass * requiredAccel / cosTheta);

    // Wait for realistic hoverslam ignition timing while high up — UNLESS lateral braking is needed!
    double stoppingDistHover = (rocket_.vel.y < 0.0)
                                   ? (rocket_.vel.y * rocket_.vel.y) / (2.0 * hoverNetAccel * 0.70)
                                   : 0.0;
    bool needLateralBraking = tower_.enabled && (refPoint.x < 52.0 && rocket_.vel.x < -3.0);

    if (!needLateralBraking && altErr > stoppingDistHover + 75.0 && rocket_.vel.y > -78.0 && std::abs(xErr) < 55.0) {
        cmdThrottle = 0.0;
        wantHighBurn = false;
    } else {
        wantHighBurn = (requiredThrust > hoverMaxThrust * 0.96) ||
                       (rocket_.vel.y < -42.0 && altErr < stoppingDistHover * 1.35);
        double maxAvailable = wantHighBurn ? highMaxThrust : hoverMaxThrust;
        cmdThrottle = clamp(requiredThrust / maxAvailable, 0.0, 1.0);
        if (cmdThrottle > 0.01 && cmdThrottle < 0.16) {
            cmdThrottle = 0.16;
        }
    }

    // Desired tilt angle: full lateral authority during approach/hover, strictly upright during final settle!
    double desiredAngle = 0.0;
    if (cmdThrottle > 0.05) {
        double maxTiltDeg = 13.5;
        if (holdOffset > 0.1) {
            maxTiltDeg = 13.5; // Actively hovering to finish horizontal alignment
        } else if (altErr < 6.0) {
            maxTiltDeg = 2.2;  // Final vertical settle: dead upright!
        } else if (altErr < 16.0) {
            maxTiltDeg = lerp(2.2, 6.5, (altErr - 6.0) / 10.0);
        } else if (altErr > 90.0) {
            maxTiltDeg = 18.0;
        }
        double windCompRad = clamp(-currentWind_ * 0.004, -0.035, 0.035);
        const double gain = mission_.target == LandingTargetType::DroneShipOCISLY && altErr < 90.0
                          ? 0.050 : 0.075;
        desiredAngle = clamp(vxErr * gain + windCompRad,
                             -maxTiltDeg * kDegToRad, maxTiltDeg * kDegToRad);
    }

    // Attitude PD controller -> cmdSteer in [-1, 1]
    double angleErr = desiredAngle - rocket_.angle;
    cmdSteer = clamp(angleErr * 5.8 - rocket_.omega * 3.1, -1.0, 1.0);

    // Auto-deploy Falcon 9 landing legs
    if (spec_.type == VehicleType::Falcon9 && altErr < 95.0) {
        rocket_.legsCommanded = true;
    }
}

namespace {
constexpr int kBrakeStart = 600;  // 5.0 sim seconds at 120 Hz.
constexpr int kBridgeLead = 30;  // Full-speed practice accepts a new press up to 250 ms early.
constexpr int kReleaseMin = 93;   // Four valid ticks on this particular M1 route.
constexpr int kReleaseMax = 96;
constexpr int kBrakeCap = 102;    // A missed release plays out a real late attempt.
}

BrakeStage GameSimulation::brakeStage() const {
    if (brakeTick_ < kBrakeStart) return BrakeStage::Approach;
    if (brakeHeld_ == 0) return BrakeStage::Ready;
    if (brakeHeld_ > kReleaseMax) return BrakeStage::Late;
    if (brakeReleased_) return brakeHeld_ < kReleaseMin ? BrakeStage::Early : BrakeStage::OnTime;
    return brakeHeld_ < kReleaseMin ? BrakeStage::Holding : BrakeStage::Release;
}

void GameSimulation::updateBurnGuidance(bool boosting) {
    // The ordinary cluster is for trimming. BURN commands the full landing
    // cluster; its cue is separate from the low-thrust stopping distance.
    guidance_ = {};
    if (scenario_ == Scenario::FullSpeed) {
        const double time = (kBrakeStart - brakeTick_) / 120.0;
        if (brakeReleased_) guidance_ = {BurnCue::Finished, 0.0, 0.0};
        else if (bridgeEarlyHold_) guidance_ = {BurnCue::Release, 0.0, 0.0};
        else if (brakeHeld_ > 0) {
            const double remaining = (kReleaseMax - brakeHeld_) / 120.0;
            guidance_ = {remaining <= 0.125 ? BurnCue::Release : BurnCue::Hold, remaining, 0.0};
        } else {
            guidance_ = {time > 1.5 ? BurnCue::None : time > kBridgeLead / 120.0 ? BurnCue::Prepare : BurnCue::Press,
                         std::max(0.0, time), 0.0};
        }
        return;
    }
    if (isTrimLesson() || scenario_ == Scenario::PadApproach || scenario_ == Scenario::ShipApproach ||
        scenario_ == Scenario::Brake || ignition_ < 0 ||
        rocket_.fuelMass <= 1.0 || phase_ != GamePhase::Flying) return;

    const double down = -relativeVelocity().y;
    const double gap = (tower_.enabled ? rocket_.catchPinCenterWorld(spec_).y
                                        : rocket_.nozzleWorldPos().y - spec_.legSpanHeight)
                       - targetLandingY();
    const double vertical = std::cos(rocket_.angle + rocket_.gimbalAngle);
    const double thrustPerKg = spec_.singleEngineThrust * vertical / rocket_.mass;
    const double full = spec_.highBurnEngines * thrustPerKg - mission_.gravity;
    if (full < 1.0 || gap <= 0.0) return;
    const double normal = rocket_.throttle < 0.02 ? 0.0 :
        (0.16 + 0.84 * rocket_.throttle) * spec_.hoverEngines * thrustPerKg;
    const double support = clamp(normal / mission_.gravity, 0.0, 1.0);
    // Keep settling room when the trim thrust will support the vehicle.
    // At low throttle the end of the burn must occur much closer to contact.
    const double spool = (1.0 - rocket_.actualThrottle) * 0.084;
    const double margin = (tower_.enabled ? 0.95 : 0.56) * support * support + spool;
    guidance_.altitude = std::max(0.0, down) * (std::max(0.0, down) / (2.0 * full) + margin);
    if (boosting) {
        const double terminal = landingLimits().maxDescentSpeed * 0.8;
        const double excess = normal - mission_.gravity;
        const double coastSpeed = std::sqrt(std::max(0.0, terminal * terminal +
                                    2.0 * clamp(excess, -mission_.gravity, 3.0) * gap));
        const double residual = std::max(0.0, rocket_.actualThrottle - rocket_.throttle) *
                                0.084 * 0.84 * spec_.hoverEngines * thrustPerKg;
        const double seconds = (down - coastSpeed - residual) / full + spool;
        guidance_.cue = seconds <= 0.0 ? BurnCue::Release : BurnCue::Hold;
        guidance_.eta = std::max(0.0, seconds);
    } else if (down > 12.0 && rocket_.activeEngines <= spec_.hoverEngines) {
        const double coastAccel = mission_.gravity - normal;
        const double closingRate = std::max(1.0, down + coastAccel * (down / full + margin));
        const double eta = (gap - guidance_.altitude) / closingRate;
        guidance_.eta = std::max(0.0, eta);
        guidance_.cue = eta <= 0.0 ? BurnCue::Press : eta < 1.5 ? BurnCue::Prepare : BurnCue::None;
    }
}

void GameSimulation::stepBrake(double dt, bool boostHeld) {
    // The instructor supplies throttle and steering on an ordinary M1 flight.
    // Only the instant of releasing BURN is varied. Pause at ignition until
    // pressed. Stretch the four valid release ticks into half a wall second.
    constexpr double tick = 1.0 / 120.0;
    if (autopilotEnabled_ && boostHeld) setAutopilot(false);
    if (!brakeReleased_ && brakeHeld_ > 0 && !autopilotEnabled_ && !boostHeld) {
        brakeReleased_ = true;
        // Don't spend a partial slow tick as ordinary flight time on release.
        physicsAccum_ = 0.0;
    }
    physicsAccum_ += std::min(dt, 0.05);
    while (phase_ == GamePhase::Flying) {
        if (brakeTick_ == kBrakeStart && !autopilotEnabled_ && !boostHeld) {
            physicsAccum_ = 0.0;
            return;
        }
        const bool burning = brakeTick_ >= kBrakeStart && !brakeReleased_;
        const double interval = burning && brakeHeld_ >= 90 && brakeHeld_ <= kReleaseMax
                                    ? tick * 15.0 : tick;
        if (physicsAccum_ + 1e-12 < interval) return;
        physicsAccum_ = std::max(0.0, physicsAccum_ - interval);
        if (brakeTick_ == 60) rocket_.throttle = 0.35;
        ControlInput controls{};
        controls.steerRight = brakeTick_ >= 120 && brakeTick_ < 216;
        controls.boostHold = burning;
        stepFixed(tick, controls);
        ++brakeTick_;
        if (burning) {
            ++brakeHeld_;
            if (brakeHeld_ >= kBrakeCap || (autopilotEnabled_ && brakeHeld_ >= kReleaseMax))
                brakeReleased_ = true;
        }
    }
    physicsAccum_ = 0.0;
}

void GameSimulation::step(double dt, const ControlInput& input) {
    if (dt <= 0.0) return;
    if (scenario_ == Scenario::Brake && phase_ == GamePhase::Flying) {
        stepBrake(dt, input.boostHold);
        return;
    }
    // Toggle buttons are edges, not levels. A frame can contain no physics tick
    // (e.g. at 144 Hz or in slow motion), so latch edges before accumulating time.
    if (phase_ == GamePhase::Flying) {
        if (input.toggleLegs && !prevLegsToggle_) toggleLegsCommand();
        if (input.toggleEngineMode && !prevEngineToggle_) rocket_.forceHighBurn = !rocket_.forceHighBurn;
        prevLegsToggle_ = input.toggleLegs;
        prevEngineToggle_ = input.toggleEngineMode;
        if (isTrimLesson() && scenario_ != Scenario::Steering) {
            // One percentage point per key press for the fine throttle exercise.
            const int trim = int(input.throttleUp) - int(input.throttleDown);
            if (trim != 0 && trim != previousTrim_) {
                setAutopilot(false);
                setDirectThrottle(rocket_.throttle + trim * 0.01);
            }
            previousTrim_ = trim;
        }
    }

    // Sample the environment, controls, guidance and collisions on one clock.
    // The 50 ms frame cap bounds work after a suspended or stalled frame.
    constexpr double tick = 1.0 / 120.0;
    physicsAccum_ += std::min(dt, 0.05);
    while (physicsAccum_ + 1e-12 >= tick) {
        physicsAccum_ = std::max(0.0, physicsAccum_ - tick);
        stepFixed(tick, input);
    }
}

void GameSimulation::stepFixed(double dt, const ControlInput& input) {
    simTime_ += dt;

    // Wind varies smoothly with low-frequency gusts
    currentWind_ = mission_.baseWind +
                   mission_.windGustAmp * (0.65 * std::sin(simTime_ * 0.47) +
                                           0.35 * std::sin(simTime_ * 1.31 + 1.4));

    // Tower beacons and ocean waves always animate
    tower_.beaconPhase += dt;
    updateDroneShip(dt);

    if (phase_ == GamePhase::Title) {
        // Gentle scenic title camera framing full Mechazilla tower & OLM clearly above the HUD bar!
        camera_.center.x = lerp(camera_.center.x, 10.0, dt * 1.5);
        camera_.center.y = lerp(camera_.center.y, 110.0, dt * 1.5);
        camera_.viewHeightMeters = lerp(camera_.viewHeightMeters, 300.0, dt * 1.5);
        updateParticles(dt);
        return;
    }

    if (phase_ == GamePhase::Flying) {
        missionTime_ += dt;

        // If player presses manual flight controls, gently disengage autopilot so player takes over seamlessly
        const bool steeringOnly = scenario_ == Scenario::Steering;
        const bool brake = scenario_ == Scenario::Brake;
        const bool bridge = scenario_ == Scenario::FullSpeed;
        const bool throttleInput = input.throttleUp || input.throttleDown || input.boostHold ||
                                   input.cutEngines || input.maxEngines;
        if (!brake && autopilotEnabled_ && ((!steeringOnly && throttleInput) || input.steerLeft || input.steerRight)) {
            autopilotEnabled_ = false;
        }

        double cmdSteer = 0.0;
        bool wantHighBurn = rocket_.forceHighBurn;

        if (bridge) {
            // Flight school checkpoint, at real speed. Either manual axis can
            // override the instructor independently. No invisible AUTO in M1.
            if (input.steerLeft || input.steerRight) bridgeSteering_ = false;
            if (input.throttleUp || input.throttleDown || input.cutEngines || input.maxEngines)
                bridgeThrottle_ = false;
            if (bridgeThrottle_ && brakeTick_ == 60) rocket_.throttle = 0.35;
            if (bridgeSteering_ && brakeTick_ >= 120 && brakeTick_ < 216) cmdSteer = 1.0;
        }
        if (!brake && autopilotEnabled_ && isFinalLesson()) {
            // Demonstrate precisely the inputs a player can repeat. The same
            // engine spool and SAS rates apply on both sides of a takeover.
            const double t = missionTime_ - dt * 0.5;
            rocket_.throttle = steeringOnly || t >= 1.0 ? 0.35 : t >= 0.5 ? 0.34 : 0.33;
            cmdSteer = t >= 2.0 && t < 2.15 ? -1.0 : 0.0;
            wantHighBurn = false;
        } else if (autopilotEnabled_ &&
                   (scenario_ == Scenario::PadApproach || scenario_ == Scenario::ShipApproach)) {
            // Teach the same three one-percent taps available to the pilot.
            const double t = missionTime_ - dt * 0.5;
            rocket_.throttle = t < 0.5 ? 0.29 : t < 0.75 ? 0.30 : t < 1.0 ? 0.31 : 0.32;
            if (t >= 1.5) rocket_.legsCommanded = true;
            wantHighBurn = false;
        } else if (!brake && !bridge && autopilotEnabled_) {
            double apThrottle = 0.0;
            computeAutopilot(dt, apThrottle, cmdSteer, wantHighBurn);
            rocket_.throttle = apThrottle;
        } else {
            if (steeringOnly) {
                rocket_.throttle = 0.35;
                wantHighBurn = false;
            } else if (input.cutEngines) {
                rocket_.throttle = 0.0;
            } else if (input.maxEngines) {
                rocket_.throttle = 1.0;
            } else if (!isTrimLesson()) {
                if (input.throttleUp) {
                    if (rocket_.throttle < 0.16) rocket_.throttle = 0.18;
                    rocket_.throttle = clamp(rocket_.throttle + dt * 0.72, 0.0, 1.0);
                }
                if (input.throttleDown) {
                    rocket_.throttle = clamp(rocket_.throttle - dt * 0.85, 0.0, 1.0);
                    const double minimum = usesSingleIgnition() ? 0.02 : 0.05;
                    if (rocket_.throttle < minimum) rocket_.throttle = 0.0;
                }
            }

            if (input.steerLeft) cmdSteer -= 1.0;
            if (input.steerRight) cmdSteer += 1.0;
        }

        // Effective throttle when Space is held
        double savedThrottle = rocket_.throttle;
        bool boosting = (brake || !autopilotEnabled_) && !steeringOnly && input.boostHold;
        if (bridge) {
            // Practice only. Queue up to 250 ms early, cushion the final
            // 125 ms of a release and cut off at 800 ms. Never alter a score run.
            // Hold-through from before the cue cannot count as a fresh press.
            // Tell the pilot to release; a new tap inside the window still works.
            if (!input.boostHold) bridgeEarlyHold_ = false;
            else if (brakeTick_ < kBrakeStart - kBridgeLead) bridgeEarlyHold_ = true;
            const bool holding = autopilotEnabled_ || (input.boostHold && !bridgeEarlyHold_);
            if (!holding && brakeHeld_ > 0 && brakeHeld_ < kReleaseMax - 15) brakeReleased_ = true;
            boosting = !brakeReleased_ && brakeTick_ >= kBrakeStart &&
                       (holding || brakeHeld_ >= kReleaseMax - 15);
            if (boosting && ++brakeHeld_ == kReleaseMax) brakeReleased_ = true;
            ++brakeTick_;
        }
        if (usesSingleIgnition() && (input.cutEngines || ignition_ < 0)) {
            // CUT has priority over simultaneous BURN, throttle and engine mode.
            boosting = false;
            wantHighBurn = false;
            savedThrottle = rocket_.throttle = 0.0;
        }
        if (boosting) {
            wantHighBurn = true;
            rocket_.throttle = 1.0;
        }

        if (usesSingleIgnition()) {
            // A continuous change of thrust is allowed, even across engine
            // clusters. Cutting off ends the one and only relight.
            if (ignition_ == 0 && autopilotEnabled_) rocket_.throttle = std::max(0.025, rocket_.throttle);
            if (ignition_ == 1 && rocket_.throttle >= 0.02) ignition_ = 0;
            else if (ignition_ == 0 && (rocket_.throttle < 0.02 || rocket_.fuelMass <= 1.0)) ignition_ = -1;
            if (ignition_ < 0 || (ignition_ == 1 && rocket_.throttle < 0.02))
                savedThrottle = rocket_.throttle = 0.0;
        }
        stepPhysics(dt, cmdSteer, wantHighBurn);
        updateChopsticks(dt);
        checkCollisionsAndLanding(dt);

        // Restore user throttle setpoint after temporary Space boost release
        if (boosting && phase_ == GamePhase::Flying) {
            rocket_.throttle = savedThrottle;
        }

        updateBurnGuidance(boosting);

        // Auto-deploy Falcon 9 legs below 75 m if player forgot (still toggleable manually!)
        if (spec_.type == VehicleType::Falcon9 && rocket_.altitudeBase < 75.0 && rocket_.vel.y < -1.0) {
            rocket_.legsCommanded = true;
        }

        if (phase_ == GamePhase::Flying) emitParticles(dt);
    } else if (phase_ == GamePhase::CaughtSuccess) {
        // Spring-damper suspension physics while hanging from Mechazilla chopsticks!
        caughtSpringTime_ += dt;
        rocket_.throttle = 0.0;
        rocket_.actualThrottle = lerp(rocket_.actualThrottle, 0.0, clamp(dt * 12.0, 0.0, 1.0));
        rocket_.activeEngines = 0;
        rocket_.currentThrust = 0.0;

        // Damper rail settles
        double kSpring = 28.0;
        double cDamp = 7.5;
        double acc = -kSpring * tower_.catchRailCompression - cDamp * tower_.catchRailVelocity;
        tower_.catchRailVelocity += acc * dt;
        tower_.catchRailCompression += tower_.catchRailVelocity * dt;
        tower_.armClosure = lerp(tower_.armClosure, 1.0, clamp(dt * 8.0, 0.0, 1.0));
        tower_.waterDelugeIntensity = std::max(0.0, tower_.waterDelugeIntensity - dt * 0.25);

        // Gentle damped pendulum sway of the 71 m booster hanging by its catch pins!
        double pendulumAccel = -1.6 * std::sin(rocket_.angle) - 1.9 * rocket_.omega;
        rocket_.omega += pendulumAccel * dt;
        rocket_.angle += rocket_.omega * dt;

        // Pin position locked to chopstick rails
        double pinY = tower_.carriageY - tower_.catchRailCompression;
        double pinX = lerp(rocket_.catchPinCenterWorld(spec_).x, tower_.catchTargetX, clamp(dt * 6.0, 0.0, 1.0));
        double dyPin = spec_.catchPinHeightFromBase - rocket_.comFromBase;
        rocket_.pos.x = pinX - dyPin * std::sin(rocket_.angle);
        rocket_.pos.y = pinY - dyPin * std::cos(rocket_.angle);
        rocket_.vel = {0.0, 0.0};

        // Vent residual cryo steam from tanks
        if (randRange(0.0, 1.0) < dt * 18.0) {
            Particle p;
            Vec2 vent = rocket_.localToWorld(spec_.diameter * 0.45, spec_.height * 0.65);
            p.pos = vent;
            p.vel = {currentWind_ * 0.6 + randRange(2.0, 6.0), randRange(1.0, 4.0)};
            p.maxAge = static_cast<float>(randRange(1.2, 2.5));
            p.size = 1.2f;
            p.endSize = 6.0f;
            p.r = 0.92f; p.g = 0.95f; p.b = 1.0f; p.a = 0.35f;
            particles_.push_back(p);
        }
    } else if (phase_ == GamePhase::LandedSuccess) {
        rocket_.throttle = 0.0;
        rocket_.actualThrottle = lerp(rocket_.actualThrottle, 0.0, clamp(dt * 12.0, 0.0, 1.0));
        rocket_.activeEngines = 0;
        rocket_.currentThrust = 0.0;

        rocket_.vel = {};
        rocket_.altitudeBase = 0.0;
        // If on drone ship, ride the ocean waves gently!
        if (mission_.target == LandingTargetType::DroneShipOCISLY) {
            double deckY = droneShip_.currentY + droneShip_.deckHeight;
            rocket_.angle = lerp(rocket_.angle, droneShip_.rollAngle, clamp(dt * 5.0, 0.0, 1.0));
            rocket_.pos.x = droneShip_.x + landedOffsetX_ + rocket_.comFromBase * std::sin(rocket_.angle);
            rocket_.pos.y = deckY + spec_.legSpanHeight + rocket_.comFromBase * std::cos(rocket_.angle);
        }
    } else if (phase_ == GamePhase::Crashed) {
        rocket_.throttle = 0.0;
        rocket_.actualThrottle = 0.0;
        rocket_.activeEngines = 0;
        rocket_.currentThrust = 0.0;
    }

    // Steering jets cease on contact, even if a control is still held down.
    if (phase_ != GamePhase::Flying) rocket_.rcsCommand = 0.0;

    // Update audio intensity cues
    double thrustNorm = (spec_.highBurnEngines * spec_.singleEngineThrust > 1.0)
                            ? (rocket_.currentThrust / (spec_.hoverEngines * spec_.singleEngineThrust))
                            : 0.0;
    audioState_.engineIntensity = static_cast<float>(clamp(thrustNorm * 0.75, 0.0, 1.0));
    audioState_.engineBass = static_cast<float>((rocket_.activeEngines > spec_.hoverEngines) ? 1.0 : 0.45);
    audioState_.rcsIntensity = static_cast<float>(clamp(std::abs(rocket_.rcsCommand), 0.0, 1.0));
    const double airFactor = std::sqrt(mission_.surfaceDensity / 1.225);
    audioState_.windIntensity = static_cast<float>(clamp(airFactor * rocket_.vel.length() / 110.0, 0.0, 1.0));
    double armSpeed = std::abs(tower_.armClosure - prevArmClosure_) / std::max(dt, 1e-4) +
                      std::abs(tower_.carriageY - prevCarriageY_) / (std::max(dt, 1e-4) * 15.0);
    audioState_.hydraulicIntensity = static_cast<float>(clamp(armSpeed * 0.5, 0.0, 1.0));
    prevArmClosure_ = tower_.armClosure;
    prevCarriageY_ = tower_.carriageY;

    updateParticles(dt);
    updateCamera(dt);
}

void GameSimulation::stepPhysics(double dt, double cmdSteer, bool wantHighBurn) {
    updateMassProperties();

    // Leg deployment animation
    double targetLeg = rocket_.legsCommanded ? 1.0 : 0.0;
    rocket_.legDeploy = lerp(rocket_.legDeploy, targetLeg, clamp(dt * 3.8, 0.0, 1.0));

    // Ignition flash detection (green TEA-TEB flash when engine lights from 0)
    if (rocket_.throttle > 0.05 && prevThrottle_ <= 0.05 && rocket_.fuelMass > 1.0) {
        rocket_.ignitionFlash = 1.0;
        audioState_.triggerIgnitionPop = true;
    }
    prevThrottle_ = rocket_.throttle;
    rocket_.ignitionFlash = std::max(0.0, rocket_.ignitionFlash - dt * 3.8);

    // Engine spooling & staging (13 -> 3 for Super Heavy, 3 -> 1 for Falcon 9)
    double targetThrottle = (rocket_.fuelMass > 1.0) ? rocket_.throttle : 0.0;
    rocket_.actualThrottle = lerp(rocket_.actualThrottle, targetThrottle, clamp(dt * 11.0, 0.0, 1.0));

    // Closed propellant valves cannot power the residual spin-down. A steady
    // 2% command reaches the minimum even when the exponential ramp approaches
    // it from below without ever becoming exactly equal in floating point.
    if (ignition_ < 0) rocket_.actualThrottle = 0.0;
    else if (usesSingleIgnition() && rocket_.throttle == 0.02 &&
             std::abs(rocket_.actualThrottle - 0.02) < 1.e-4) rocket_.actualThrottle = 0.02;
    if (rocket_.actualThrottle < 0.02 || rocket_.fuelMass <= 1.0) {
        rocket_.activeEngines = 0;
        rocket_.currentThrust = 0.0;
    } else {
        bool highBurn = wantHighBurn ||
                        (rocket_.actualThrottle > 0.78 && rocket_.vel.y < -32.0);
        rocket_.activeEngines = highBurn ? spec_.highBurnEngines : spec_.hoverEngines;
        double minEngineThrottle = 0.16;
        double effectiveT = lerp(minEngineThrottle, 1.0, rocket_.actualThrottle);
        rocket_.currentThrust = rocket_.activeEngines * spec_.singleEngineThrust * effectiveT;

        // Burn propellant: mdot = T / (Isp * g0)
        double mdot = rocket_.currentThrust / (spec_.isp * kGravity);
        rocket_.fuelMass = std::max(0.0, rocket_.fuelMass - mdot * dt);
    }

    // SAS (Stability Assist System): damps angular velocity and gently self-levels when player isn't steering
    double steerSignal = cmdSteer;
    const bool instructor = isFinalLesson() || scenario_ == Scenario::Brake ||
                            scenario_ == Scenario::FullSpeed || scenario_ == Scenario::PadApproach ||
                            scenario_ == Scenario::ShipApproach;
    if (autopilotEnabled_ ? instructor : sasEnabled_) {
        if (std::abs(cmdSteer) < 0.05) {
            // Auto-damp rotation and gently bias toward upright
            steerSignal = clamp(-rocket_.angle * 2.1 - rocket_.omega * 2.6, -0.85, 0.85);
        } else {
            // Limit angular rate so the player doesn't spin wildly out of control
            double targetOmega = cmdSteer * 0.75; // rad/s
            steerSignal = clamp((targetOmega - rocket_.omega) * 2.5, -1.0, 1.0);
        }
    }

    // Actuators:
    // 1. Engine gimbal (to rotate clockwise +omega, force at bottom pushes LEFT -> gimbal < 0)
    double targetGimbal = clamp(-steerSignal * spec_.maxGimbalRad, -spec_.maxGimbalRad, spec_.maxGimbalRad);
    rocket_.gimbalAngle = lerp(rocket_.gimbalAngle, targetGimbal, clamp(dt * 16.0, 0.0, 1.0));

    // 2. Grid fins deflect smoothly
    rocket_.gridFinDeflect = lerp(rocket_.gridFinDeflect, clamp(steerSignal, -1.0, 1.0), clamp(dt * 10.0, 0.0, 1.0));

    // 3. Cold-gas RCS thrusters at top of booster
    rocket_.rcsCommand = clamp(steerSignal, -1.0, 1.0);

    // Compute forces & torques
    Vec2 up = rocket_.upVector();
    Vec2 right = rocket_.rightVector();
    Vec2 totalForce{0.0, -rocket_.mass * mission_.gravity};
    double totalTorque = 0.0; // + = clockwise (+angle)

    // Propulsion force & TVC torque
    if (rocket_.currentThrust > 1.0) {
        double fxLocal = rocket_.currentThrust * std::sin(rocket_.gimbalAngle);
        double fyLocal = rocket_.currentThrust * std::cos(rocket_.gimbalAngle);
        Vec2 thrustWorld = right * fxLocal + up * fyLocal;
        totalForce += thrustWorld;

        // Nozzle at local (0, -comFromBase) -> tau_cw = r_y * F_x = (-comFromBase) * fxLocal
        totalTorque += (-rocket_.comFromBase) * fxLocal;
    }

    // RCS torque & tiny lateral puff at top of booster
    double rcsTorque = rocket_.rcsCommand * spec_.rcsTorque;
    totalTorque += rcsTorque;
    totalForce += right * (rocket_.rcsCommand * spec_.rcsLateralForce);

    // Aerodynamics (atmospheric density decreases with altitude)
    double airDensity = mission_.surfaceDensity * std::exp(-std::max(0.0, rocket_.pos.y) / 8500.0);
    Vec2 airVel = rocket_.vel - Vec2(currentWind_, 0.0);
    double speed = airVel.length();
    rocket_.dynamicPressure = 0.5 * airDensity * speed * speed;

    if (speed > 0.1 && airDensity > 0.0) {
        // Decompose air velocity into axial (along up) and normal (along right)
        double vAxial = airVel.x * up.x + airVel.y * up.y;
        double vNormal = airVel.x * right.x + airVel.y * right.y;

        double crossArea = kPi * (spec_.diameter * 0.5) * (spec_.diameter * 0.5);
        double sideArea = spec_.diameter * spec_.height;

        double dragAxial = -0.5 * airDensity * spec_.dragCoeffAxial * crossArea * vAxial * std::abs(vAxial);
        double dragNormal = -0.5 * airDensity * spec_.dragCoeffNormal * sideArea * vNormal * std::abs(vNormal);

        totalForce += up * dragAxial + right * dragNormal;

        // Grid fins aerodynamic steering & passive weathercock stability during descent
        double descentFactor = clamp(-vAxial / 35.0, 0.0, 1.5);
        double finTorque = rocket_.gridFinDeflect * rocket_.dynamicPressure * spec_.gridFinAuthority *
                           (0.2 + 0.8 * descentFactor) * 0.025;
        totalTorque += finTorque;

        // Subtle aerodynamic damping on rotation
        totalTorque += -rocket_.omega * rocket_.momentOfInertia *
                       (0.28 * (mission_.surfaceDensity / 1.225) + 0.00012 * rocket_.dynamicPressure);
    }

    // Reentry heating glow on grid fins at higher descent speeds
    double heatTarget = clamp((speed - 55.0) / 70.0, 0.0, 1.0) * (mission_.surfaceDensity / 1.225);
    rocket_.gridFinHeat = lerp(rocket_.gridFinHeat, heatTarget, clamp(dt * 1.5, 0.0, 1.0));

    // Integrate linear & angular motion (semi-implicit Euler)
    Vec2 accel = totalForce / rocket_.mass;
    rocket_.vel += accel * dt;
    rocket_.pos += rocket_.vel * dt;

    double alpha = totalTorque / rocket_.momentOfInertia;
    rocket_.omega += alpha * dt;
    rocket_.omega = clamp(rocket_.omega, -2.5, 2.5);
    rocket_.angle += rocket_.omega * dt;

    // Telemetry updates
    Vec2 nozzle = rocket_.nozzleWorldPos();
    const double surfaceY = tower_.enabled ? 0.0 : targetLandingY();
    rocket_.altitudeBase = nozzle.y - spec_.legSpanHeight * rocket_.legDeploy - surfaceY;
    rocket_.gForce = (accel - Vec2(0.0, -mission_.gravity)).length() / kGravity;

    // Compute suicide burn estimate for HUD
    double hoverNetA = std::max(1.5, (spec_.hoverEngines * spec_.singleEngineThrust / rocket_.mass) - mission_.gravity);
    double targetRefY = targetLandingY();
    double curRefY = (mission_.target == LandingTargetType::MechazillaChopsticks)
                         ? rocket_.catchPinCenterWorld(spec_).y
                         : (nozzle.y - spec_.legSpanHeight);
    double remAlt = std::max(0.0, curRefY - targetRefY);
    const double down = std::max(0.0, -relativeVelocity().y);
    rocket_.suicideBurnAlt = down * down / (2.0 * hoverNetA);
    rocket_.timeToImpact = down > 0.5 ? remAlt / down : 99.0;
}

void GameSimulation::updateChopsticks(double dt) {
    if (!tower_.enabled) return;

    Vec2 pinPos = rocket_.catchPinCenterWorld(spec_);
    Vec2 nozzlePos = rocket_.nozzleWorldPos();
    double dx = std::abs(pinPos.x - tower_.catchTargetX);
    double dy = pinPos.y - tower_.carriageY;

    // Water deluge steam activates when Raptor exhaust blows onto the OLM!
    double delugeTarget = 0.0;
    if (rocket_.currentThrust > 1.0 && nozzlePos.y < 110.0 && std::abs(nozzlePos.x) < 35.0) {
        delugeTarget = clamp((110.0 - nozzlePos.y) / 75.0, 0.0, 1.0) * rocket_.actualThrottle;
    }
    tower_.waterDelugeIntensity = lerp(tower_.waterDelugeIntensity, delugeTarget, clamp(dt * 4.0, 0.0, 1.0));

    if (phase_ != GamePhase::Flying) return;

    // State machine for Mechazilla arms tracking the approaching booster
    if (dx < 26.0 && pinPos.y < 230.0 && pinPos.y > tower_.olmHeight + 20.0) {
        if (dx < 9.5 && dy < 38.0 && dy > -10.0) {
            tower_.state = ChopstickState::Closing;
            // Arms smoothly close as catch pins descend toward carriage height
            double closeFactor = clamp(1.0 - (dy / 36.0), 0.18, 0.88);
            tower_.armClosure = lerp(tower_.armClosure, closeFactor, clamp(dt * 4.5, 0.0, 1.0));
            // Carriage tracks gently within a small vertical buffer
            double desiredCarriage = clamp(pinPos.y - 2.0, tower_.defaultCarriageY - 6.0, tower_.defaultCarriageY + 10.0);
            tower_.carriageY = lerp(tower_.carriageY, desiredCarriage, clamp(dt * 1.4, 0.0, 1.0));
        } else {
            tower_.state = ChopstickState::Tracking;
            tower_.armClosure = lerp(tower_.armClosure, 0.16, clamp(dt * 3.0, 0.0, 1.0));
            tower_.carriageY = lerp(tower_.carriageY, tower_.defaultCarriageY, clamp(dt * 1.5, 0.0, 1.0));
        }
    } else {
        tower_.state = ChopstickState::OpenWaiting;
        tower_.armClosure = lerp(tower_.armClosure, 0.0, clamp(dt * 2.5, 0.0, 1.0));
        tower_.carriageY = lerp(tower_.carriageY, tower_.defaultCarriageY, clamp(dt * 1.2, 0.0, 1.0));
    }
}

void GameSimulation::updateDroneShip(double dt) {
    if (mission_.target != LandingTargetType::DroneShipOCISLY) return;
    droneShip_.wavePhase += dt;
    double amp = mission_.waveAmplitude;
    droneShip_.currentY = droneShip_.baseY + amp * std::sin(droneShip_.wavePhase * 1.15);
    droneShip_.rollAngle = (amp * 0.028) * std::cos(droneShip_.wavePhase * 0.92);
    droneShip_.x = amp * 1.2 * std::sin(droneShip_.wavePhase * 0.45);
    // Exact derivative of the center of the deck; independent of frame rate.
    droneShip_.velocity = {amp * 1.2 * 0.45 * std::cos(droneShip_.wavePhase * 0.45),
                           amp * 1.15 * std::cos(droneShip_.wavePhase * 1.15)};
}

void GameSimulation::checkCollisionsAndLanding(double /*dt*/) {
    Vec2 nozzle = rocket_.nozzleWorldPos();
    Vec2 top = rocket_.topWorldPos(spec_);
    double halfW = spec_.diameter * 0.5;
    const auto limits = landingLimits();
    const Vec2 closing = relativeVelocity();
    const auto motion = limits.checkMotion(closing.y, closing.x,
                                           rocket_.angle * kRadToDeg, rocket_.omega * kRadToDeg);

    // 1. Mechazilla Tower & Chopstick Catch Check
    if (tower_.enabled) {
        // Tower steel lattice collision (left side of OLM)
        double towerRightEdge = tower_.towerCenterX + tower_.towerWidth * 0.5;
        double towerLeftEdge = tower_.towerCenterX - tower_.towerWidth * 0.5;

        // Check multiple points along the booster body against tower truss
        for (int i = 0; i <= 4; ++i) {
            double frac = i / 4.0;
            Vec2 pt = rocket_.localToWorld(-halfW, spec_.height * frac);
            if (pt.y < tower_.towerHeight && pt.x < towerRightEdge - 0.5 && pt.x > towerLeftEdge - 4.0) {
                triggerCrash(CrashCause::Tower, "COLLIDED WITH THE TOWER!");
                return;
            }
        }

        // Check Chopstick Catch Pin Engagement!
        Vec2 pinPos = rocket_.catchPinCenterWorld(spec_);
        double dxPin = std::abs(pinPos.x - tower_.catchTargetX);
        double dyPin = pinPos.y - tower_.carriageY;
        // A later mount / ground impact can look centered even though the pins
        // never came close enough while they were level with the moving arms.
        const bool atRails = dyPin <= 2.6 && dyPin >= -4.0 && rocket_.vel.y <= 1.8;
        auto& pass = score_.closestPass;
        if (atRails && (pass.time < 0.0 || dxPin < std::abs(pass.dx))) {
            pass = {missionTime_, pinPos.x - tower_.catchTargetX, dyPin,
                    -rocket_.vel.y, rocket_.vel.x, rocket_.angle * kRadToDeg, rocket_.omega * kRadToDeg};
        }
        if (dxPin <= limits.maxOffsetM && atRails) {
            if (motion == CrashCause::None) {
                // SUCCESSFUL MECHAZILLA CHOPSTICK CATCH!!
                tower_.state = ChopstickState::CaughtLocked;
                tower_.armClosure = 1.0;
                tower_.catchRailVelocity = -rocket_.vel.y * 0.65;
                audioState_.triggerCatchClank = true;
                triggerSuccess(true);
                return;
            } else if (dyPin <= 0.8 && tower_.armClosure > 0.35) {
                // Hard impact with chopstick arms!
                if (motion == CrashCause::VerticalSpeed) {
                    triggerCrash(motion, "DESCENT TOO FAST FOR THE TOWER ARMS!");
                } else if (motion == CrashCause::Tilt) {
                    triggerCrash(motion, "BOOSTER TOO TILTED FOR THE CATCH!");
                } else if (motion == CrashCause::Spin) {
                    triggerCrash(motion, "BOOSTER SPIN TOO FAST FOR THE CATCH!");
                } else {
                    triggerCrash(motion, "HORIZONTAL SPEED TOO HIGH FOR THE CATCH!");
                }
                return;
            }
        }

        // Orbital Launch Mount (OLM) table collision beneath the chopsticks
        if (nozzle.y <= tower_.olmHeight && std::abs(nozzle.x - tower_.catchTargetX) < tower_.olmWidth * 0.55) {
            triggerCrash(CrashCause::Alignment, "MISSED THE ARMS AND HIT THE LAUNCH MOUNT!");
            return;
        }
    }

    // 2. Ground / Landing Pad / Drone Ship Surface Check
    const bool onPad = !tower_.enabled && std::abs(nozzle.x - targetLandingX()) <= limits.maxOffsetM;
    const double surfaceY = onPad ? targetLandingY() : 0.0;

    double lowestY = std::min(nozzle.y - spec_.legSpanHeight * rocket_.legDeploy, top.y);
    if (lowestY <= surfaceY) {
        if (mission_.target == LandingTargetType::MechazillaChopsticks) {
            triggerCrash(CrashCause::Alignment, "GROUND IMPACT! MISSED THE TOWER ARMS.");
            return;
        }

        bool legsReady = (rocket_.legDeploy > 0.72);
        if (onPad && legsReady && motion == CrashCause::None) {
            rocket_.pos.y += (surfaceY - lowestY);
            audioState_.triggerTouchdown = true;
            triggerSuccess(false);
            return;
        }

        if (!onPad) {
            triggerCrash(CrashCause::Alignment, mission_.target == LandingTargetType::DroneShipOCISLY
                             ? "MISSED THE DRONE SHIP!" : "TOUCHED DOWN OUTSIDE THE LANDING PAD!");
        } else if (!legsReady) {
            triggerCrash(CrashCause::Legs, "LANDING LEGS NOT DEPLOYED!");
        } else if (motion == CrashCause::VerticalSpeed) {
            triggerCrash(motion, "VERTICAL TOUCHDOWN SPEED TOO HIGH!");
        } else if (motion == CrashCause::Tilt) {
            triggerCrash(motion, "BOOSTER NOT UPRIGHT AT TOUCHDOWN!");
        } else {
            triggerCrash(motion, "HORIZONTAL DRIFT TOO HIGH!");
        }
    }
}

void GameSimulation::recordContact() {
    // The booster may subsequently swing on the rails or ride the deck.
    // Preserve the actual contact measurements before either animation starts.
    const Vec2 reference = tower_.enabled ? rocket_.catchPinCenterWorld(spec_) : rocket_.nozzleWorldPos();
    landedOffsetX_ = reference.x - targetLandingX();
    score_.impactDx = landedOffsetX_;
    score_.alignmentErrorM = std::abs(landedOffsetX_);
    const Vec2 closing = relativeVelocity();
    score_.impactVy = std::abs(closing.y);
    score_.impactVx = std::abs(closing.x);
    score_.signedImpactVx = closing.x;
    score_.impactAngleDeg = std::abs(rocket_.angle * kRadToDeg);
    score_.impactSpinDeg = std::abs(rocket_.omega * kRadToDeg);
    score_.fuelRemainingPct = fuelFraction() * 100.0;
    score_.autopilotUsed = autopilotEverUsed_;
}

double GameSimulation::fuelTarget() const {
    // Campaign anchors mirror PilotCareer.fuelTargets. Less gravity or a
    // reduced launch load changes what represents an efficient recovery.
    if (scenario_ == Scenario::Moon) return 87.0;
    if (scenario_ == Scenario::Mars) return 83.0;
    if (scenario_ == Scenario::Storm) return 63.0;
    if (scenario_ == Scenario::Daily && mission_.id == MissionId::StarbaseIFT5) return 68.0;
    constexpr int targets[] = {72, 69, 73, 71};
    return targets[static_cast<int>(mission_.id)];
}

void GameSimulation::triggerSuccess(bool caughtByChopsticks) {
    phase_ = caughtByChopsticks ? GamePhase::CaughtSuccess : GamePhase::LandedSuccess;
    camera_.shakeMagnitude = 0.45;
    recordContact();

    // Compute precision score out of 1000
    const auto limits = landingLimits();
    double speedScore = clamp(1.0 - score_.impactVy / limits.maxDescentSpeed, 0.0, 1.0) * 320.0;
    double angleScore = clamp(1.0 - score_.impactAngleDeg / limits.maxTiltDeg, 0.0, 1.0) * 280.0;
    double alignScore = clamp(1.0 - score_.alignmentErrorM / limits.maxOffsetM, 0.0, 1.0) * 260.0;
    const double reserve = score_.fuelRemainingPct;
    const double target = fuelTarget();
    // Award 100 at the medal threshold and up to 40 additional points
    // over the next ten percentage points. Sum exactly what the HUD shows.
    const double fuelScore = 100.0 * std::min(1.0, reserve / target)
                           + 40.0 * clamp((reserve - target) / 10.0, 0.0, 1.0);
    score_.speedPoints = static_cast<int>(std::lround(speedScore));
    score_.anglePoints = static_cast<int>(std::lround(angleScore));
    score_.centerPoints = static_cast<int>(std::lround(alignScore));
    score_.fuelPoints = static_cast<int>(std::lround(fuelScore));
    int total = score_.speedPoints + score_.anglePoints + score_.centerPoints + score_.fuelPoints;
    score_.totalScore = total;

    if (total >= 860) score_.grade = "S";
    else if (total >= 730) score_.grade = "A";
    else if (total >= 580) score_.grade = "B";
    else score_.grade = "C";

    score_.headline = caughtByChopsticks
                          ? "MECHAZILLA CATCH CONFIRMED! TOWER CATCH SUCCESS!"
                          : "BOOSTER LANDED UPRIGHT! MISSION SUCCESS!";

    int mIdx = static_cast<int>(mission_.id);
    if (scenario_ == Scenario::Campaign && !autopilotEverUsed_ && total > bestScores_[mIdx]) {
        bestScores_[mIdx] = total;
    }

    // Celebratory catch sparks & steam burst!
    if (caughtByChopsticks) {
        for (int i = 0; i < 42; ++i) {
            Particle p;
            double side = (i % 2 == 0) ? -1.0 : 1.0;
            p.pos = {tower_.catchTargetX + side * 4.5, tower_.carriageY};
            p.vel = {side * randRange(4.0, 18.0), randRange(-6.0, 12.0)};
            p.maxAge = static_cast<float>(randRange(0.35, 1.1));
            p.size = 0.7f;
            p.endSize = 0.1f;
            p.r = 1.0f; p.g = 0.85f; p.b = 0.4f; p.a = 1.0f;
            p.additive = true;
            particles_.push_back(p);
        }
    }
}

void GameSimulation::triggerCrash(CrashCause cause, const std::string& reason) {
    phase_ = GamePhase::Crashed;
    recordContact();
    score_.headline = "RAPID UNSCHEDULED DISASSEMBLY (RUD)!";
    score_.cause = cause;
    score_.crashReason = reason;

    camera_.shakeMagnitude = 2.6;
    audioState_.triggerExplosion = true;

    Vec2 center = rocket_.pos;
    Shockwave sw;
    sw.pos = center;
    sw.radius = 4.0f;
    sw.maxRadius = (spec_.type == VehicleType::SuperHeavy) ? 130.0f : 85.0f;
    sw.alpha = 1.0f;
    shockwaves_.push_back(sw);

    // Massive Methalox/RP-1 fireball & dark smoke & steel debris
    int count = (spec_.type == VehicleType::SuperHeavy) ? 190 : 130;
    for (int i = 0; i < count; ++i) {
        double ang = randRange(0.0, 2.0 * kPi);
        double spd = randRange(8.0, 72.0);
        Particle p;
        p.pos = center + Vec2(randRange(-6.0, 6.0), randRange(-14.0, 14.0));
        p.vel = {std::cos(ang) * spd + rocket_.vel.x * 0.2,
                 std::abs(std::sin(ang)) * spd * 0.9 + randRange(5.0, 25.0)};

        if (i < count * 0.55) {
            // Blazing orange/white fireball
            p.maxAge = static_cast<float>(randRange(0.7, 2.0));
            p.size = static_cast<float>(randRange(4.0, 11.0));
            p.endSize = static_cast<float>(randRange(16.0, 32.0));
            p.r = 1.0f;
            p.g = static_cast<float>(randRange(0.42, 0.82));
            p.b = static_cast<float>(randRange(0.08, 0.25));
            p.a = 0.95f;
            p.additive = true;
        } else if (i < count * 0.82) {
            // Billowing dark explosion smoke
            p.maxAge = static_cast<float>(randRange(1.8, 4.0));
            p.size = static_cast<float>(randRange(5.0, 12.0));
            p.endSize = static_cast<float>(randRange(24.0, 48.0));
            p.r = 0.18f; p.g = 0.16f; p.b = 0.15f; p.a = 0.72f;
            p.additive = false;
        } else {
            // Spinning stainless steel debris shards
            p.maxAge = static_cast<float>(randRange(2.0, 4.2));
            p.size = static_cast<float>(randRange(1.4, 3.8));
            p.endSize = p.size;
            p.r = 0.85f; p.g = 0.88f; p.b = 0.92f; p.a = 1.0f;
            p.isDebris = true;
            p.angle = static_cast<float>(randRange(0.0, 6.28));
            p.spin = static_cast<float>(randRange(-9.0, 9.0));
        }
        particles_.push_back(p);
    }
}

void GameSimulation::emitParticles(double dt) {
    Vec2 up = rocket_.upVector();
    Vec2 right = rocket_.rightVector();
    Vec2 nozzle = rocket_.nozzleWorldPos();

    // 1. Main Engine Exhaust Plume Particles
    if (rocket_.currentThrust > 1.0) {
        double fxLocal = std::sin(rocket_.gimbalAngle);
        double fyLocal = std::cos(rocket_.gimbalAngle);
        Vec2 thrustDir = (right * fxLocal + up * fyLocal).normalized();
        Vec2 exhaustDir = thrustDir * -1.0;

        bool isSuperHeavy = (spec_.type == VehicleType::SuperHeavy);
        bool highBurn = (rocket_.activeEngines > spec_.hoverEngines);
        double rate = highBurn ? 220.0 : 120.0;
        int emitCount = static_cast<int>(rate * dt + randRange(0.0, 1.0));

        for (int i = 0; i < emitCount; ++i) {
            Particle p;
            double spreadWidth = (highBurn ? 0.36 : 0.18) * spec_.diameter;
            double off = randRange(-spreadWidth, spreadWidth);
            p.pos = nozzle + right * off + exhaustDir * randRange(0.5, 3.5);

            double exhaustSpeed = randRange(75.0, 130.0) * (0.65 + 0.35 * rocket_.actualThrottle);
            double jitter = randRange(-0.08, 0.08);
            Vec2 dir = (exhaustDir + right * jitter).normalized();
            p.vel = rocket_.vel * 0.25 + dir * exhaustSpeed;

            p.maxAge = static_cast<float>(randRange(0.16, 0.38));
            p.size = static_cast<float>(isSuperHeavy ? (highBurn ? 3.8 : 2.5) : (highBurn ? 2.4 : 1.5));
            p.endSize = p.size * 2.8f;
            p.additive = true;

            if (rocket_.ignitionFlash > 0.25) {
                // Green TEA-TEB ignition flash!
                p.r = 0.25f; p.g = 1.0f; p.b = 0.45f; p.a = 0.9f;
            } else if (isSuperHeavy) {
                // Raptor Methalox: luminous blue-violet / cyan-white core
                p.r = static_cast<float>(randRange(0.65, 0.92));
                p.g = static_cast<float>(randRange(0.76, 0.94));
                p.b = 1.0f;
                p.a = 0.85f;
            } else {
                // Falcon 9 Merlin RP-1: intense golden-amber kerosene flame
                p.r = 1.0f;
                p.g = static_cast<float>(randRange(0.52, 0.82));
                p.b = static_cast<float>(randRange(0.14, 0.36));
                p.a = 0.9f;
            }
            particles_.push_back(p);
        }

        // Ground / OLM Exhaust Impingement Steam & Billowing Dust Clouds!
        double impingeSurface = (tower_.enabled && std::abs(nozzle.x) < 25.0)
                                    ? tower_.olmHeight
                                    : ((mission_.target == LandingTargetType::DroneShipOCISLY)
                                           ? (droneShip_.currentY + droneShip_.deckHeight)
                                           : 0.0);
        double distToSurface = nozzle.y - impingeSurface;
        if (distToSurface > 0.0 && distToSurface < 95.0) {
            double intensity = clamp(1.0 - distToSurface / 95.0, 0.0, 1.0) * rocket_.actualThrottle;
            int cloudCount = static_cast<int>(intensity * (highBurn ? 95.0 : 55.0) * dt + randRange(0.0, 1.0));
            for (int i = 0; i < cloudCount; ++i) {
                Particle p;
                double side = (randRange(0.0, 1.0) < 0.5) ? -1.0 : 1.0;
                p.pos = {nozzle.x + randRange(-7.0, 7.0), impingeSurface + randRange(0.5, 4.0)};
                p.vel = {side * randRange(18.0, 62.0) * (0.5 + 0.5 * intensity) + currentWind_,
                         randRange(2.0, 15.0) * intensity};
                p.maxAge = static_cast<float>(randRange(0.9, 2.3));
                p.size = static_cast<float>(randRange(3.5, 7.5));
                p.endSize = static_cast<float>(randRange(16.0, 32.0));
                if (isSuperHeavy) {
                    // Warm backlit Starbase water-deluge steam
                    p.r = 0.95f; p.g = 0.86f; p.b = 0.78f; p.a = static_cast<float>(0.34 * intensity + 0.1);
                } else {
                    // Sooty warm kerosene exhaust cloud
                    p.r = 0.88f; p.g = 0.78f; p.b = 0.68f; p.a = static_cast<float>(0.32 * intensity + 0.08);
                }
                particles_.push_back(p);
            }
        }
    }

    // 2. Cold-Gas Nitrogen RCS Thruster Puffs near top of booster
    if (std::abs(rocket_.rcsCommand) > 0.12) {
        int rcsCount = static_cast<int>(55.0 * std::abs(rocket_.rcsCommand) * dt + randRange(0.0, 1.0));
        double side = (rocket_.rcsCommand > 0.0) ? -1.0 : 1.0; // fires left to push nose right
        Vec2 rcsPort = rocket_.localToWorld(side * spec_.diameter * 0.52, spec_.height * 0.88);
        Vec2 jetDir = right * side;
        for (int i = 0; i < rcsCount; ++i) {
            Particle p;
            p.pos = rcsPort;
            p.vel = rocket_.vel + jetDir * randRange(24.0, 44.0) + up * randRange(-4.0, 4.0);
            p.maxAge = static_cast<float>(randRange(0.18, 0.36));
            p.size = 0.8f;
            p.endSize = 3.8f;
            p.r = 0.92f; p.g = 0.97f; p.b = 1.0f; p.a = 0.55f;
            p.additive = true;
            particles_.push_back(p);
        }
    }

    // 3. Subtle cryo LOX/CH4 boiloff vent wisps
    if (randRange(0.0, 1.0) < dt * 16.0) {
        Particle p;
        p.pos = rocket_.localToWorld(spec_.diameter * 0.5, spec_.height * 0.58);
        p.vel = rocket_.vel * 0.4 + Vec2(currentWind_ + randRange(2.0, 6.0), randRange(0.0, 3.0));
        p.maxAge = static_cast<float>(randRange(0.6, 1.3));
        p.size = 0.9f;
        p.endSize = 4.2f;
        p.r = 0.92f; p.g = 0.95f; p.b = 1.0f; p.a = 0.22f;
        particles_.push_back(p);
    }

    // Cap particle buffer cleanly
    if (particles_.size() > 1400) {
        particles_.erase(particles_.begin(), particles_.begin() + (particles_.size() - 1400));
    }
}

void GameSimulation::updateParticles(double dt) {
    for (auto& p : particles_) {
        p.age += static_cast<float>(dt);
        if (p.isDebris) {
            p.vel.y -= mission_.gravity * dt;
            p.angle += p.spin * static_cast<float>(dt);
            if (p.pos.y < 0.0) {
                p.pos.y = 0.0;
                p.vel.y *= -0.35;
                p.vel.x *= 0.7;
            }
        } else if (mission_.surfaceDensity == 0.0) {
            // Lunar dust and exhaust follow ballistic paths in a vacuum.
            p.vel.y -= mission_.gravity * dt;
        } else if (!p.additive) {
            // Smoke/steam slows down and rises slightly with wind
            p.vel.x = lerp(p.vel.x, currentWind_ * 1.4, dt * 1.6);
            p.vel.y = lerp(p.vel.y, 4.5, dt * 1.4);
        } else {
            // Exhaust particles decelerate gently in air
            p.vel = p.vel * std::max(0.0, 1.0 - dt * 1.8);
        }
        p.pos += p.vel * dt;
    }

    particles_.erase(
        std::remove_if(particles_.begin(), particles_.end(),
                       [](const Particle& p) { return p.age >= p.maxAge; }),
        particles_.end());

    for (auto& sw : shockwaves_) {
        sw.radius += static_cast<float>(dt * 145.0);
        sw.alpha = std::max(0.0f, 1.0f - sw.radius / sw.maxRadius);
    }
    shockwaves_.erase(
        std::remove_if(shockwaves_.begin(), shockwaves_.end(),
                       [](const Shockwave& sw) { return sw.alpha <= 0.01f; }),
        shockwaves_.end());
}

void GameSimulation::updateCamera(double dt, bool snap) {
    Vec2 targetCenter;
    double targetSpan = 260.0;

    if (camera_.mode == CameraMode::TowerCloseUp) {
        targetCenter = {0.0, tower_.enabled ? 68.0 : 38.0};
        targetSpan = tower_.enabled ? 225.0 : 175.0;
    } else if (camera_.mode == CameraMode::BoosterFollow) {
        targetCenter = rocket_.pos;
        targetSpan = 175.0;
    } else {
        // Keep the entire vehicle below the top controls even at the starting altitude.
        constexpr double groundScreenFrac = 0.24;
        constexpr double topMargin = 0.16;
        double maxY = std::max(rocket_.topWorldPos(spec_).y, tower_.enabled ? tower_.towerHeight : 90.0);
        double horizSpanNeed = (std::abs(rocket_.pos.x - targetLandingX()) + 60.0) * 1.45;
        double verticalSpanNeed = maxY / (1.0 - groundScreenFrac - topMargin);
        targetSpan = clamp(std::max(verticalSpanNeed, horizSpanNeed), 195.0, 1250.0);
        if (phase_ == GamePhase::CaughtSuccess || phase_ == GamePhase::LandedSuccess) {
            targetSpan = tower_.enabled ? 225.0 : 155.0;
            targetCenter = {targetLandingX() * 0.5, tower_.enabled ? 68.0 : 34.0};
        } else {
            targetCenter.x = lerp(targetLandingX(), rocket_.pos.x, 0.44);
            targetCenter.y = (0.5 - groundScreenFrac) * targetSpan;
        }
    }

    if (snap) {
        camera_.center = targetCenter;
        camera_.viewHeightMeters = targetSpan;
        return;
    }
    double smooth = clamp(dt * 3.2, 0.0, 1.0);
    camera_.center.x = lerp(camera_.center.x, targetCenter.x, smooth);
    camera_.center.y = lerp(camera_.center.y, targetCenter.y, smooth);
    camera_.viewHeightMeters = lerp(camera_.viewHeightMeters, targetSpan, smooth);

    // Camera shake from Raptor roar & explosions!
    double thrustShake = 0.0;
    if (rocket_.currentThrust > 1.0 && phase_ == GamePhase::Flying) {
        double prox = clamp(1.0 - rocket_.altitudeBase / 260.0, 0.15, 1.0);
        double engineScale = (rocket_.activeEngines > spec_.hoverEngines) ? 1.15 : 0.45;
        thrustShake = rocket_.actualThrottle * prox * engineScale;
    }
    camera_.shakeMagnitude = std::max(thrustShake, camera_.shakeMagnitude * std::exp(-dt * 4.5));
    double shakeAmt = camera_.shakeMagnitude * (camera_.viewHeightMeters * 0.0045);
    camera_.shakeOffset = {randRange(-shakeAmt, shakeAmt), randRange(-shakeAmt, shakeAmt)};
}

AudioCueState GameSimulation::consumeAudioState() {
    AudioCueState out = audioState_;
    audioState_.triggerExplosion = false;
    audioState_.triggerCatchClank = false;
    audioState_.triggerTouchdown = false;
    audioState_.triggerIgnitionPop = false;
    return out;
}

} // namespace spacex
