#include "audio.hpp"
#include "game.hpp"
#include "renderer.hpp"

#import <Cocoa/Cocoa.h>
#import <QuartzCore/QuartzCore.h>

#include <deque>
#include <iostream>
#include <set>
#include <string>

using namespace spacex;

// --- Automated Physics & Visual Verification Suite (--verify) ---
static int runVerificationSuite(const std::string& outDir) {
    Renderer renderer;
    bool allPassed = true;

    std::cout << "=== SpaceX Starbase C++20 Simulation Verification ===\n";

    auto missions = getAllMissions();
    for (size_t i = 0; i < missions.size(); ++i) {
        GameSimulation sim;
        sim.loadMission(missions[i].id, true);
        sim.setAutopilot(true);

        ControlInput empty{};
        bool savedApproach = false;
        double t = 0.0;
        const double dt = 1.0 / 60.0;

        while (t < 60.0 && sim.phase() == GamePhase::Flying) {
            sim.step(dt, empty);
            t += dt;

            // Capture mid-landing-burn approach screenshot for Mission 1 (Super Heavy)
            if (i == 0 && !savedApproach && sim.rocket().altitudeBase < 125.0 && sim.rocket().currentThrust > 1.0) {
                std::string p = outDir + "/snap_approach.png";
                renderer.renderToPNG(p, 1280, 800, sim);
                savedApproach = true;
                std::cout << "  [PNG] Saved " << p << "\n";
            }
            // Capture Falcon 9 OCISLY final approach screenshot for Mission 4
            if (i == 3 && !savedApproach && sim.rocket().altitudeBase < 55.0 && sim.rocket().currentThrust > 1.0) {
                std::string p = outDir + "/snap_falcon9_drone.png";
                renderer.renderToPNG(p, 1280, 800, sim);
                savedApproach = true;
                std::cout << "  [PNG] Saved " << p << "\n";
            }
        }

        // Step a tiny bit after catch/landing so camera zooms in & catch sparks show
        for (int k = 0; k < 25; ++k) {
            sim.step(dt, empty);
        }

        bool ok = (sim.phase() == GamePhase::CaughtSuccess || sim.phase() == GamePhase::LandedSuccess);
        std::cout << "Mission " << (i + 1) << " (" << missions[i].title << "): "
                  << (ok ? "PASS" : "FAIL")
                  << " | t=" << t << "s"
                  << " | score=" << sim.score().totalScore
                  << " (" << sim.score().grade << ")"
                  << " | Vy=" << sim.score().impactVy << " m/s"
                  << " | Angle=" << sim.score().impactAngleDeg << " deg"
                  << " | AlignErr=" << sim.score().alignmentErrorM << " m"
                  << " | Fuel=" << sim.score().fuelRemainingPct << "%";
        if (!ok) {
            std::cout << " | Reason: " << sim.score().crashReason;
            allPassed = false;
        }
        std::cout << "\n";

        if (i == 0) {
            std::string p = outDir + "/snap_caught.png";
            renderer.renderToPNG(p, 1280, 800, sim);
            std::cout << "  [PNG] Saved " << p << "\n";
        }
    }

    // Also render title screen snapshot
    {
        GameSimulation titleSim;
        titleSim.loadMission(MissionId::StarbaseIFT5, false);
        std::string p = outDir + "/snap_title.png";
        renderer.renderToPNG(p, 1280, 800, titleSim);
        std::cout << "  [PNG] Saved " << p << "\n";
    }

    return allPassed ? 0 : 1;
}

// --- Native macOS Game View ---
static NSString* recordKey(MissionId id, bool assisted) {
    return [NSString stringWithFormat:@"orbitalCatch.150.%d.%@.best",int(id),assisted?@"auto":@"manual"];
}

static NSString* previousRecordKey(MissionId id, bool assisted) {
    return [NSString stringWithFormat:@"orbitalCatch.%d.%@.best",int(id),assisted?@"auto":@"manual"];
}

@interface SpaceXGameView : NSView {
    NSUserDefaults* _recordStore;
    GameSimulation* _sim;
    Renderer* _renderer;
    ProceduralAudio* _audio;
    std::set<unsigned short> _pressedKeys;
    NSTimer* _timer;
    CFTimeInterval _lastTime;
    // Read-only snapshots preserve the exact controls, particles and camera shown
    // during the last five seconds. Playback never steps or scores the live game.
    std::deque<GameSimulation> _history;
    bool _replaying;
    double _replayTime;
    size_t _replayFrame;
}
- (instancetype)initWithFrame:(NSRect)frameRect;
- (instancetype)initWithFrame:(NSRect)frameRect records:(NSUserDefaults*)store;
- (void)startLoop;
- (void)stopLoop;
@end

@implementation SpaceXGameView

- (instancetype)initWithFrame:(NSRect)frameRect {
    // A standalone view, including test fixtures, never touches player preferences.
    return [self initWithFrame:frameRect records:nil];
}

- (instancetype)initWithFrame:(NSRect)frameRect records:(NSUserDefaults*)store {
    self = [super initWithFrame:frameRect];
    if (self) {
        _sim = new GameSimulation();
        _renderer = new Renderer();
        _recordStore = store;
        for (const auto& mission : getAllMissions()) {
            auto& best=_renderer->records(mission.id);
            best.manual=int([store integerForKey:recordKey(mission.id,false)]);
            best.assisted=int([store integerForKey:recordKey(mission.id,true)]);
            best.previousManual=int([store integerForKey:previousRecordKey(mission.id,false)]);
            best.previousAssisted=int([store integerForKey:previousRecordKey(mission.id,true)]);
        }
        _audio = new ProceduralAudio();
        _audio->start();
        _lastTime = CACurrentMediaTime();
    }
    return self;
}

- (void)dealloc {
    [self stopLoop];
    delete _audio;
    delete _renderer;
    delete _sim;
}

- (BOOL)acceptsFirstResponder {
    return YES;
}

- (BOOL)isOpaque {
    return YES;
}

- (void)startLoop {
    _lastTime = CACurrentMediaTime();
    _timer = [NSTimer scheduledTimerWithTimeInterval:(1.0 / 60.0)
                                              target:self
                                            selector:@selector(onTick:)
                                            userInfo:nil
                                             repeats:YES];
    [[NSRunLoop mainRunLoop] addTimer:_timer forMode:NSRunLoopCommonModes];
}

- (void)stopLoop {
    if (_timer) {
        [_timer invalidate];
        _timer = nil;
    }
    if (_audio) {
        _audio->stop();
    }
}

- (BOOL)isKeyDown:(unsigned short)keyCode {
    return _pressedKeys.find(keyCode) != _pressedKeys.end();
}

- (void)resetCursorRects {
    [super resetCursorRects];
    if (_sim->phase() != GamePhase::Title) return;
    TitleLayout layout(self.bounds.size.width, self.bounds.size.height);
    for (MenuAction action : TitleLayout::buttons) {
        [self addCursorRect:layout.bounds(action) cursor:NSCursor.pointingHandCursor];
    }
}

- (void)performMenuAction:(MenuAction)action {
    switch (action) {
        case MenuAction::Previous:
        case MenuAction::Next: {
            const int count = static_cast<int>(getAllMissions().size());
            const int step = action == MenuAction::Next ? 1 : -1;
            const int index = (static_cast<int>(_sim->mission().id) + step + count) % count;
            _sim->loadMission(static_cast<MissionId>(index), false);
            break;
        }
        case MenuAction::Training:
            _pressedKeys.clear();
            _sim->startTraining();
            [self.window invalidateCursorRectsForView:self];
            break;
        case MenuAction::Play:
        case MenuAction::Demo:
            _pressedKeys.clear();
            _sim->setAutopilot(action == MenuAction::Demo);
            _sim->startGame();
            [self.window invalidateCursorRectsForView:self];
            break;
        case MenuAction::Sound:
            _audio->toggleMute();
            break;
        case MenuAction::None:
            break;
    }
}

- (void)mouseDown:(NSEvent*)event {
    if (_sim->phase() != GamePhase::Title) return;
    TitleLayout layout(self.bounds.size.width, self.bounds.size.height);
    [self performMenuAction:layout.hitTest([self convertPoint:event.locationInWindow fromView:nil])];
}

- (void)recordLanding {
    const auto& result=_sim->score();
    if (_sim->isTraining()) return;
    const auto id=_sim->mission().id;
    auto& records=_renderer->records(id);
    // The contact snapshot remembers any assistance, even after a manual takeover.
    int& best=result.autopilotUsed ? records.assisted : records.manual;
    if (result.totalScore>best) {
        best=result.totalScore;
        [_recordStore setInteger:best forKey:recordKey(id,result.autopilotUsed)];
    }
}

- (void)onTick:(NSTimer*)timer {
    (void)timer;
    CFTimeInterval now = CACurrentMediaTime();
    double dt = now - _lastTime;
    _lastTime = now;
    if (dt < 0.001) dt = 1.0 / 60.0;
    if (dt > 0.05) dt = 0.05;

    if (_replaying) {
        _replayTime += dt*0.5;
        while (_replayFrame+1 < _history.size() && _history[_replayFrame+1].missionTime() <= _replayTime) {
            ++_replayFrame;
        }
        if (_replayTime >= _sim->missionTime()) _replaying = false;
        [self setNeedsDisplay:YES];
        return;
    }
    ControlInput inp;
    // macOS virtual keycodes:
    // W=13, S=1, A=0, D=2, Up=126, Down=125, Left=123, Right=124
    // Space=49, X=7, Z=6, L=37, E=14
    if (!_sim->isTraining()) {
        inp.throttleUp = [self isKeyDown:13] || [self isKeyDown:126];
        inp.throttleDown = [self isKeyDown:1] || [self isKeyDown:125];
    }
    inp.steerLeft = [self isKeyDown:0] || [self isKeyDown:123];
    inp.steerRight = [self isKeyDown:2] || [self isKeyDown:124];
    inp.boostHold = [self isKeyDown:49];
    inp.cutEngines = [self isKeyDown:7];
    inp.maxEngines = [self isKeyDown:6];
    inp.toggleLegs = [self isKeyDown:37];
    inp.toggleEngineMode = [self isKeyDown:14];

    if (_sim->phase()==GamePhase::Flying) {
        if (_sim->missionTime()==0) _history.clear();
        if (_history.empty() || _sim->missionTime()-_history.back().missionTime() >= 1.0/30.0-1e-9) {
            _history.push_back(*_sim);
            while (_history.size()>151 || _history.front().missionTime()+5 < _sim->missionTime())
                _history.pop_front();
        }
    }
    const bool wasFlying=_sim->phase()==GamePhase::Flying;
    _sim->step(_sim->isTraining() ? dt * 0.5 : dt, inp);
    if (wasFlying && (_sim->phase()==GamePhase::CaughtSuccess ||
                      _sim->phase()==GamePhase::LandedSuccess)) {
        [self recordLanding];
    }
    _audio->update(_sim->consumeAudioState());
    [self setNeedsDisplay:YES];
}

- (void)keyDown:(NSEvent*)event {
    unsigned short code = [event keyCode];
    // A held launch key must be released before it can command full thrust.
    if (event.isARepeat) return;
    if (_sim->phase() == GamePhase::Title) {
        switch (code) {
            case 36: case 49: case 76: [self performMenuAction:MenuAction::Play]; break;
            case 17: [self performMenuAction:MenuAction::Training]; break; // T
            case 35: [self performMenuAction:MenuAction::Demo]; break; // P
            case 46: [self performMenuAction:MenuAction::Sound]; break; // M
            case 123: [self performMenuAction:MenuAction::Previous]; break;
            case 124: [self performMenuAction:MenuAction::Next]; break;
            case 18: case 19: case 20: case 21: // 1–4 select without launching
                _sim->loadMission(static_cast<MissionId>(code - 18), false);
                break;
            case 53: [NSApp terminate:nil]; break;
            default: break;
        }
        return;
    }

    if (_replaying) {
        if (code==9 || code==53) _replaying=false;
        return;
    }
    if (_sim->phase()!=GamePhase::Flying && code==9 && !_history.empty()) {
        _pressedKeys.clear();
        _replaying=true;
        _replayTime=_history.front().missionTime();
        _replayFrame=0;
        _audio->update({});
        return;
    }
    // The training lesson increments throttle by one point per tap. Capture short
    // taps even when both key events occur between two frames.
    if (_sim->isTraining() && _sim->phase()==GamePhase::Flying &&
        (code==13 || code==126 || code==1 || code==125)) {
        _sim->setAutopilot(false);
        _sim->setDirectThrottle(_sim->rocket().throttle + ((code==13 || code==126) ? 0.01 : -0.01));
        return;
    }
    if (!_pressedKeys.insert(code).second) return;
    switch (code) {
        case 15: // R -> Restart
            _sim->restartManual();
            break;
        case 45: // N -> Next mission
            _sim->nextMission();
            break;
        case 4:  // H -> Toggle SAS
            _sim->toggleSAS();
            break;
        case 35: // P -> Toggle SpaceX Autopilot
            _sim->toggleAutopilot();
            break;
        case 8:  // C -> Cycle camera
            _sim->cycleCameraMode();
            break;
        case 46: // M -> Mute audio
            _audio->toggleMute();
            break;
        case 18: // 1 -> Starbase IFT-5
            _sim->loadMission(MissionId::StarbaseIFT5, true);
            break;
        case 19: // 2 -> Windy Starbase
            _sim->loadMission(MissionId::StarbaseCrosswind, true);
            break;
        case 20: // 3 -> Falcon 9 LZ-1
            _sim->loadMission(MissionId::Falcon9LZ1, true);
            break;
        case 21: // 4 -> Falcon 9 OCISLY Drone Ship
            _sim->loadMission(MissionId::Falcon9DroneShip, true);
            break;
        case 53: // Esc returns to the selected mission in the title menu.
            _pressedKeys.clear();
            _history.clear();
            _sim->setAutopilot(false);
            _sim->loadMission(_sim->mission().id, false);
            [self.window invalidateCursorRectsForView:self];
            break;
        default:
            break;
    }
}

- (void)keyUp:(NSEvent*)event {
    _pressedKeys.erase([event keyCode]);
}

- (void)drawRect:(NSRect)dirtyRect {
    (void)dirtyRect;
    CGContextRef ctx = [[NSGraphicsContext currentContext] CGContext];
    if (!ctx) return;
    NSRect b = [self bounds];
    MenuAction hover = MenuAction::None;
    if (_sim->phase() == GamePhase::Title) {
        NSPoint point = [self convertPoint:self.window.mouseLocationOutsideOfEventStream fromView:nil];
        hover = TitleLayout(b.size.width, b.size.height).hitTest(point);
    }
    const auto& frame=_replaying ? _history[_replayFrame] : *_sim;
    _renderer->render(ctx, b.size.width, b.size.height, frame, _audio->isMuted(), hover, _replaying);
}

@end

@interface SpaceXAppDelegate : NSObject <NSApplicationDelegate, NSWindowDelegate>
@property(strong) NSWindow* window;
@property(strong) SpaceXGameView* gameView;
@end

@implementation SpaceXAppDelegate

- (void)applicationDidFinishLaunching:(NSNotification*)notification {
    (void)notification;

    NSRect frame = NSMakeRect(0, 0, 1280, 820);
    NSWindowStyleMask style = NSWindowStyleMaskTitled |
                              NSWindowStyleMaskClosable |
                              NSWindowStyleMaskMiniaturizable |
                              NSWindowStyleMaskResizable;

    self.window = [[NSWindow alloc] initWithContentRect:frame
                                              styleMask:style
                                                backing:NSBackingStoreBuffered
                                                  defer:NO];
    [self.window setTitle:@"Orbital Catch — Booster Lander"];
    [self.window setMinSize:NSMakeSize(960, 640)];
    [self.window center];
    [self.window setAppearance:[NSAppearance appearanceNamed:NSAppearanceNameDarkAqua]];
    [self.window setDelegate:self];

    self.gameView = [[SpaceXGameView alloc] initWithFrame:frame records:NSUserDefaults.standardUserDefaults];
    [self.window setContentView:self.gameView];
    [self.window makeFirstResponder:self.gameView];
    [self.window makeKeyAndOrderFront:nil];

    [NSApp activateIgnoringOtherApps:YES];
    [self.gameView startLoop];
}

- (BOOL)applicationShouldTerminateAfterLastWindowClosed:(NSApplication*)sender {
    (void)sender;
    return YES;
}

- (void)applicationWillTerminate:(NSNotification*)notification {
    (void)notification;
    [self.gameView stopLoop];
}

@end

int main(int argc, const char* argv[]) {
    for (int i = 1; i < argc; ++i) {
        std::string arg = argv[i];
        if (arg == "--verify") {
            std::string outDir = (i + 1 < argc) ? argv[i + 1] : ".";
            return runVerificationSuite(outDir);
        }
    }

    @autoreleasepool {
        NSApplication* app = [NSApplication sharedApplication];
        [app setActivationPolicy:NSApplicationActivationPolicyRegular];

        // Minimal macOS menu bar so Cmd+Q works cleanly
        NSMenu* menubar = [[NSMenu alloc] init];
        NSMenuItem* appMenuItem = [[NSMenuItem alloc] init];
        [menubar addItem:appMenuItem];
        [app setMainMenu:menubar];
        NSMenu* appMenu = [[NSMenu alloc] init];
        NSMenuItem* quitItem = [[NSMenuItem alloc] initWithTitle:@"Quit Orbital Catch"
                                                          action:@selector(terminate:)
                                                   keyEquivalent:@"q"];
        [appMenu addItem:quitItem];
        [appMenuItem setSubmenu:appMenu];

        // NSApplication does not retain its delegate. Keep it alive for the event loop.
        __attribute__((objc_precise_lifetime)) SpaceXAppDelegate* delegate = [[SpaceXAppDelegate alloc] init];
        [app setDelegate:delegate];
        [app run];
    }
    return 0;
}
