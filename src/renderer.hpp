#pragma once

#include "game.hpp"
#include <CoreGraphics/CoreGraphics.h>
#include <string>
#include <array>

namespace spacex {

enum class MenuAction { None, Previous, Next, Play, Demo, Training, Sound };

// Shared geometry for the title artwork, button cursors and pointer input.
struct TitleLayout {
    TitleLayout(double width, double height);
    static constexpr MenuAction buttons[] = {MenuAction::Previous, MenuAction::Next,
        MenuAction::Play, MenuAction::Demo, MenuAction::Training, MenuAction::Sound};
    CGRect localBounds(MenuAction action) const;
    CGRect bounds(MenuAction action) const;
    MenuAction hitTest(CGPoint point) const;

    double scale;
    CGAffineTransform transform;
    CGPoint topRight;
};

struct MissionRecords {
    int previousManual = 0, previousAssisted = 0;
    int manual = 0;
    int assisted = 0;
};

class Renderer {
public:
    Renderer();
    ~Renderer();
    MissionRecords& records(MissionId id) { return records_[static_cast<size_t>(id)]; }

    // Renders the complete frame into a CoreGraphics context (screen or offscreen PNG)
    void render(CGContextRef ctx, double width, double height, const GameSimulation& sim,
                bool muted = false, MenuAction hover = MenuAction::None, bool replay = false);

    // Offline PNG export for visual verification / snapshots
    bool renderToPNG(const std::string& path, int width, int height, const GameSimulation& sim);

private:
    std::array<MissionRecords,4> records_{};

    struct Viewport {
        double width = 1280.0;
        double height = 800.0;
        double scale = 3.0; // pixels per meter
        Vec2 camCenter{0.0, 120.0};

        CGPoint worldToScreen(const Vec2& w) const {
            double sx = width * 0.5 + (w.x - camCenter.x) * scale;
            double sy = height * 0.5 + (w.y - camCenter.y) * scale;
            return CGPointMake(sx, sy);
        }
        CGPoint worldToScreen(double wx, double wy) const {
            return worldToScreen(Vec2{wx, wy});
        }
    };

    void drawSkyAndBackdrop(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim);
    void drawTerrainOrOcean(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim);
    void drawLandingPad(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim);
    void drawDroneShip(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim);

    void drawMechazillaBack(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim);
    void drawMechazillaFront(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim);
    void drawCatchGuidanceCorridor(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim);

    void drawRocketPlume(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim, const RocketState& r);
    void drawSuperHeavy(CGContextRef ctx, const Viewport& vp, const RocketSpec& spec, const RocketState& r);
    void drawFalcon9(CGContextRef ctx, const Viewport& vp, const RocketSpec& spec, const RocketState& r);

    void drawParticles(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim, bool additivePass);
    void drawShockwaves(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim);

    void drawTracker(CGContextRef ctx, double width, double height, const GameSimulation& sim, bool replay);
    void drawHUD(CGContextRef ctx, double width, double height, const GameSimulation& sim, bool replay);
    void drawEngineClusterWidget(CGContextRef ctx, double cx, double cy, double radius, const GameSimulation& sim);
    void drawCircularGauge(CGContextRef ctx, double cx, double cy, double radius,
                           double value, double maxVal, const char* label, const char* unit,
                           CGColorRef accentColor);
    void drawTitle(CGContextRef ctx, double width, double height, const GameSimulation& sim,
                   bool muted, MenuAction hover);
    void drawEndOverlay(CGContextRef ctx, double width, double height, const GameSimulation& sim);

    void drawText(CGContextRef ctx, const std::string& text, double x, double y,
                  double fontSize, bool bold, CGFloat r, CGFloat g, CGFloat b, CGFloat a,
                  int align = 0); // 0=left, 1=center, 2=right
    void fillRoundedRect(CGContextRef ctx, CGRect rect, CGFloat radius);
    void strokeRoundedRect(CGContextRef ctx, CGRect rect, CGFloat radius, CGFloat lineWidth);

    CGColorSpaceRef colorSpace_ = nullptr;
    CGImageRef coastalSky_ = nullptr;
    CGImageRef towerImage_ = nullptr;
};

} // namespace spacex
