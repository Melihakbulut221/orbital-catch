#pragma once

#include <cmath>
#include <algorithm>
#include <cstdint>
#include <string>
#include <vector>

namespace spacex {

struct Vec2 {
    double x = 0.0;
    double y = 0.0;

    Vec2() = default;
    Vec2(double x_, double y_) : x(x_), y(y_) {}

    Vec2 operator+(const Vec2& o) const { return {x + o.x, y + o.y}; }
    Vec2 operator-(const Vec2& o) const { return {x - o.x, y - o.y}; }
    Vec2 operator*(double s) const { return {x * s, y * s}; }
    Vec2 operator/(double s) const { return {x / s, y / s}; }
    Vec2& operator+=(const Vec2& o) { x += o.x; y += o.y; return *this; }
    Vec2& operator-=(const Vec2& o) { x -= o.x; y -= o.y; return *this; }

    double lengthSq() const { return x * x + y * y; }
    double length() const { return std::sqrt(x * x + y * y); }
    Vec2 normalized() const {
        double l = length();
        return (l > 1e-9) ? Vec2(x / l, y / l) : Vec2(0.0, 0.0);
    }
};

inline double clamp(double v, double lo, double hi) {
    return std::max(lo, std::min(hi, v));
}

inline double lerp(double a, double b, double t) {
    return a + (b - a) * t;
}

constexpr double kPi = 3.14159265358979323846;
constexpr double kDegToRad = kPi / 180.0;
constexpr double kRadToDeg = 180.0 / kPi;
constexpr double kGravity = 9.80665;

enum class VehicleType {
    SuperHeavy,
    Falcon9
};

enum class LandingTargetType {
    MechazillaChopsticks,
    LandingZonePad,
    DroneShipOCISLY
};

enum class MissionId {
    StarbaseIFT5 = 0,
    StarbaseCrosswind = 1,
    Falcon9LZ1 = 2,
    Falcon9DroneShip = 3
};

struct MissionConfig {
    MissionId id;
    std::string title;
    std::string subtitle;
    VehicleType vehicle;
    LandingTargetType target;

    // Initial booster state (meters, m/s, radians)
    double startX;
    double startY;
    double startVx;
    double startVy;
    double startAngleDeg;
    double startOmegaDeg;

    // Environment
    double baseWind;      // m/s (+ right, - left)
    double windGustAmp;   // m/s
    double waveAmplitude; // meters (for drone ship)
    double gravity = kGravity;      // local surface acceleration, m/s²
    double surfaceDensity = 1.225;  // atmospheric density, kg/m³
};

struct RocketSpec {
    VehicleType type;
    std::string name;
    double height;          // meters
    double diameter;        // meters
    double dryMass;         // kg
    double maxFuelMass;     // kg
    double initialFuelMass; // kg

    // Propulsion
    int totalEngines;
    int highBurnEngines;    // 13 for Super Heavy, 3 for Falcon 9 boost
    int hoverEngines;       // 3 for Super Heavy, 1 for Falcon 9
    double singleEngineThrust; // N (sea level)
    double isp;             // seconds
    double maxGimbalRad;    // radians
    double rcsTorque;       // N*m
    double rcsLateralForce; // N

    // Aerodynamics
    double dragCoeffAxial;
    double dragCoeffNormal;
    double gridFinAuthority; // N*m / (q * rad)

    // Catch pins / legs
    double catchPinHeightFromBase; // meters (for Super Heavy)
    double legSpanHeight;          // meters below nozzle when deployed (for Falcon 9)
    double legWidth;               // meters
};

struct ControlInput {
    bool throttleUp = false;
    bool throttleDown = false;
    bool boostHold = false;       // Space: temporary full/high thrust
    bool cutEngines = false;      // X: instant MECO
    bool maxEngines = false;      // Z: instant 100%
    bool steerLeft = false;       // A / Left
    bool steerRight = false;      // D / Right
    bool toggleLegs = false;      // L
    bool toggleEngineMode = false;// E: force 13/3 or auto
};

enum class GamePhase {
    Title,
    Flying,
    CaughtSuccess,
    LandedSuccess,
    Crashed
};

enum class ChopstickState {
    OpenWaiting,
    Tracking,
    Closing,
    CaughtLocked,
    AbortOpen
};

struct ChopstickTower {
    bool enabled = true;
    double towerCenterX = -21.5;  // Tower spine X (meters, realistic Starbase OLIT-to-OLM spacing)
    double towerWidth = 11.0;     // Truss width (meters)
    double towerHeight = 146.0;   // meters
    double olmHeight = 24.0;      // Orbital Launch Mount table height (meters)
    double olmWidth = 18.0;       // meters

    double catchTargetX = 0.0;    // Center of catch corridor
    double carriageY = 104.0;     // Current carriage & arms vertical position (m)
    double defaultCarriageY = 104.0;
    double minCarriageY = 62.0;
    double maxCarriageY = 126.0;

    // 0.0 = wide open (~15 m gap), 1.0 = closed tightly around catch pins (~9.2 m)
    double armClosure = 0.0;
    double armLength = 29.5;      // horizontal reach from tower spine
    double catchRailCompression = 0.0; // spring damper deflection (m)
    double catchRailVelocity = 0.0;

    ChopstickState state = ChopstickState::OpenWaiting;
    double beaconPhase = 0.0;
    double waterDelugeIntensity = 0.0; // 0..1 steam mist from OLM
};

struct DroneShip {
    Vec2 velocity{}; // world velocity of deck center (m/s)
    Vec2 relative(Vec2 worldVelocity) const { return worldVelocity - velocity; }
    double x = 0.0;
    double baseY = 2.0;
    double currentY = 2.0;
    double rollAngle = 0.0; // radians
    double width = 52.0;    // meters
    double deckHeight = 4.0;
    double wavePhase = 0.0;
};

struct RocketState {
    Vec2 pos;          // Center of base/nozzle plane OR CoM? Let's define pos = Center of Mass (CoM)!
    Vec2 vel;
    double angle = 0.0;      // radians (0 = vertical upright, + = clockwise/tilted right)
    double omega = 0.0;      // rad/s
    double fuelMass = 0.0;   // kg

    // Actuator states
    double throttle = 0.0;       // 0..1 commanded
    double actualThrottle = 0.0; // 0..1 smoothed engine spool
    int activeEngines = 0;       // 0, 1, 3, or 13
    bool forceHighBurn = false;
    double gimbalAngle = 0.0;    // radians (-max..+max)
    double gridFinDeflect = 0.0; // -1..+1
    double rcsCommand = 0.0;     // -1..+1
    double ignitionFlash = 0.0;  // 0..1 green TEA-TEB flash timer

    // Legs (Falcon 9)
    bool legsCommanded = false;
    double legDeploy = 0.0;      // 0..1

    // Derived telemetry
    double mass = 0.0;
    double momentOfInertia = 1.0;
    double comFromBase = 20.0;   // meters from engine bell exit to CoM
    double altitudeBase = 0.0;   // height of bottom (nozzle or legs) above ground/deck
    double currentThrust = 0.0;  // N
    double gForce = 1.0;
    double dynamicPressure = 0.0;// Pa
    double gridFinHeat = 0.0;    // 0..1 glow from high-speed descent
    double timeToImpact = 99.0;
    double suicideBurnAlt = 0.0;

    // Helpers to transform local rocket coordinates (localX right, localY up from base) to world
    Vec2 localToWorld(double localX, double localY) const {
        double dy = localY - comFromBase;
        double c = std::cos(angle);
        double s = std::sin(angle);
        // Upright (angle=0): localX -> +X, localY -> +Y
        // Clockwise tilt (+angle): localY tilts toward +X, localX tilts toward -Y
        return {
            pos.x + localX * c + dy * s,
            pos.y - localX * s + dy * c
        };
    }

    Vec2 nozzleWorldPos() const { return localToWorld(0.0, 0.0); }
    Vec2 topWorldPos(const RocketSpec& spec) const { return localToWorld(0.0, spec.height); }
    Vec2 catchPinCenterWorld(const RocketSpec& spec) const {
        return localToWorld(0.0, spec.catchPinHeightFromBase);
    }
    Vec2 upVector() const { return {std::sin(angle), std::cos(angle)}; }
    Vec2 rightVector() const { return {std::cos(angle), -std::sin(angle)}; }
};

// Values are also consumed by the Android result overlay through JNI.
enum class CrashCause {
    None = 0,
    VerticalSpeed = 1,
    HorizontalSpeed = 2,
    Tilt = 3,
    Spin = 4,
    Alignment = 5,
    Legs = 6,
    Tower = 7
};

struct LandingLimits {
    double maxDescentSpeed;   // m/s downward
    double maxHorizontalSpeed;
    double maxTiltDeg;
    double maxOffsetM;
    double maxSpinDeg;        // degrees per second, zero if not checked

    CrashCause checkMotion(double vy, double vx, double tiltDeg, double spinDeg) const {
        if (vy < -maxDescentSpeed) return CrashCause::VerticalSpeed;
        if (std::abs(tiltDeg) > maxTiltDeg) return CrashCause::Tilt;
        if (std::abs(vx) > maxHorizontalSpeed) return CrashCause::HorizontalSpeed;
        if (maxSpinDeg > 0.0 && std::abs(spinDeg) > maxSpinDeg) return CrashCause::Spin;
        return CrashCause::None;
    }
};

// Closest entry of the rocket's catch pins while level with the moving
// carriage. These measurements describe the approach, never the score.
struct TowerPass {
    double time = -1.0;
    double dx = 0.0;            // right of target is positive
    double dy = 0.0;            // above carriage is positive
    double descentSpeed = 0.0;  // downward is positive
    double vx = 0.0;
    double tiltDeg = 0.0;
    double spinDeg = 0.0;
};

struct ScoreBreakdown {
    int totalScore = 0;
    int speedPoints = 0, anglePoints = 0, centerPoints = 0, fuelPoints = 0;
    std::string grade = "C";
    std::string headline;
    std::string crashReason;
    CrashCause cause = CrashCause::None;
    double impactSpinDeg = 0.0;
    double impactVy = 0.0;
    double impactVx = 0.0;
    double signedImpactVx = 0.0; // preserve direction for the Android drift arrow
    double impactAngleDeg = 0.0;
    double alignmentErrorM = 0.0;
    double impactDx = 0.0;
    TowerPass closestPass{};
    bool missedArms() const {
        return cause == CrashCause::Alignment && closestPass.time >= 0.0;
    }
    double fuelRemainingPct = 0.0;
    bool autopilotUsed = false;
};

struct Particle {
    Vec2 pos;
    Vec2 vel;
    float age = 0.0f;
    float maxAge = 1.0f;
    float size = 1.0f;
    float endSize = 4.0f;
    float r = 1.0f, g = 1.0f, b = 1.0f, a = 1.0f;
    bool additive = false;
    bool isDebris = false;
    float angle = 0.0f;
    float spin = 0.0f;
};

struct Shockwave {
    Vec2 pos;
    float radius = 1.0f;
    float maxRadius = 80.0f;
    float alpha = 1.0f;
};

enum class CameraMode {
    DynamicAuto = 0,
    TowerCloseUp = 1,
    BoosterFollow = 2
};

struct CameraState {
    Vec2 center{0.0, 120.0};
    double viewHeightMeters = 260.0; // vertical span visible in viewport
    double shakeMagnitude = 0.0;
    Vec2 shakeOffset{0.0, 0.0};
    CameraMode mode = CameraMode::DynamicAuto;
};

// Factory functions
std::vector<MissionConfig> getAllMissions();
RocketSpec getRocketSpec(VehicleType type);

} // namespace spacex
