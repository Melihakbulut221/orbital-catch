#include <jni.h>
#include "game.hpp"
#include <algorithm>
#include <cstring>

using namespace spacex;

namespace {

// Header layout (fixed 100 floats) + Particles (max 360 * 9 floats) + Shockwaves (max 6 * 4 floats)
constexpr int kHeaderFloats = 100;
constexpr int kMaxParticles = 360;
constexpr int kFloatsPerParticle = 9;
constexpr int kMaxShockwaves = 6;
constexpr int kFloatsPerShockwave = 4;
constexpr int kTotalBufferFloats =
    kHeaderFloats + kMaxParticles * kFloatsPerParticle + kMaxShockwaves * kFloatsPerShockwave;

GameSimulation* fromHandle(jlong handle) {
    return reinterpret_cast<GameSimulation*>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeCreate(JNIEnv*, jobject) {
    auto* sim = new GameSimulation();
    return reinterpret_cast<jlong>(sim);
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeDestroy(JNIEnv*, jobject, jlong handle) {
    delete fromHandle(handle);
}

JNIEXPORT jint JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeGetBufferSize(JNIEnv*, jobject) {
    return kTotalBufferFloats;
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeStart(JNIEnv*, jobject, jlong handle) {
    if (auto* sim = fromHandle(handle)) sim->startGame();
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeTraining(JNIEnv*, jobject, jlong handle) {
    if (auto* sim = fromHandle(handle)) sim->startTraining();
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeScenario(JNIEnv*, jobject, jlong handle, jint mode, jint day) {
    if (auto* sim = fromHandle(handle)) sim->startScenario(mode, day);
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeFreeFlight(
    JNIEnv*, jobject, jlong handle, jint mission, jfloat altitude, jfloat fuel,
    jfloat wind, jfloat wave, jfloat gravity, jfloat power, jboolean singleIgnition) {
    if (auto* sim = fromHandle(handle))
        sim->freeFlight(mission, altitude, fuel, wind, wave, gravity, power, singleIgnition == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeRestart(JNIEnv*, jobject, jlong handle) {
    if (auto* sim = fromHandle(handle)) sim->restartManual();
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeNextMission(JNIEnv*, jobject, jlong handle) {
    if (auto* sim = fromHandle(handle)) sim->nextMission();
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeLoadMission(JNIEnv*, jobject, jlong handle, jint idx, jboolean startNow) {
    if (auto* sim = fromHandle(handle)) {
        int clamped = std::max(0, std::min(3, static_cast<int>(idx)));
        sim->loadMission(static_cast<MissionId>(clamped), startNow == JNI_TRUE);
    }
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeToggleSAS(JNIEnv*, jobject, jlong handle) {
    if (auto* sim = fromHandle(handle)) sim->toggleSAS();
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeToggleAutopilot(JNIEnv*, jobject, jlong handle) {
    if (auto* sim = fromHandle(handle)) {
        if (sim->phase() == GamePhase::Title) sim->startGame();
        sim->toggleAutopilot();
    }
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeCycleCamera(JNIEnv*, jobject, jlong handle) {
    if (auto* sim = fromHandle(handle)) sim->cycleCameraMode();
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeToggleLegs(JNIEnv*, jobject, jlong handle) {
    if (auto* sim = fromHandle(handle)) sim->toggleLegsCommand();
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeSetThrottle(JNIEnv*, jobject, jlong handle, jfloat throttle) {
    if (auto* sim = fromHandle(handle)) {
        if (sim->scenario() == static_cast<int>(Scenario::Brake)) return;
        if (sim->autopilotEnabled()) sim->setAutopilot(false);
        sim->setDirectThrottle(static_cast<double>(throttle));
    }
}

JNIEXPORT void JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeStepAndPack(
    JNIEnv* env, jobject, jlong handle,
    jfloat dt,
    jboolean steerLeft, jboolean steerRight,
    jboolean boostHold, jboolean cutEngines,
    jfloatArray outArray, jboolean throttleUp, jboolean throttleDown) {

    auto* sim = fromHandle(handle);
    if (!sim || !outArray) return;

    ControlInput inp{};
    inp.throttleUp = throttleUp == JNI_TRUE;
    inp.throttleDown = throttleDown == JNI_TRUE;
    inp.steerLeft = (steerLeft == JNI_TRUE);
    inp.steerRight = (steerRight == JNI_TRUE);
    inp.boostHold = (boostHold == JNI_TRUE);
    inp.cutEngines = (cutEngines == JNI_TRUE);

    sim->step(static_cast<double>(dt), inp);
    AudioCueState audio = sim->consumeAudioState();

    jfloat buf[kTotalBufferFloats];
    std::memset(buf, 0, sizeof(buf));

    const RocketState& r = sim->rocket();
    const RocketSpec& spec = sim->spec();
    const ChopstickTower& t = sim->tower();
    const DroneShip& ship = sim->droneShip();
    const CameraState& cam = sim->camera();
    const ScoreBreakdown& sc = sim->score();

    const Vec2 relative = sim->relativeVelocity();
    int i = 0;
    buf[i++] = static_cast<float>(sim->phase());                  // 0
    buf[i++] = static_cast<float>(sim->mission().id);             // 1
    buf[i++] = static_cast<float>(spec.type);                     // 2 (0=SuperHeavy, 1=Falcon9)
    buf[i++] = static_cast<float>(sim->mission().target);         // 3 (0=Chopsticks, 1=Pad, 2=DroneShip)
    buf[i++] = static_cast<float>(sim->simTime());                // 4
    buf[i++] = static_cast<float>(sim->currentWind());            // 5
    buf[i++] = sim->sasEnabled() ? 1.0f : 0.0f;                   // 6
    buf[i++] = sim->autopilotEnabled() ? 1.0f : 0.0f;             // 7

    // Camera
    buf[i++] = static_cast<float>(cam.center.x + cam.shakeOffset.x); // 8
    buf[i++] = static_cast<float>(cam.center.y + cam.shakeOffset.y); // 9
    buf[i++] = static_cast<float>(cam.viewHeightMeters);             // 10

    // Rocket state & spec
    buf[i++] = static_cast<float>(r.pos.x);                       // 11
    buf[i++] = static_cast<float>(r.pos.y);                       // 12
    buf[i++] = static_cast<float>(relative.x);                       // 13
    buf[i++] = static_cast<float>(relative.y);                       // 14
    buf[i++] = static_cast<float>(r.angle);                       // 15
    buf[i++] = static_cast<float>(r.comFromBase);                 // 16
    buf[i++] = static_cast<float>(spec.height);                   // 17
    buf[i++] = static_cast<float>(spec.diameter);                 // 18
    buf[i++] = static_cast<float>(spec.catchPinHeightFromBase);   // 19
    buf[i++] = static_cast<float>(r.throttle);                    // 20
    buf[i++] = static_cast<float>(r.actualThrottle);              // 21
    buf[i++] = static_cast<float>(r.activeEngines);               // 22
    buf[i++] = static_cast<float>(spec.hoverEngines);             // 23
    buf[i++] = static_cast<float>(r.gimbalAngle);                 // 24
    buf[i++] = static_cast<float>(r.gridFinDeflect);              // 25
    buf[i++] = static_cast<float>(r.gridFinHeat);                 // 26
    buf[i++] = static_cast<float>(r.ignitionFlash);               // 27
    buf[i++] = static_cast<float>(r.legDeploy);                   // 28
    buf[i++] = r.legsCommanded ? 1.0f : 0.0f;                     // 29
    buf[i++] = static_cast<float>(r.altitudeBase);                // 30
    buf[i++] = static_cast<float>(sim->fuelFraction()); // 31
    buf[i++] = static_cast<float>(r.gForce);                      // 32
    buf[i++] = static_cast<float>(r.suicideBurnAlt);              // 33

    // Tower & Chopsticks
    buf[i++] = t.enabled ? 1.0f : 0.0f;                           // 34
    buf[i++] = static_cast<float>(t.towerCenterX);                // 35
    buf[i++] = static_cast<float>(t.towerWidth);                  // 36
    buf[i++] = static_cast<float>(t.towerHeight);                 // 37
    buf[i++] = static_cast<float>(t.olmHeight);                   // 38
    buf[i++] = static_cast<float>(t.olmWidth);                    // 39
    buf[i++] = static_cast<float>(t.carriageY - t.catchRailCompression); // 40
    buf[i++] = static_cast<float>(t.armClosure);                  // 41
    buf[i++] = static_cast<float>(t.waterDelugeIntensity);        // 42
    buf[i++] = static_cast<float>(t.state);                       // 43
    buf[i++] = sim->isWithinCatchEnvelope() ? 1.0f : 0.0f;        // 44

    // Drone ship & Target error
    Vec2 refPt = t.enabled ? r.catchPinCenterWorld(spec) : r.nozzleWorldPos();
    buf[i++] = static_cast<float>(ship.x);                        // 45
    buf[i++] = static_cast<float>(ship.currentY);                 // 46
    buf[i++] = static_cast<float>(ship.rollAngle);                // 47
    buf[i++] = static_cast<float>(refPt.x - sim->targetLandingX());// 48 (dxErr)
    buf[i++] = static_cast<float>(refPt.y - sim->targetLandingY() - spec.legSpanHeight * r.legDeploy);// 49 (dyErr)

    // Score & Audio cues
    buf[i++] = static_cast<float>(sc.totalScore);                 // 50
    buf[i++] = audio.engineIntensity;                             // 51
    buf[i++] = audio.engineBass;                                  // 52
    buf[i++] = audio.rcsIntensity;                                // 53

    // Pack one-shot audio bitmask + particle/shockwave counts
    int audioBits = (audio.triggerExplosion ? 1 : 0) |
                    (audio.triggerCatchClank ? 2 : 0) |
                    (audio.triggerTouchdown ? 4 : 0) |
                    (audio.triggerIgnitionPop ? 8 : 0);
    buf[54] = static_cast<float>(audioBits);

    const auto& pts = sim->particles();
    int pCount = std::min(static_cast<int>(pts.size()), kMaxParticles);
    const auto& sws = sim->shockwaves();
    int swCount = std::min(static_cast<int>(sws.size()), kMaxShockwaves);
    buf[55] = static_cast<float>(pCount * 16 + swCount);

    // See FlightData in NativeSimulation.kt. The HUD and collision tests use the same limits.
    const auto limits = sim->landingLimits();
    buf[56] = sim->isTraining() ? 1.f : 0.f;
    buf[57] = static_cast<float>(limits.maxDescentSpeed);
    buf[58] = static_cast<float>(limits.maxHorizontalSpeed);
    buf[59] = static_cast<float>(limits.maxTiltDeg);
    buf[60] = static_cast<float>(limits.maxOffsetM);
    buf[61] = static_cast<float>(limits.maxSpinDeg);
    buf[62] = static_cast<float>(sc.impactVy);
    buf[63] = static_cast<float>(sc.signedImpactVx);
    buf[64] = static_cast<float>(sc.impactAngleDeg);
    buf[65] = static_cast<float>(sc.alignmentErrorM);
    buf[66] = static_cast<float>(sc.impactSpinDeg);
    buf[67] = static_cast<float>(sc.fuelRemainingPct);
    buf[68] = static_cast<float>(sc.cause);
    buf[69] = sim->usedAutopilot() ? 1.f : 0.f;
    buf[70] = static_cast<float>(sim->targetLandingX());
    buf[71] = static_cast<float>(sim->targetLandingY());
    buf[72] = static_cast<float>(cam.mode);
    buf[73] = static_cast<float>(r.omega * kRadToDeg);
    buf[74] = static_cast<float>(sim->missionTime());
    buf[75] = static_cast<float>(ship.width);

    buf[76] = static_cast<float>(sim->scenario());
    buf[77] = 0.f; // Android applies the selected paint scheme before recording.

    // Keep physical impact and the closest approach at arm height distinct.
    const auto& pass = sc.closestPass;
    buf[78] = static_cast<float>(sc.impactDx);
    buf[79] = static_cast<float>(pass.time);
    buf[80] = static_cast<float>(pass.dx);
    buf[81] = static_cast<float>(pass.dy);
    buf[82] = static_cast<float>(pass.descentSpeed);
    buf[83] = static_cast<float>(pass.vx);
    buf[84] = static_cast<float>(pass.tiltDeg);
    buf[85] = static_cast<float>(pass.spinDeg);
    buf[86] = static_cast<float>(sim->brakeStage());
    buf[87] = static_cast<float>(sim->brakeHoldSeconds());
    buf[88] = 0.f; // Wear supplied by Android with the selected paint.

    const auto& guidance = sim->burnGuidance();
    buf[89] = static_cast<float>(guidance.cue);
    buf[90] = static_cast<float>(guidance.eta);
    buf[91] = static_cast<float>(guidance.altitude);
    buf[92] = static_cast<float>(ship.velocity.x);
    buf[93] = static_cast<float>(ship.velocity.y);
    buf[94] = static_cast<float>(sc.speedPoints);
    buf[95] = static_cast<float>(sc.anglePoints);
    buf[96] = static_cast<float>(sc.centerPoints);
    buf[97] = static_cast<float>(sc.fuelPoints);
    buf[98] = static_cast<float>(sim->ignition());
    buf[99] = static_cast<float>(sim->mission().gravity);

    int baseP = kHeaderFloats;
    int startIdx = std::max(0, static_cast<int>(pts.size()) - pCount);
    for (int p = 0; p < pCount; ++p) {
        const Particle& pt = pts[startIdx + p];
        float tAge = std::max(0.0f, std::min(1.0f, pt.age / std::max(0.001f, pt.maxAge)));
        float sz = pt.size + (pt.endSize - pt.size) * tAge;
        float alpha = pt.a * (1.0f - tAge) * (1.0f - tAge * 0.3f);
        int off = baseP + p * kFloatsPerParticle;
        buf[off + 0] = static_cast<float>(pt.pos.x);
        buf[off + 1] = static_cast<float>(pt.pos.y);
        buf[off + 2] = sz;
        buf[off + 3] = pt.r;
        buf[off + 4] = pt.g;
        buf[off + 5] = pt.b;
        buf[off + 6] = alpha;
        buf[off + 7] = pt.additive ? 1.0f : (pt.isDebris ? 2.0f : 0.0f);
        buf[off + 8] = pt.angle;
    }

    int baseSw = kHeaderFloats + kMaxParticles * kFloatsPerParticle;
    for (int s = 0; s < swCount; ++s) {
        int off = baseSw + s * kFloatsPerShockwave;
        buf[off + 0] = static_cast<float>(sws[s].pos.x);
        buf[off + 1] = static_cast<float>(sws[s].pos.y);
        buf[off + 2] = sws[s].radius;
        buf[off + 3] = sws[s].alpha;
    }

    env->SetFloatArrayRegion(outArray, 0, kTotalBufferFloats, buf);
}

JNIEXPORT jobjectArray JNICALL
Java_com_orbitalcatch_boosterlander_NativeSimulation_nativeGetTexts(JNIEnv* env, jobject, jlong handle) {
    jclass strCls = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(6, strCls, nullptr);
    auto* sim = fromHandle(handle);
    if (!sim) return arr;

    // Trademark-safe English titles for Google Play release
    std::string mTitle;
    std::string mSub;
    switch (sim->mission().id) {
        case MissionId::StarbaseIFT5:
            mTitle = "MISSION 1: TOWER CATCH";
            mSub = "Heavy Booster  |  Chopstick Tower Catch";
            break;
        case MissionId::StarbaseCrosswind:
            mTitle = "MISSION 2: CROSSWIND CATCH";
            mSub = "Heavy Booster  |  Heavy Crosswind Approach";
            break;
        case MissionId::Falcon9LZ1:
            mTitle = "MISSION 3: LANDING ZONE 1";
            mSub = "Orbital First Stage  |  Concrete Pad Landing";
            break;
        case MissionId::Falcon9DroneShip:
            mTitle = "MISSION 4: OCEAN DRONE SHIP";
            mSub = "Orbital First Stage  |  Rolling Ocean Platform";
            break;
    }

    const ScoreBreakdown& sc = sim->score();
    env->SetObjectArrayElement(arr, 0, env->NewStringUTF(mTitle.c_str()));
    env->SetObjectArrayElement(arr, 1, env->NewStringUTF(mSub.c_str()));
    env->SetObjectArrayElement(arr, 2, env->NewStringUTF(sc.headline.c_str()));
    env->SetObjectArrayElement(arr, 3, env->NewStringUTF(sc.crashReason.c_str()));
    env->SetObjectArrayElement(arr, 4, env->NewStringUTF(sc.grade.c_str()));
    env->SetObjectArrayElement(arr, 5, env->NewStringUTF(sc.autopilotUsed ? "Autopilot" : "Manual"));
    return arr;
}

} // extern "C"
