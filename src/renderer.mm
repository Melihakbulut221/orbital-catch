#include "renderer.hpp"

#import <Cocoa/Cocoa.h>
#import <CoreText/CoreText.h>
#import <ImageIO/ImageIO.h>
#import <UniformTypeIdentifiers/UniformTypeIdentifiers.h>

#include <cmath>
#include <cstdio>
#include <iomanip>
#include <sstream>

namespace spacex {

namespace {

std::string fmt1(double v) {
    char buf[64];
    std::snprintf(buf, sizeof(buf), "%.1f", v);
    return buf;
}

std::string offsetLabel(double dx) {
    char buf[64];
    const char* side = dx > 0 ? " R" : dx < 0 ? " L" : "";
    std::snprintf(buf, sizeof(buf), "%.2f m%s", std::abs(dx), side);
    return buf;
}

std::string fmt0(double v) {
    char buf[64];
    std::snprintf(buf, sizeof(buf), "%.0f", v);
    return buf;
}

CGColorRef makeColor(CGColorSpaceRef cs, CGFloat r, CGFloat g, CGFloat b, CGFloat a) {
    CGFloat comps[4] = {r, g, b, a};
    return CGColorCreate(cs, comps);
}

// Common primitives for the instruments and vehicle details. All positions are in points.
using Ink = uint32_t;
constexpr Ink ice = 0xf1faff, mutedBlue = 0xa4bfd8, mint = 0x59f2cf, cyan = 0x69dcff,
              amber = 0xffbf7f, warning = 0xff9064, navy = 0x061224;
constexpr double red(Ink c) { return ((c >> 16) & 255) / 255.0; }
constexpr double green(Ink c) { return ((c >> 8) & 255) / 255.0; }
constexpr double blue(Ink c) { return (c & 255) / 255.0; }

void fill(CGContextRef ctx, Ink c, double alpha = 1) {
    CGContextSetRGBFillColor(ctx, red(c), green(c), blue(c), alpha);
}
void stroke(CGContextRef ctx, Ink c, double lw, double alpha = 1) {
    CGContextSetRGBStrokeColor(ctx, red(c), green(c), blue(c), alpha);
    CGContextSetLineWidth(ctx, lw);
}
void line(CGContextRef ctx, double x0, double y0, double x1, double y1) {
    CGContextMoveToPoint(ctx, x0, y0);
    CGContextAddLineToPoint(ctx, x1, y1);
}
void dot(CGContextRef ctx, double x, double y, double r) {
    CGContextFillEllipseInRect(ctx, CGRectMake(x-r, y-r, 2*r, 2*r));
}
void flare(CGContextRef ctx, CGColorSpaceRef cs, double x, double y,
           double radius, Ink c, double strength) {
    if (radius < 0.4 || strength <= 0) return;
    CGFloat stops[]{0, 0.2, 1};
    CGFloat colors[]{red(c),green(c),blue(c),strength,
                     red(c),green(c),blue(c),strength*0.46,
                     red(c),green(c),blue(c),0};
    CGGradientRef gradient = CGGradientCreateWithColorComponents(cs, colors, stops, 3);
    CGPoint center = CGPointMake(x,y);
    CGContextDrawRadialGradient(ctx, gradient, center, 0, center, radius, 0);
    CGGradientRelease(gradient);
}
void gradient(CGContextRef ctx, CGColorSpaceRef cs, double x1, double y1, double x2, double y2,
              Ink a, Ink b, double alpha1 = 1, double alpha2 = 1) {
    CGFloat colors[]{red(a), green(a), blue(a), alpha1, red(b), green(b), blue(b), alpha2};
    CGGradientRef gradient = CGGradientCreateWithColorComponents(cs, colors, nullptr, 2);
    CGContextDrawLinearGradient(ctx, gradient, CGPointMake(x1,y1), CGPointMake(x2,y2), 0);
    CGGradientRelease(gradient);
}

// Support both the .app bundle and the standalone Makefile build. Decode only once.
CGImageRef loadArt(NSString* name) {
    @autoreleasepool {
        NSBundle* bundle = NSBundle.mainBundle;
        NSString* asset = [@"android/app/src/main/res/drawable-nodpi" stringByAppendingPathComponent:name];
        NSString* dir = bundle.executablePath.stringByDeletingLastPathComponent;
        for (NSString* path in @[[bundle.resourcePath stringByAppendingPathComponent:name],
                                 [dir stringByAppendingPathComponent:asset], asset]) {
            if (![NSFileManager.defaultManager fileExistsAtPath:path]) continue;
            CGImageSourceRef source = CGImageSourceCreateWithURL(
                (__bridge CFURLRef)[NSURL fileURLWithPath:path], nullptr);
            if (!source) continue;
            CGImageRef image = CGImageSourceCreateImageAtIndex(source, 0, nullptr);
            CFRelease(source);
            if (image) return image;
        }
    }
    return nullptr;
}

} // namespace

TitleLayout::TitleLayout(double width, double height) {
    scale = std::min(width / 1280.0, height / 800.0);
    transform = CGAffineTransformMake(scale, 0, 0, scale,
                                      (width - 1280 * scale) * 0.5, (height - 800 * scale) * 0.5);
    topRight = CGPointApplyAffineTransform(CGPointMake(width, height), CGAffineTransformInvert(transform));
}

CGRect TitleLayout::localBounds(MenuAction action) const {
    switch (action) {
        case MenuAction::Previous: return CGRectMake(424, 309, 54, 54);
        case MenuAction::Next:     return CGRectMake(490, 309, 54, 54);
        case MenuAction::Play:     return CGRectMake(96, 184, 448, 68);
        case MenuAction::Demo:     return CGRectMake(316, 105, 228, 60);
        case MenuAction::Training: return CGRectMake(96, 105, 208, 60);
        case MenuAction::Sound:    return CGRectMake(topRight.x - 182, topRight.y - 82, 146, 46);
        case MenuAction::None:     return CGRectZero;
    }
}

CGRect TitleLayout::bounds(MenuAction action) const {
    return CGRectApplyAffineTransform(localBounds(action), transform);
}

MenuAction TitleLayout::hitTest(CGPoint point) const {
    for (auto action : buttons) {
        if (CGRectContainsPoint(bounds(action), point)) return action;
    }
    return MenuAction::None;
}

Renderer::Renderer() {
    colorSpace_ = CGColorSpaceCreateDeviceRGB();
    coastalSky_ = loadArt(@"coastal_sunset.png");
    towerImage_ = loadArt(@"catch_tower.png");
}

Renderer::~Renderer() {
    if (coastalSky_) CGImageRelease(coastalSky_);
    if (towerImage_) CGImageRelease(towerImage_);
    if (colorSpace_) {
        CGColorSpaceRelease(colorSpace_);
        colorSpace_ = nullptr;
    }
}

void Renderer::fillRoundedRect(CGContextRef ctx, CGRect rect, CGFloat radius) {
    CGPathRef path = CGPathCreateWithRoundedRect(rect, radius, radius, nullptr);
    CGContextAddPath(ctx, path);
    CGContextFillPath(ctx);
    CGPathRelease(path);
}

void Renderer::strokeRoundedRect(CGContextRef ctx, CGRect rect, CGFloat radius, CGFloat lineWidth) {
    CGPathRef path = CGPathCreateWithRoundedRect(rect, radius, radius, nullptr);
    CGContextSetLineWidth(ctx, lineWidth);
    CGContextAddPath(ctx, path);
    CGContextStrokePath(ctx);
    CGPathRelease(path);
}

void Renderer::drawText(CGContextRef ctx, const std::string& text, double x, double y,
                        double fontSize, bool bold, CGFloat r, CGFloat g, CGFloat b, CGFloat a,
                        int align) {
    if (text.empty()) return;
    @autoreleasepool {
        NSString* str = [NSString stringWithUTF8String:text.c_str()];
        if (!str) return;
        NSFont* font = bold
                           ? [NSFont monospacedSystemFontOfSize:fontSize weight:NSFontWeightBold]
                           : [NSFont systemFontOfSize:fontSize weight:NSFontWeightMedium];
        NSColor* color = [NSColor colorWithDeviceRed:r green:g blue:b alpha:a];
        NSDictionary* attrs = @{
            NSFontAttributeName : font,
            NSForegroundColorAttributeName : color
        };
        NSAttributedString* attrStr = [[NSAttributedString alloc] initWithString:str attributes:attrs];
        CTLineRef line = CTLineCreateWithAttributedString((__bridge CFAttributedStringRef)attrStr);
        CGRect bounds = CTLineGetBoundsWithOptions(line, 0);

        double drawX = x;
        if (align == 1) drawX -= bounds.size.width * 0.5;
        else if (align == 2) drawX -= bounds.size.width;

        CGContextSaveGState(ctx);
        CGContextSetTextMatrix(ctx, CGAffineTransformIdentity);
        CGContextSetTextPosition(ctx, drawX, y);
        CTLineDraw(line, ctx);
        CGContextRestoreGState(ctx);
        CFRelease(line);
    }
}

void Renderer::render(CGContextRef ctx, double width, double height, const GameSimulation& sim,
                      bool muted, MenuAction hover, bool replay) {
    if (width <= 0 || height <= 0) return;
    CGContextSaveGState(ctx);
    CGContextSetAllowsAntialiasing(ctx, true);
    CGContextSetShouldAntialias(ctx, true);

    if (sim.phase() == GamePhase::Title) {
        drawTitle(ctx, width, height, sim, muted, hover);
        CGContextRestoreGState(ctx);
        return;
    }

    const CameraState& cam = sim.camera();
    Viewport vp;
    vp.width = width;
    vp.height = height;
    vp.scale = height / std::max(80.0, cam.viewHeightMeters);
    vp.camCenter = cam.center + cam.shakeOffset;

    // 1. Sky, stars, sunset horizon, Starbase tank farm
    drawSkyAndBackdrop(ctx, vp, sim);

    // 2. Ground / Gulf of Mexico / Atlantic ocean
    drawTerrainOrOcean(ctx, vp, sim);

    // 3. Landing pads / Drone ship
    if (sim.mission().target == LandingTargetType::LandingZonePad) {
        drawLandingPad(ctx, vp, sim);
    } else if (sim.mission().target == LandingTargetType::DroneShipOCISLY) {
        drawDroneShip(ctx, vp, sim);
    }

    // 4. Mechazilla BACK layer (Tower truss, OLM, Back Chopstick Arm, laser guide corridor)
    if (sim.tower().enabled) {
        drawMechazillaBack(ctx, vp, sim);
        drawCatchGuidanceCorridor(ctx, vp, sim);
    }

    // 5. Non-additive smoke/steam particles behind & around
    drawParticles(ctx, vp, sim, false);

    // 6. Rocket Engine Plume + Rocket Body (if not destroyed)
    if (sim.phase() != GamePhase::Crashed) {
        drawRocketPlume(ctx, vp, sim, sim.rocket());
        if (sim.spec().type == VehicleType::SuperHeavy) {
            drawSuperHeavy(ctx, vp, sim.spec(), sim.rocket());
        } else {
            drawFalcon9(ctx, vp, sim.spec(), sim.rocket());
        }
    }

    // 7. Mechazilla FRONT layer (Front Chopstick Arm + glowing catch rail OVER the rocket!)
    if (sim.tower().enabled) {
        drawMechazillaFront(ctx, vp, sim);
    }

    // 8. Additive glow particles (fireballs, Mach sparks, RCS puffs) & Shockwaves
    drawParticles(ctx, vp, sim, true);
    drawShockwaves(ctx, vp, sim);

    // Show the same simulated vehicle at readable scale while it is still distant.
    if (sim.phase() == GamePhase::Flying) drawTracker(ctx, width, height, sim, replay);
    // 9. Flight instruments
    drawHUD(ctx, width, height, sim, replay);

    if (sim.phase() == GamePhase::CaughtSuccess ||
        sim.phase() == GamePhase::LandedSuccess ||
        sim.phase() == GamePhase::Crashed) {
        drawEndOverlay(ctx, width, height, sim);
    }

    CGContextRestoreGState(ctx);
}

void Renderer::drawSkyAndBackdrop(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim) {
    const double w = vp.width, h = vp.height;
    const bool title = sim.phase() == GamePhase::Title;
    const double horizon = vp.worldToScreen(0,0).y;
    if (coastalSky_) {
        // The distant sky moves with the horizon. The foreground equipment uses true world scale.
        const double horizonFromTop = 0.797;
        const double imageH = std::max(h, (h-horizon)/horizonFromTop);
        const double imageW = std::max(w, h * 1.72);
        const double imageY = horizon - (1-horizonFromTop) * imageH;
        const double center = clamp(w*0.5 - vp.camCenter.x*0.06, w-imageW*0.5, imageW*0.5);
        CGContextDrawImage(ctx, CGRectMake(center - imageW*0.5, imageY, imageW, imageH), coastalSky_);
        if (imageY + imageH < h) {
            fill(ctx, 0x06182c);
            CGContextFillRect(ctx, CGRectMake(0,imageY+imageH-1,w,h-imageH-imageY+1));
        }
    } else {
        CGFloat stops[] = {0.0, 0.29, 0.61, 0.83, 1.0};
        CGFloat colors[] = {
            0.015, 0.036, 0.102, 1.0,
            0.035, 0.117, 0.220, 1.0,
            0.128, 0.275, 0.410, 1.0,
            0.920, 0.412, 0.245, 1.0,
            1.000, 0.763, 0.425, 1.0
        };
        auto sky = CGGradientCreateWithColorComponents(colorSpace_, colors, stops, 5);
        CGContextDrawLinearGradient(ctx, sky, CGPointMake(0,h), CGPointMake(0,horizon),
                                    kCGGradientDrawsAfterEndLocation);
        CGGradientRelease(sky);
        const double sunX = w * (title ? 0.83 : 0.71), sunY = horizon+0.047*h;
        flare(ctx,colorSpace_,sunX,sunY,w*0.36,0xffb55a,0.7);
        fill(ctx,0xffedb8);
        dot(ctx,sunX,sunY,h*0.037);
        for (int i=0;i<35;++i) {
            const double x = w*(0.5+std::sin(i*7.17)*0.56) + 11*std::sin(sim.simTime()*0.1+i);
            const double y = sunY + h*(0.09+std::sin(i*5.488)*0.12);
            const double len = w*(0.05+0.035*(i%5));
            fill(ctx, i%3 ? 0xffcb82 : 0x453558, 0.13);
            CGContextMoveToPoint(ctx, x, y);
            CGContextAddQuadCurveToPoint(ctx, x+len*0.5,y+h*0.025,x+len,y+0.008*h);
            CGContextAddLineToPoint(ctx,x+len*0.32,y-0.0014*h);
            CGContextFillPath(ctx);
        }
    }
    gradient(ctx, colorSpace_, 0,h,0,h*0.60, 0x020b1b,0x032544,0.68,0.0);
    for (int i=0;i<117;++i) {
        const double x = std::fmod(i*197.3+41,w), y = h*(0.66+0.338*std::fmod(i*0.371,1.0));
        fill(ctx,0xd9ecff, 0.24 + 0.18*std::sin(sim.simTime()*(1.1+i%4*0.35)+i));
        dot(ctx,x,y, i%8 ? 0.62 : 1.02);
    }

    // Starbase Cryogenic Tank Farm silhouette in background (when on land missions)
    if (sim.mission().target != LandingTargetType::DroneShipOCISLY) {
        CGPoint gndLeft = vp.worldToScreen(-400.0, 0.0);
        double baseY = gndLeft.y;

        // Distant coastal dunes / marsh line
        CGContextSetRGBFillColor(ctx, 0.14, 0.14, 0.19, 0.75);
        CGContextBeginPath(ctx);
        CGContextMoveToPoint(ctx, 0, baseY);
        for (int i = 0; i <= 24; ++i) {
            double x = (vp.width * i) / 24.0;
            double hill = (5.0 + 3.5 * std::sin(i * 0.8) + 2.0 * std::cos(i * 1.9)) * vp.scale * 0.4;
            CGContextAddLineToPoint(ctx, x, baseY + hill);
        }
        CGContextAddLineToPoint(ctx, vp.width, baseY);
        CGContextClosePath(ctx);
        CGContextFillPath(ctx);

        // Starbase vertical cryo propellant tanks (GSE tanks) on right-hand background
        double tankXs[6] = {78.0, 92.0, 106.0, 120.0, 134.0, -110.0};
        for (int i = 0; i < 6; ++i) {
            CGPoint tp = vp.worldToScreen(tankXs[i], 0.0);
            double tw = 8.5 * vp.scale;
            double th = ((i % 2 == 0) ? 26.0 : 21.0) * vp.scale;
            CGContextSetRGBFillColor(ctx, 0.28, 0.30, 0.36, 0.82);
            CGContextFillRect(ctx, CGRectMake(tp.x - tw * 0.5, tp.y, tw, th));
            CGContextFillEllipseInRect(ctx, CGRectMake(tp.x - tw * 0.5, tp.y + th - tw * 0.35, tw, tw * 0.7));
            // Walkway, pipe bands, rim light and warning lights.
            stroke(ctx,0x192237,std::max(0.8,0.35*vp.scale),0.8);
            for(int band=1; band<5; ++band)
                line(ctx,tp.x-tw*0.5,tp.y+th*band/5,tp.x+tw*0.5,tp.y+th*band/5);
            line(ctx,tp.x-tw*0.22,tp.y,tp.x-tw*0.22,tp.y+th);
            line(ctx,tp.x-tw*0.14,tp.y,tp.x-tw*0.14,tp.y+th);
            CGContextStrokePath(ctx);
            fill(ctx,0xffc583);
            dot(ctx,tp.x+tw*0.36,tp.y+th*0.72,std::max(0.7,0.36*vp.scale));
            // Subtle sunset highlight on right rim
            CGContextSetRGBFillColor(ctx, 0.95, 0.68, 0.45, 0.25);
            CGContextFillRect(ctx, CGRectMake(tp.x + tw * 0.25, tp.y, tw * 0.22, th));
        }

        // Methane flare stack in background with tiny flickering orange flame
        CGPoint flareBase = vp.worldToScreen(158.0, 0.0);
        double flareH = 38.0 * vp.scale;
        CGContextSetRGBStrokeColor(ctx, 0.25, 0.26, 0.32, 0.9);
        CGContextSetLineWidth(ctx, std::max(1.2, 0.9 * vp.scale));
        CGContextMoveToPoint(ctx, flareBase.x, flareBase.y);
        CGContextAddLineToPoint(ctx, flareBase.x, flareBase.y + flareH);
        CGContextStrokePath(ctx);

        double flicker = 0.8 + 0.35 * std::sin(sim.simTime() * 14.0);
        CGContextSetRGBFillColor(ctx, 1.0, 0.58, 0.16, 0.85);
        CGContextFillEllipseInRect(ctx, CGRectMake(flareBase.x - 2.2 * vp.scale * 0.4,
                                                   flareBase.y + flareH,
                                                   4.4 * vp.scale * 0.4 * flicker,
                                                   7.0 * vp.scale * 0.4 * flicker));
    }
}

void Renderer::drawTerrainOrOcean(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim) {
    CGPoint gnd = vp.worldToScreen(0.0, 0.0);
    double groundY = gnd.y;

    if (sim.mission().target == LandingTargetType::DroneShipOCISLY) {
        // Keep the sunset reflection in the artwork. Add rippling crests with the ship's wave phase.
        if (coastalSky_) {
            for (int i=0; i<150; ++i) {
                const double x = vp.width*std::fmod(i*0.9287,1.0);
                const double y = groundY-std::fmod(i*23.271,std::max(5.0,groundY*0.58));
                const double motion = std::sin(sim.simTime()*2.8+i*0.7);
                stroke(ctx, x < vp.width*0.6 ? 0x6e93c9 : 0xffbc72, 0.8, 0.07+0.06*motion);
                line(ctx,x,y+motion,x+6+i%19,y+1.2*motion);
                CGContextStrokePath(ctx);
            }
            return;
        }
        // Deep Atlantic ocean with animated sunset waves!
        CGFloat loc[3] = {0.0, 0.4, 1.0};
        CGFloat comps[12] = {
            0.03, 0.08, 0.16, 1.0,
            0.06, 0.16, 0.28, 1.0,
            0.14, 0.26, 0.38, 1.0
        };
        CGGradientRef seaGrad = CGGradientCreateWithColorComponents(colorSpace_, comps, loc, 3);
        CGContextDrawLinearGradient(ctx, seaGrad,
                                    CGPointMake(0, 0),
                                    CGPointMake(0, groundY + 6.0 * vp.scale),
                                    0);
        CGGradientRelease(seaGrad);

        // Animated wave crests
        double amp = sim.mission().waveAmplitude;
        for (int layer = 0; layer < 3; ++layer) {
            CGContextBeginPath(ctx);
            double layerOffset = (2 - layer) * 1.4;
            CGContextMoveToPoint(ctx, 0, 0);
            for (int i = 0; i <= 60; ++i) {
                double sx = (vp.width * i) / 60.0;
                double wx = vp.camCenter.x + (sx - vp.width * 0.5) / vp.scale;
                double wy = layerOffset +
                            amp * (0.75 * std::sin(wx * 0.08 + sim.simTime() * (1.2 + layer * 0.35)) +
                                   0.35 * std::cos(wx * 0.19 - sim.simTime() * 1.8));
                CGPoint p = vp.worldToScreen(wx, wy);
                CGContextAddLineToPoint(ctx, sx, p.y);
            }
            CGContextAddLineToPoint(ctx, vp.width, 0);
            CGContextClosePath(ctx);
            CGContextSetRGBFillColor(ctx, 0.04 + layer * 0.025, 0.12 + layer * 0.045, 0.22 + layer * 0.055, 0.72);
            CGContextFillPath(ctx);
        }
        return;
    }

    // Starbase / Cape Canaveral coastal concrete & sandy ground
    CGFloat loc[3] = {0.0, 0.45, 1.0};
    CGFloat comps[12] = {
        0.009, 0.023, 0.069, 1.0,
        0.018, 0.053, 0.099, 1.0,
        0.110, 0.125, 0.164, 1.0
    };
    CGGradientRef gndGrad = CGGradientCreateWithColorComponents(colorSpace_, comps, loc, 3);
    CGContextDrawLinearGradient(ctx, gndGrad,
                                CGPointMake(0, 0),
                                CGPointMake(0, std::max(0.0, groundY)),
                                0);
    CGGradientRelease(gndGrad);

    // Perspective joints and parallel runway lights point toward the landing site.
    if (groundY > 0) {
        const double vanishingX = vp.worldToScreen(0,0).x;
        stroke(ctx,0x81b7da,0.7,0.14);
        for (int i=-32; i<=32; ++i) {
            const double x = vanishingX + 42*i;
            line(ctx,x,groundY,vanishingX + (x-vanishingX)*3,0);
        }
        for (int i=1; i<=9; ++i) {
            double y = groundY*(1-i*i*0.01);
            line(ctx,0,y,vp.width,y);
        }
        CGContextStrokePath(ctx);
        for (int i=-24; i<=24; ++i) {
            double x = vanishingX + 12*i*vp.scale;
            if(std::abs(i)<=3 || x < 0 || x > vp.width) continue;
            double y = groundY-2.6*vp.scale;
            fill(ctx,0xffebbc); dot(ctx,x,y,1.15);
            flare(ctx,colorSpace_,x,y,5,0xffbd63,0.5);
        }
    }
    // Concrete apron band near pad/tower
    CGPoint pL = vp.worldToScreen(-68.0, 0.0);
    CGPoint pR = vp.worldToScreen(68.0, 0.0);
    CGContextSetRGBFillColor(ctx, 0.30, 0.31, 0.33, 1.0);
    CGContextFillRect(ctx, CGRectMake(pL.x, groundY - 3.5 * vp.scale, pR.x - pL.x, 3.8 * vp.scale));

    // Ground horizon highlight line
    CGContextSetRGBStrokeColor(ctx, 0.55, 0.48, 0.42, 0.55);
    CGContextSetLineWidth(ctx, 1.5);
    CGContextMoveToPoint(ctx, 0, groundY);
    CGContextAddLineToPoint(ctx, vp.width, groundY);
    CGContextStrokePath(ctx);
}

void Renderer::drawLandingPad(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim) {
    CGPoint pL = vp.worldToScreen(-25.0, 0.0);
    CGPoint pR = vp.worldToScreen(25.0, 1.4);
    double w = pR.x - pL.x;
    double h = std::max(4.0, pR.y - pL.y);

    // Concrete pad slab
    CGContextSetRGBFillColor(ctx, 0.42, 0.43, 0.46, 1.0);
    CGContextFillRect(ctx, CGRectMake(pL.x, pL.y, w, h));

    // Painted SpaceX LZ-1 target stripes & center marker
    CGPoint center = vp.worldToScreen(0.0, 1.4);
    CGContextSetRGBFillColor(ctx, 0.94, 0.72, 0.16, 0.92);
    CGContextFillRect(ctx, CGRectMake(pL.x, pL.y + h - 2.0, w * 0.08, 2.5));
    CGContextFillRect(ctx, CGRectMake(pR.x - w * 0.08, pL.y + h - 2.0, w * 0.08, 2.5));
    CGContextSetRGBFillColor(ctx, 0.92, 0.95, 1.0, 0.95);
    CGContextFillRect(ctx, CGRectMake(center.x - 4.0 * vp.scale, pL.y + h - 2.2, 8.0 * vp.scale, 2.5));

    // Glowing green perimeter guide beacons
    double pulse = 0.55 + 0.45 * std::sin(sim.simTime() * 4.0);
    for (int s : {-1, 1}) {
        CGPoint bp = vp.worldToScreen(s * 24.0, 1.8);
        CGContextSetRGBFillColor(ctx, 0.15, 0.95, 0.45, pulse);
        CGContextFillEllipseInRect(ctx, CGRectMake(bp.x - 3.5, bp.y - 3.5, 7.0, 7.0));
    }

    drawText(ctx, "LZ-1", center.x, pL.y - 14.0, 11.0, true, 0.85, 0.90, 0.96, 0.85, 1);
}

void Renderer::drawDroneShip(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim) {
    const DroneShip& ship = sim.droneShip();
    CGPoint center = vp.worldToScreen(ship.x, ship.currentY + ship.deckHeight * 0.5);
    double w = ship.width * vp.scale;
    double h = ship.deckHeight * vp.scale;

    CGContextSaveGState(ctx);
    CGContextTranslateCTM(ctx, center.x, center.y);
    CGContextRotateCTM(ctx, -ship.rollAngle);

    // The hull below deck reaches into the water and catches the sunset reflection.
    fill(ctx,0x0b1524);
    CGContextFillRect(ctx,CGRectMake(-w*0.48,-h*1.35,w*0.96,h));
    stroke(ctx,0xffbb7d,0.65,0.72);
    line(ctx,-w*0.48,-h*0.72,w*0.48,-h*0.72); CGContextStrokePath(ctx);
    fill(ctx,0xb9defa,0.36);
    for(int i=0;i<23;++i) {
        double x=w*((i+0.5)/23.0-0.50);
        double y=-h*(0.98+0.11*std::cos(i+sim.simTime()*2.5));
        CGContextFillEllipseInRect(ctx,CGRectMake(x,y,w*0.06,1.4));
    }
    // Dark steel barge hull
    CGContextSetRGBFillColor(ctx, 0.14, 0.16, 0.19, 1.0);
    CGContextFillRect(ctx, CGRectMake(-w * 0.5, -h * 0.5, w, h));

    // Deck surface
    CGContextSetRGBFillColor(ctx, 0.25, 0.27, 0.31, 1.0);
    CGContextFillRect(ctx, CGRectMake(-w * 0.5, h * 0.25, w, h * 0.3));

    // Iconic SpaceX yellow target bullseye stripe on deck
    CGContextSetRGBFillColor(ctx, 0.96, 0.76, 0.14, 0.95);
    CGContextFillRect(ctx, CGRectMake(-w * 0.24, h * 0.35, w * 0.48, std::max(2.0, h * 0.2)));
    CGContextSetRGBFillColor(ctx, 0.95, 0.96, 0.98, 0.95);
    CGContextFillRect(ctx, CGRectMake(-w * 0.06, h * 0.38, w * 0.12, std::max(2.5, h * 0.22)));

    // Equipment blast-shield containers on outer edges
    CGContextSetRGBFillColor(ctx, 0.72, 0.74, 0.78, 0.9);
    CGContextFillRect(ctx, CGRectMake(-w * 0.48, h * 0.5, w * 0.06, h * 0.45));
    CGContextFillRect(ctx, CGRectMake(w * 0.42, h * 0.5, w * 0.06, h * 0.45));

    for (int side : {-1,1}) {
        double x=side*w*0.458;
        stroke(ctx,0x171e28,1.5);
        line(ctx,x,h*0.75,x,h*1.55); CGContextStrokePath(ctx);
        fill(ctx,0xe2fff1); dot(ctx,x,h*1.55,1.65);
        flare(ctx,colorSpace_,x,h*1.55,7,0x6fffd0,0.8);
    }
    if (w >= 112.0) drawText(ctx, "OF COURSE I STILL LOVE YOU", 0, -h * 0.28, 1.8 * vp.scale,
                             true, 0.85, 0.88, 0.92, 0.85, 1);

    CGContextRestoreGState(ctx);
}

void Renderer::drawCatchGuidanceCorridor(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim) {
    if (sim.phase() != GamePhase::Flying) return;
    const ChopstickTower& t = sim.tower();
    bool aligned = sim.isWithinCatchEnvelope();
    double tolerance = sim.landingLimits().maxOffsetM;

    CGPoint bL = vp.worldToScreen(t.catchTargetX - tolerance, t.carriageY - 2.0);
    CGPoint bR = vp.worldToScreen(t.catchTargetX + tolerance, t.carriageY - 2.0);
    CGPoint tL = vp.worldToScreen(t.catchTargetX - tolerance, t.carriageY + 120.0);
    CGPoint tR = vp.worldToScreen(t.catchTargetX + tolerance, t.carriageY + 120.0);

    // Subtle translucent catch corridor beam
    CGFloat r = aligned ? 0.15 : 0.25;
    CGFloat g = aligned ? 0.96 : 0.82;
    CGFloat b = aligned ? 0.48 : 1.0;

    CGContextSaveGState(ctx);
    CGFloat dash[2] = {6.0, 6.0};
    CGContextSetLineDash(ctx, 0, dash, 2);
    CGContextSetRGBStrokeColor(ctx, r, g, b, aligned ? 0.65 : 0.28);
    CGContextSetLineWidth(ctx, aligned ? 2.0 : 1.2);

    CGContextMoveToPoint(ctx, bL.x, bL.y);
    CGContextAddLineToPoint(ctx, tL.x, tL.y);
    CGContextMoveToPoint(ctx, bR.x, bR.y);
    CGContextAddLineToPoint(ctx, tR.x, tR.y);
    CGContextStrokePath(ctx);

    // Horizontal catch rail target line
    CGContextSetLineDash(ctx, 0, nullptr, 0);
    CGPoint cL = vp.worldToScreen(t.catchTargetX - 7.5, t.carriageY);
    CGPoint cR = vp.worldToScreen(t.catchTargetX + 7.5, t.carriageY);
    CGContextSetRGBStrokeColor(ctx, r, g, b, aligned ? 0.90 : 0.42);
    CGContextSetLineWidth(ctx, 1.8);
    CGContextMoveToPoint(ctx, cL.x, cL.y);
    CGContextAddLineToPoint(ctx, cR.x, cR.y);
    CGContextStrokePath(ctx);

    CGContextRestoreGState(ctx);
}

void Renderer::drawMechazillaBack(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim) {
    const ChopstickTower& t = sim.tower();
    double s = vp.scale;

    // 1. Orbital Launch Mount (OLM) concrete/steel launch table at x = 0, height = 24m
    {
        CGPoint olmBL = vp.worldToScreen(t.catchTargetX - t.olmWidth * 0.5, 0.0);
        CGPoint olmTR = vp.worldToScreen(t.catchTargetX + t.olmWidth * 0.5, t.olmHeight);
        double ow = olmTR.x - olmBL.x;
        double oh = olmTR.y - olmBL.y;

        // Heavy angled steel legs of the OLM
        CGContextSetRGBFillColor(ctx, 0.20, 0.22, 0.25, 1.0);
        double legW = ow * 0.16;
        CGContextFillRect(ctx, CGRectMake(olmBL.x + ow * 0.05, olmBL.y, legW, oh * 0.85));
        CGContextFillRect(ctx, CGRectMake(olmTR.x - ow * 0.05 - legW, olmBL.y, legW, oh * 0.85));
        CGContextFillRect(ctx, CGRectMake(olmBL.x + ow * 0.42, olmBL.y, legW * 0.9, oh * 0.82));

        // Dark flame deflector arch beneath OLM
        CGContextSetRGBFillColor(ctx, 0.09, 0.10, 0.12, 0.85);
        CGContextFillRect(ctx, CGRectMake(olmBL.x + ow * 0.22, olmBL.y, ow * 0.56, oh * 0.55));

        // Massive OLM launch ring deck on top
        CGContextSetRGBFillColor(ctx, 0.34, 0.36, 0.40, 1.0);
        CGContextFillRect(ctx, CGRectMake(olmBL.x - ow * 0.06, olmTR.y - oh * 0.22, ow * 1.12, oh * 0.24));
        CGContextSetRGBFillColor(ctx, 0.88, 0.65, 0.20, 0.85);
        CGContextFillRect(ctx, CGRectMake(olmBL.x - ow * 0.06, olmTR.y - 2.0, ow * 1.12, 2.2));

        // Water deluge mist plume shooting out from OLM steel plate when Raptors fire close!
        if (t.waterDelugeIntensity > 0.03) {
            CGPoint delugePos = vp.worldToScreen(t.catchTargetX, t.olmHeight * 0.45);
            double rad = (14.0 + 26.0 * t.waterDelugeIntensity) * s;
            CGFloat dLoc[2] = {0.0, 1.0};
            CGFloat dComps[8] = {
                0.96, 0.94, 0.92, 0.42 * t.waterDelugeIntensity,
                0.92, 0.88, 0.84, 0.0
            };
            CGGradientRef dGrad = CGGradientCreateWithColorComponents(colorSpace_, dComps, dLoc, 2);
            CGContextDrawRadialGradient(ctx, dGrad, delugePos, 0, delugePos, rad, 0);
            CGGradientRelease(dGrad);
        }
    }

    // 2. Mechazilla 146 m Steel Truss Lattice Tower ("Stage 0")
    if (towerImage_) {
        const CGPoint base = vp.worldToScreen(t.towerCenterX,0);
        // The central 33% of the transparent plate spans the actual lattice width.
        const double tw = t.towerWidth * s / 0.33;
        const double th = (t.towerHeight + 13.0) * s;
        CGContextDrawImage(ctx,CGRectMake(base.x-tw*0.5,base.y,tw,th),towerImage_);
        const double intensity = 0.5+0.45*std::sin(t.beaconPhase*4.2);
        flare(ctx,colorSpace_,base.x,base.y+th*0.993,7.5+s,0xff4b13,intensity);
        fill(ctx,0xff7443,0.45 + intensity*0.55);
        dot(ctx,base.x,base.y+th*0.993,1.5);
    } else {
        double txL = t.towerCenterX - t.towerWidth * 0.5;
        double txR = t.towerCenterX + t.towerWidth * 0.5;
        CGPoint baseL = vp.worldToScreen(txL, 0.0);
        CGPoint topR = vp.worldToScreen(txR, t.towerHeight);
        double tw = topR.x - baseL.x;
        double th = topR.y - baseL.y;

        // Subtle dark core shadow inside lattice
        CGContextSetRGBFillColor(ctx, 0.10, 0.11, 0.14, 0.52);
        CGContextFillRect(ctx, CGRectMake(baseL.x, baseL.y, tw, th));

        // Horizontal bays & X-bracing steel truss segments (9 segments like real OLIT!)
        int segments = 12;
        double segH = t.towerHeight / segments;
        CGContextSetRGBStrokeColor(ctx, 0.34, 0.37, 0.42, 0.95);
        CGContextSetLineWidth(ctx, std::max(1.2, 0.55 * s));

        for (int i = 0; i < segments; ++i) {
            double y0 = i * segH;
            double y1 = (i + 1) * segH;
            CGPoint p00 = vp.worldToScreen(txL, y0);
            CGPoint p10 = vp.worldToScreen(txR, y0);
            CGPoint p01 = vp.worldToScreen(txL, y1);
            CGPoint p11 = vp.worldToScreen(txR, y1);

            CGContextMoveToPoint(ctx, p00.x, p00.y);
            CGContextAddLineToPoint(ctx, p11.x, p11.y);
            CGContextMoveToPoint(ctx, p10.x, p10.y);
            CGContextAddLineToPoint(ctx, p01.x, p01.y);
            CGContextMoveToPoint(ctx, p01.x, p01.y);
            CGContextAddLineToPoint(ctx, p11.x, p11.y);
        }
        CGContextStrokePath(ctx);

        // Main vertical heavy steel columns + carriage guide rail on right face
        CGContextSetRGBStrokeColor(ctx, 0.48, 0.51, 0.56, 1.0);
        CGContextSetLineWidth(ctx, std::max(2.2, 1.15 * s));
        CGPoint topL = vp.worldToScreen(txL, t.towerHeight);
        CGPoint baseR = vp.worldToScreen(txR, 0.0);
        CGContextMoveToPoint(ctx, baseL.x, baseL.y);
        CGContextAddLineToPoint(ctx, topL.x, topL.y);
        CGContextMoveToPoint(ctx, baseR.x, baseR.y);
        CGContextAddLineToPoint(ctx, topR.x, topR.y);
        CGContextStrokePath(ctx);

        // Center column & pulley cables
        CGPoint baseM = vp.worldToScreen(t.towerCenterX, 0.0);
        CGPoint topM = vp.worldToScreen(t.towerCenterX, t.towerHeight);
        CGContextSetRGBStrokeColor(ctx, 0.28, 0.30, 0.35, 0.9);
        CGContextSetLineWidth(ctx, std::max(1.2, 0.55 * s));
        CGContextMoveToPoint(ctx, baseM.x, baseM.y);
        CGContextAddLineToPoint(ctx, topM.x, topM.y);
        CGContextStrokePath(ctx);

        // Top lightning rod mast + blinking red aviation beacon
        CGPoint mastTop = vp.worldToScreen(t.towerCenterX, t.towerHeight + 13.0);
        CGContextSetRGBStrokeColor(ctx, 0.62, 0.65, 0.70, 1.0);
        CGContextSetLineWidth(ctx, std::max(1.4, 0.45 * s));
        CGContextMoveToPoint(ctx, topM.x, topM.y);
        CGContextAddLineToPoint(ctx, mastTop.x, mastTop.y);
        CGContextStrokePath(ctx);

        double blink = (std::sin(t.beaconPhase * 4.2) > 0.15) ? 1.0 : 0.25;
        CGContextSetRGBFillColor(ctx, 1.0, 0.18, 0.14, blink);
        CGContextFillEllipseInRect(ctx, CGRectMake(mastTop.x - 3.5, mastTop.y - 3.5, 7.0, 7.0));
        if (blink > 0.5) {
            CGContextSetRGBFillColor(ctx, 1.0, 0.22, 0.15, 0.28);
            CGContextFillEllipseInRect(ctx, CGRectMake(mastTop.x - 10.0, mastTop.y - 10.0, 20.0, 20.0));
        }
    }

    // 3. BACK CHOPSTICK ARM (rendered behind the rocket for true 2.5D depth!)
    {
        double railY = t.carriageY - t.catchRailCompression;
        // Perspective shift: when arms are wide open (closure=0), back arm sits visibly higher/further back
        double perspOffset = lerp(4.8, 1.4, t.armClosure);
        double armStartX = t.towerCenterX + t.towerWidth * 0.45;
        double armEndX = t.catchTargetX + 10.5;

        CGPoint pStart = vp.worldToScreen(armStartX, railY + perspOffset);
        CGPoint pEnd = vp.worldToScreen(armEndX, railY + perspOffset * 0.55);
        double armThickness = std::max(4.5, 3.6 * s);

        CGContextSaveGState(ctx);
        // Dark steel back arm girder
        CGContextSetRGBStrokeColor(ctx, 0.22, 0.25, 0.30, 0.96);
        CGContextSetLineWidth(ctx, armThickness);
        CGContextSetLineCap(ctx, kCGLineCapButt);
        CGContextMoveToPoint(ctx, pStart.x, pStart.y);
        CGContextAddLineToPoint(ctx, pEnd.x, pEnd.y);
        CGContextStrokePath(ctx);

        // Inner dark amber catch cushion rail along back arm
        CGContextSetRGBStrokeColor(ctx, 0.65, 0.46, 0.16, 0.85);
        CGContextSetLineWidth(ctx, std::max(1.8, 0.95 * s));
        CGContextMoveToPoint(ctx, pStart.x + 8.0 * s, pStart.y - armThickness * 0.32);
        CGContextAddLineToPoint(ctx, pEnd.x - 2.0 * s, pEnd.y - armThickness * 0.32);
        CGContextStrokePath(ctx);
        CGContextRestoreGState(ctx);
    }
}

void Renderer::drawMechazillaFront(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim) {
    const ChopstickTower& t = sim.tower();
    double s = vp.scale;
    double railY = t.carriageY - t.catchRailCompression;

    // 1. Sliding Carriage Collar wrapping around the tower spine
    {
        CGPoint cBL = vp.worldToScreen(t.towerCenterX - t.towerWidth * 0.64, railY - 7.5);
        CGPoint cTR = vp.worldToScreen(t.towerCenterX + t.towerWidth * 0.68, railY + 7.5);
        CGContextSetRGBFillColor(ctx, 0.26, 0.29, 0.34, 1.0);
        CGContextFillRect(ctx, CGRectMake(cBL.x, cBL.y, cTR.x - cBL.x, cTR.y - cBL.y));
        CGContextSetRGBStrokeColor(ctx, 0.56, 0.60, 0.66, 0.9);
        CGContextSetLineWidth(ctx, 1.6);
        CGContextStrokeRect(ctx, CGRectMake(cBL.x, cBL.y, cTR.x - cBL.x, cTR.y - cBL.y));

        CGContextSaveGState(ctx);
        CGContextClipToRect(ctx,CGRectMake(cBL.x,cBL.y,cTR.x-cBL.x,cTR.y-cBL.y));
        gradient(ctx,colorSpace_,cBL.x,0,cTR.x,0,0x101c30,0x43414a);
        for(int i=0;i<=3;++i) {
            stroke(ctx,0x969fac,0.28*s,0.6);
            double y=lerp(cBL.y,cTR.y,(i+0.5)/4);
            line(ctx,cBL.x,y,cTR.x,y);
            CGContextStrokePath(ctx);
        }
        for(int side=0;side<2;++side) {
            double x=lerp(cBL.x,cTR.x,side?0.66:0.28);
            for(int i=0;i<2;++i) {
                double y=lerp(cBL.y,cTR.y,i?0.76:0.25);
                fill(ctx,0x090e17); dot(ctx,x,y,s*1.74);
                fill(ctx,0x8e7765); dot(ctx,x,y,s*1.22);
                fill(ctx,0x151e2c); dot(ctx,x,y,s*0.67);
            }
        }
        CGContextRestoreGState(ctx);
        // Hydraulic cable reels & cross braces on carriage
        CGContextSetRGBFillColor(ctx, 0.88, 0.64, 0.18, 0.9);
        CGContextFillRect(ctx, CGRectMake(cTR.x - 3.5, cBL.y + 3.0, 3.5, (cTR.y - cBL.y) - 6.0));
    }

    // 2. FRONT CHOPSTICK ARM (drawn IN FRONT of the Super Heavy booster!)
    {
        double perspOffset = lerp(-4.5, -1.1, t.armClosure);
        double armStartX = t.towerCenterX + t.towerWidth * 0.45;
        double armEndX = t.catchTargetX + 11.2;

        CGPoint pStart = vp.worldToScreen(armStartX, railY + perspOffset * 0.65);
        CGPoint pEnd = vp.worldToScreen(armEndX, railY + perspOffset * 0.35);
        double armH = std::max(5.5, 4.2 * s);

        // Diagonal support strut from lower carriage up to front arm
        CGPoint strutBase = vp.worldToScreen(armStartX, railY - 7.2);
        CGPoint strutMid = vp.worldToScreen(armStartX + 9.5, railY + perspOffset * 0.52);
        CGContextSetRGBStrokeColor(ctx, 0.38, 0.42, 0.48, 0.96);
        CGContextSetLineWidth(ctx, std::max(2.2, 1.4 * s));
        CGContextMoveToPoint(ctx, strutBase.x, strutBase.y);
        CGContextAddLineToPoint(ctx, strutMid.x, strutMid.y);
        CGContextStrokePath(ctx);

        // Main steel front chopstick beam
        CGContextSetRGBStrokeColor(ctx, 0.44, 0.48, 0.54, 1.0);
        CGContextSetLineWidth(ctx, armH);
        CGContextSetLineCap(ctx, kCGLineCapButt);
        CGContextMoveToPoint(ctx, pStart.x, pStart.y);
        CGContextAddLineToPoint(ctx, pEnd.x, pEnd.y);
        CGContextStrokePath(ctx);

        // Specular top bevel highlight on front chopstick arm
        CGContextSetRGBStrokeColor(ctx, 0.72, 0.76, 0.82, 0.85);
        CGContextSetLineWidth(ctx, std::max(1.2, 0.65 * s));
        CGContextMoveToPoint(ctx, pStart.x, pStart.y + armH * 0.42);
        CGContextAddLineToPoint(ctx, pEnd.x, pEnd.y + armH * 0.42);
        CGContextStrokePath(ctx);

        // Shock-absorbing yellow/orange CATCH RAIL on top inner track (where catch pins hook!)
        CGPoint railA = vp.worldToScreen(t.catchTargetX - 6.5, railY + perspOffset * 0.42);
        CGPoint railB = vp.worldToScreen(t.catchTargetX + 7.5, railY + perspOffset * 0.37);
        CGContextSetRGBStrokeColor(ctx, 0.98, 0.72, 0.16, 0.98);
        CGContextSetLineWidth(ctx, std::max(2.4, 1.45 * s));
        CGContextMoveToPoint(ctx, railA.x, railA.y + armH * 0.25);
        CGContextAddLineToPoint(ctx, railB.x, railB.y + armH * 0.25);
        CGContextStrokePath(ctx);

        // Welded diagonal truss, reflected sunlight and a line of work lamps.
        stroke(ctx,0x091423,std::max(0.7,armH*0.17),0.9);
        for (int i=0; i<9; ++i) {
            const double ax = lerp(pStart.x,pEnd.x,i/9.0);
            const double ay = lerp(pStart.y,pEnd.y,i/9.0);
            const double bx = lerp(pStart.x,pEnd.x,(i+1)/9.0);
            const double by = lerp(pStart.y,pEnd.y,(i+1)/9.0);
            const double dy = armH * (i%2 ? 0.28 : -0.28);
            line(ctx,ax,ay+dy,bx,by-dy);
        }
        CGContextStrokePath(ctx);
        for (int i=1; i<5; ++i) {
            double x=lerp(pStart.x,pEnd.x,i/5.0);
            double y=lerp(pStart.y,pEnd.y,i/5.0)-armH*0.32;
            fill(ctx,0xffdaa1); dot(ctx,x,y,std::max(0.75,0.31*s));
            flare(ctx,colorSpace_,x,y,1.25*s,0xffad44,0.78);
        }
        // Hydraulic bumper tip & live status LED (green when caught/aligned, amber when tracking)
        bool locked = (t.state == ChopstickState::CaughtLocked);
        bool ready = sim.isWithinCatchEnvelope() || locked;
        CGFloat lr = ready ? 0.15 : 1.0;
        CGFloat lg = ready ? 0.98 : 0.72;
        CGFloat lb = ready ? 0.48 : 0.15;
        CGContextSetRGBFillColor(ctx, lr, lg, lb, 1.0);
        CGContextFillEllipseInRect(ctx, CGRectMake(pEnd.x - 3.5, pEnd.y - 3.5, 7.0, 7.0));
        CGContextSetRGBFillColor(ctx, lr, lg, lb, 0.30);
        CGContextFillEllipseInRect(ctx, CGRectMake(pEnd.x - 9.0, pEnd.y - 9.0, 18.0, 18.0));
    }
}

void Renderer::drawRocketPlume(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim, const RocketState& r) {
    if (r.currentThrust <= 1.0 || r.activeEngines <= 0) return;
    const bool heavy = sim.spec().type == VehicleType::SuperHeavy;
    const bool high = r.activeEngines > sim.spec().hoverEngines;
    const double throttle = r.actualThrottle, t = sim.simTime();
    const double shimmer = 0.96 + 0.05 * std::sin(t * 28.0) + 0.04 * std::cos(t * 47.0);
    const double length = (heavy ? (high ? 68 : 39) : (high ? 44 : 25)) *
                          (0.42 + 0.70 * throttle) * shimmer * vp.scale;
    const double width = (heavy ? (high ? 7.4 : 3.5) : (high ? 3.4 : 1.15)) * vp.scale;
    const auto origin = vp.worldToScreen(r.nozzleWorldPos());
    const Ink exhaust = heavy ? 0x4ccaff : 0xff8f19;
    const Ink rim = heavy ? 0x5362fd : 0xff4f0a;
    const Ink core = r.ignitionFlash > 0.22 ? 0x9dffb4 : heavy ? 0xe6fcff : 0xffefd1;
    CGContextSaveGState(ctx);
    CGContextTranslateCTM(ctx,origin.x,origin.y);
    CGContextRotateCTM(ctx,-r.angle-r.gimbalAngle);
    CGContextTranslateCTM(ctx,0,-vp.scale*(heavy?2.1:1.62));

    // Project the firing bells into separate jets which merge downstream.
    CGContextSetBlendMode(ctx,kCGBlendModeScreen);
    flare(ctx,colorSpace_,0,-length*0.16,length*0.65,exhaust,0.45*throttle);
    for (int pass=0; pass<2; ++pass) {
        const double half = width*(pass ? 0.61 : 1.22);
        CGContextSaveGState(ctx);
        CGContextMoveToPoint(ctx,-0.45*width,0);
        CGContextAddCurveToPoint(ctx,-half,-0.18*length, -half,-0.64*length,0,-length);
        CGContextAddCurveToPoint(ctx,half,-0.64*length,half,-0.18*length,0.45*width,0);
        CGContextClosePath(ctx);
        CGContextClip(ctx);
        gradient(ctx,colorSpace_,0,0,0,-length,pass ? exhaust : rim,rim,pass ? 0.94 : 0.52,0);
        CGContextRestoreGState(ctx);
    }

    const int count = heavy ? (high ? 7 : 3) : (high ? 3 : 1);
    const double jetW=width/count;
    for(int i=0;i<count;++i) {
        const double x = jetW*(i-0.5*(count-1));
        const double jetLen = length*(0.69+0.11*std::sin(t*36+i*2.8)-std::abs(x/width)*0.36);
        CGContextSaveGState(ctx);
        CGContextMoveToPoint(ctx,x-0.39*jetW,0);
        CGContextAddQuadCurveToPoint(ctx,x-jetW*0.59,-jetLen*0.34,x*0.68,-jetLen);
        CGContextAddQuadCurveToPoint(ctx,x+jetW*0.59,-jetLen*0.34,x+0.39*jetW,0);
        CGContextClip(ctx);
        gradient(ctx,colorSpace_,0,0,0,-jetLen,core,exhaust,1.0,0.12);
        CGContextRestoreGState(ctx);
        flare(ctx,colorSpace_,x,0,jetW*1.3,core,0.90);
    }

    // Shock cells, luminous in the core, diminish with pressure and distance.
    for (int i=0;i<6;++i) {
        double f = 0.13 + i*0.122;
        double d = width*(0.39-0.33*f);
        double y = -length*f;
        fill(ctx,core,(1-f)*0.75);
        CGContextMoveToPoint(ctx,0,y+length*0.057);
        CGContextAddLineToPoint(ctx,d,y);
        CGContextAddLineToPoint(ctx,0,y-length*0.072);
        CGContextAddLineToPoint(ctx,-d,y);
        CGContextFillPath(ctx);
    }
    CGContextRestoreGState(ctx);
}

namespace {

// Draw in vehicle-local metres. Curved welds, the service raceway, alternating panel
// finish and warm rim light stay attached to the cylinder as it steers or pitches.
void fuselage(CGContextRef ctx,CGColorSpaceRef cs,double d,double h,bool steel,double scale) {
    const double r=d*0.5;
    CGContextSaveGState(ctx);
    CGContextClipToRect(ctx, CGRectMake(-r,0,d,h));
    const CGFloat stops[] = {0,0.05,0.13,0.22,0.32,0.50,0.68,0.80,0.90,0.95,1.0};
    const Ink stainless[] = {0x111d2e,0x8abbde,0x547499,0x263951,0x496182,0xccdeef,
                             0x91a4bf,0x485262,0xa58372,0xffd298,0x73381d};
    const Ink painted[] = {0x35415c,0x7392ad,0x7695ae,0xa3b9cf,0xd3dfe9,0xf9fbff,
                           0xe9ddcf,0xceaa8e,0xb88566,0xffdb9c,0x654a44};
    CGFloat components[44];
    for (int i=0;i<11;++i) {
        Ink color=steel ? stainless[i] : painted[i];
        components[i*4]=red(color); components[i*4+1]=green(color);
        components[i*4+2]=blue(color); components[i*4+3]=1;
    }
    auto metal = CGGradientCreateWithColorComponents(cs,components,stops,11);
    CGContextDrawLinearGradient(ctx,metal,CGPointMake(-r,0),CGPointMake(r,0),0);
    CGGradientRelease(metal);

    double bandH = h / (steel ? 28.0 : 13.0);
    if (d*scale > 5.0) {
        for(int i=1; i<(steel?28:13); ++i) {
            const double y=i*bandH;
            fill(ctx,(i%3==0 ? 0xf5fcff : 0x25344e),0.053+0.035*std::sin(i*2.31));
            CGContextFillRect(ctx,CGRectMake(-r,y,d,bandH));
            for (int pass=0;pass<2;++pass) {
                const double a=y+0.085*pass;
                stroke(ctx,pass?0xdcecff:0x09182b,pass?0.045:0.095,steel?0.70:0.26);
                CGContextMoveToPoint(ctx,-r,a);
                CGContextAddQuadCurveToPoint(ctx,0,a-r*0.07,r,a);
                CGContextStrokePath(ctx);
            }
        }
    }
    gradient(ctx,cs,0,0,0,h*0.46,0x15111a,0x34231d,steel?0.72:0.81,0);
    if (d*scale >= 9.0) {
        for(int i=0;i<18;++i) {
            const double x=r*0.89*std::sin(i*2.137);
            stroke(ctx,0x241d1c,0.04+r*0.01,0.22);
            line(ctx,x,0,x, h*(0.04+0.085*(1+std::sin(i*3.18))));
        }
        CGContextStrokePath(ctx);
        const double pipeX=-r*0.52;
        stroke(ctx,0x0a1524,d*0.065,0.88);
        line(ctx,pipeX,h*0.13,pipeX,h*0.94); CGContextStrokePath(ctx);
        stroke(ctx,0x9cbbcb,d*0.016,0.92);
        line(ctx,pipeX+d*0.022,h*0.13,pipeX+d*0.022,h*0.94); CGContextStrokePath(ctx);
        for(int i=0;i<10;++i) {
            fill(ctx,0x192335);
            CGContextFillRect(ctx,CGRectMake(pipeX-d*0.056,h*(0.15+0.085*i),d*0.112,d*0.057));
            fill(ctx,0xffda9d);
            dot(ctx,pipeX+d*0.031,h*(0.15+0.085*i)+0.15,d*0.012);
        }
    }
    for(int side:{-1,1}) {
        const double x = side*r;
        fill(ctx,0x101a26,0.92);
        CGContextMoveToPoint(ctx,x,0);
        CGContextAddLineToPoint(ctx,x*0.72,0);
        CGContextAddLineToPoint(ctx,x*0.74,h*0.17);
        CGContextAddLineToPoint(ctx,x*0.95,h*0.34);
        CGContextAddLineToPoint(ctx,x,h*0.34);
        CGContextFillPath(ctx);
        stroke(ctx,side < 0 ? 0x92c6ef : 0xffc774,0.095,0.88);
        line(ctx,x*0.73,0,x*0.74,h*0.17); line(ctx,x*0.74,h*0.17,x*0.95,h*0.34);
        CGContextStrokePath(ctx);
    }
    CGContextRestoreGState(ctx);
    stroke(ctx,0x081422,std::max(0.18,0.72/scale),0.86);
    CGContextStrokeRect(ctx,CGRectMake(-r,0,d,h));
}

void drawGridFins(CGContextRef ctx, double d, double h, double length, const RocketState& state) {
    for (int side:{-1,1}) {
        CGContextSaveGState(ctx);
        CGContextTranslateCTM(ctx,side*d*0.48,h);
        CGContextScaleCTM(ctx,side,1);
        CGContextRotateCTM(ctx,0.31-side*state.gridFinDeflect*0.40);
        const double half=length*0.26;
        CGRect fin=CGRectMake(0,-half,length,half*2);
        fill(ctx,0x061322,0.89);
        CGContextFillRect(ctx,fin);
        stroke(ctx,side==-1?0x7898b8:0xd6aa80,0.11);
        CGContextStrokeRect(ctx,fin);
        stroke(ctx,0x657084,0.08);
        for(int k=1;k<=5;++k) {
            const double x=k*length/6.0;
            line(ctx,x,-half,x,half);
            line(ctx,x-length/6.0,-half,x,half);
        }
        line(ctx,0,0,length,0); CGContextStrokePath(ctx);
        if(state.gridFinHeat>0.02) {
            fill(ctx,0xff6021,state.gridFinHeat*0.74);
            CGContextFillRect(ctx,fin);
        }
        fill(ctx,0x122334);
        dot(ctx,0,0,half*0.59);
        fill(ctx,0x9cb0bf);
        dot(ctx,0,0,half*0.26);
        CGContextRestoreGState(ctx);
    }
}

void drawMotorBells(CGContextRef ctx,double d,int visible,const RocketState& state,bool heavy) {
    const double h=heavy?2.25:1.76;
    const double w=d/(visible+0.6);
    fill(ctx,0x0a1220,0.99);
    CGContextFillRect(ctx,CGRectMake(-d*0.5,0,d,h));
    for(int i=0;i<visible;++i) {
        const int index=i-visible/2;
        CGContextSaveGState(ctx);
        CGContextTranslateCTM(ctx,index*w,0);
        if (std::abs(index)<=(heavy?1:0)) CGContextRotateCTM(ctx,-state.gimbalAngle);
        fill(ctx,0x101a29);
        CGContextMoveToPoint(ctx,-w*0.26,0.2);
        CGContextAddLineToPoint(ctx,w*0.26,0.2);
        CGContextAddLineToPoint(ctx,w*0.5,-h);
        CGContextAddLineToPoint(ctx,-w*0.5,-h);
        CGContextFillPath(ctx);
        stroke(ctx,0x8592a3,0.115);
        line(ctx,w*0.24,0,w*0.46,-h); CGContextStrokePath(ctx);
        bool lit = state.currentThrust>1 && std::abs(index)<=state.activeEngines/2;
        fill(ctx,lit ? (heavy?0xc4f7ff:0xffe6a1):0x040911);
        CGContextFillEllipseInRect(ctx,CGRectMake(-w*0.47,-h-0.1,w*0.94,0.3));
        CGContextRestoreGState(ctx);
    }
}

} // namespace

void Renderer::drawSuperHeavy(CGContextRef ctx, const Viewport& vp, const RocketSpec& spec, const RocketState& r) {
    const auto origin = vp.worldToScreen(r.nozzleWorldPos());
    const double d=spec.diameter, h=spec.height;
    CGContextSaveGState(ctx);
    CGContextTranslateCTM(ctx,origin.x,origin.y);
    CGContextRotateCTM(ctx,-r.angle);
    CGContextScaleCTM(ctx,vp.scale,vp.scale);
    fuselage(ctx,colorSpace_,d,h,true,vp.scale);
    drawMotorBells(ctx,d,7,r,true);

    // Slotted crown and reinforced top rim.
    fill(ctx,0x081526,0.85);
    CGContextFillRect(ctx,CGRectMake(-d/2,h-3.3,d,3.1));
    for(int i=0;i<10;++i) {
        fill(ctx,0x758294);
        CGContextFillRect(ctx,CGRectMake(-d*0.47+i*d*0.10,h-3.1,0.16,2.8));
    }
    fill(ctx,0xf4c38a);
    CGContextFillRect(ctx,CGRectMake(-d/2,h-0.26,d,0.26));
    drawGridFins(ctx,d,spec.catchPinHeightFromBase+3.8,4.2,r);
    for(int side:{-1,1}) {
        const double x=side*d*0.5, y=spec.catchPinHeightFromBase;
        stroke(ctx,0x081527,1.56);
        line(ctx,x*0.83,y,x+side*1.86,y); CGContextStrokePath(ctx);
        stroke(ctx,0xffb844,0.85);
        line(ctx,x,y,x+side*1.72,y); CGContextStrokePath(ctx);
        if (vp.scale>2.1) {
            fill(ctx,0xffecb1);
            dot(ctx,x+side*1.56,y,0.33);
        }
    }
    CGContextRestoreGState(ctx);
}

void Renderer::drawFalcon9(CGContextRef ctx, const Viewport& vp, const RocketSpec& spec, const RocketState& r) {
    const auto origin=vp.worldToScreen(r.nozzleWorldPos());
    const double d=spec.diameter, h=spec.height;
    CGContextSaveGState(ctx);
    CGContextTranslateCTM(ctx,origin.x,origin.y);
    CGContextRotateCTM(ctx,-r.angle);
    CGContextScaleCTM(ctx,vp.scale,vp.scale);
    fuselage(ctx,colorSpace_,d,h,false,vp.scale);
    drawMotorBells(ctx,d,3,r,false);
    fill(ctx,0x071423,0.92);
    CGContextFillRect(ctx, CGRectMake(-d/2,h*0.84,d,h*0.16));
    stroke(ctx,0x758699,0.10);
    for(double y:{0.84,0.87,0.95,0.997}) line(ctx,-d/2,h*y,d/2,h*y);
    CGContextStrokePath(ctx);
    stroke(ctx,0xffce91,0.12);
    line(ctx,d/2,h*0.84,d/2,h); CGContextStrokePath(ctx);
    drawGridFins(ctx,d,h*0.88,2.0,r);

    // Each piston extends with its landing leg. At full deployment the rubber feet
    // sit on the same contact plane used by the simulation.
    const double hingeY=1.1;
    const double reach=spec.legWidth/2-d*0.52;
    const double drop=hingeY+spec.legSpanHeight-0.16;
    const double swing=r.legDeploy*std::atan2(reach,-drop);
    const double length=std::hypot(reach,drop);
    for(int side:{-1,1}) {
        double x=side*d*0.52;
        double tipX=x+side*std::sin(swing)*length;
        double tipY=hingeY+std::cos(swing)*length;
        CGContextSetLineCap(ctx,kCGLineCapRound);
        stroke(ctx,0x0b1220,0.65); line(ctx,x,hingeY,tipX,tipY); CGContextStrokePath(ctx);
        stroke(ctx,0xcfa677,0.10); line(ctx,x,hingeY+0.16,tipX,tipY+0.16); CGContextStrokePath(ctx);
        if (r.legDeploy>0.05) {
            const double midX=lerp(x,tipX,0.70), midY=lerp(hingeY,tipY,0.70);
            stroke(ctx,0x131e2c,0.46);
            line(ctx,x,9.2,midX,midY); CGContextStrokePath(ctx);
            stroke(ctx,0xe3e9ec,0.19);
            line(ctx,x,9.2,midX,midY); CGContextStrokePath(ctx);
            fill(ctx,0xf0a749); dot(ctx,midX,midY,0.27);
            fill(ctx,0x0c1420);
            CGContextFillRect(ctx,CGRectMake(tipX-0.74,tipY-0.16,1.48,0.32));
        }
    }
    CGContextRestoreGState(ctx);
}

void Renderer::drawParticles(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim, bool additivePass) {
    CGContextSaveGState(ctx);
    if (additivePass) {
        CGContextSetBlendMode(ctx, kCGBlendModePlusLighter);
    }

    for (const auto& p : sim.particles()) {
        if (p.additive != additivePass) continue;
        float t = clamp(static_cast<double>(p.age / std::max(0.001f, p.maxAge)), 0.0, 1.0);
        float sz = static_cast<float>(lerp(p.size, p.endSize, t) * vp.scale);
        float alpha = p.a * (1.0f - t) * (1.0f - t * 0.3f);
        if (alpha <= 0.01f || sz <= 0.4f) continue;

        CGPoint sp = vp.worldToScreen(p.pos);
        if (sp.x < -80 || sp.x > vp.width + 80 || sp.y < -80 || sp.y > vp.height + 80) continue;

        if (p.isDebris) {
            CGContextSaveGState(ctx);
            CGContextTranslateCTM(ctx, sp.x, sp.y);
            CGContextRotateCTM(ctx, p.angle);
            CGContextSetRGBFillColor(ctx, p.r, p.g, p.b, alpha);
            CGContextFillRect(ctx, CGRectMake(-sz * 0.6, -sz * 0.25, sz * 1.2, sz * 0.5));
            CGContextRestoreGState(ctx);
        } else {
            // Feather exhaust and vapor instead of drawing a row of opaque disks.
            if (additivePass && sim.phase()==GamePhase::Flying) alpha*=0.14f;
            for(int layer=0;layer<3;++layer) {
                CGContextSetRGBFillColor(ctx,p.r,p.g,p.b,alpha*(0.18+0.12*layer));
                dot(ctx,sp.x,sp.y,sz*(0.74-0.20*layer));
            }
        }
    }

    CGContextRestoreGState(ctx);
}

void Renderer::drawShockwaves(CGContextRef ctx, const Viewport& vp, const GameSimulation& sim) {
    CGContextSaveGState(ctx);
    CGContextSetBlendMode(ctx, kCGBlendModePlusLighter);
    for (const auto& sw : sim.shockwaves()) {
        CGPoint sp = vp.worldToScreen(sw.pos);
        double rad = sw.radius * vp.scale;
        CGContextSetRGBStrokeColor(ctx, 1.0, 0.86, 0.65, sw.alpha * 0.7);
        CGContextSetLineWidth(ctx, std::max(1.5, 4.5 * sw.alpha));
        CGContextStrokeEllipseInRect(ctx, CGRectMake(sp.x - rad, sp.y - rad, rad * 2.0, rad * 2.0));
    }
    CGContextRestoreGState(ctx);
}

void Renderer::drawCircularGauge(CGContextRef ctx, double cx, double cy, double radius,
                                 double value, double maxVal, const char* label, const char* unit,
                                 CGColorRef accentColor) {
    // Background ring (220 deg sweep)
    double startAng = 200.0 * kDegToRad;
    double endAng = -20.0 * kDegToRad;

    CGContextSaveGState(ctx);
    CGContextSetLineCap(ctx, kCGLineCapRound);
    CGContextSetRGBStrokeColor(ctx, 1.0, 1.0, 1.0, 0.14);
    CGContextSetLineWidth(ctx, 5.5);
    CGContextAddArc(ctx, cx, cy, radius, startAng, endAng, 1);
    CGContextStrokePath(ctx);

    // Active progress arc
    double frac = clamp(std::abs(value) / std::max(1.0, maxVal), 0.0, 1.0);
    double valAng = startAng - frac * (220.0 * kDegToRad);
    CGContextSetStrokeColorWithColor(ctx, accentColor);
    CGContextSetLineWidth(ctx, 5.5);
    CGContextAddArc(ctx, cx, cy, radius, startAng, valAng, 1);
    CGContextStrokePath(ctx);
    CGContextRestoreGState(ctx);

    drawText(ctx, fmt0(std::abs(value)), cx, cy - 3.0, 17.0, true, 0.96, 0.98, 1.0, 1.0, 1);
    drawText(ctx, unit, cx, cy - 16.0, 9.5, false, 0.62, 0.72, 0.84, 0.9, 1);
    drawText(ctx, label, cx, cy - radius - 8.0, 10.0, true, 0.76, 0.82, 0.90, 0.95, 1);
}

void Renderer::drawEngineClusterWidget(CGContextRef ctx, double cx, double cy, double radius,
                                       const GameSimulation& sim) {
    const RocketSpec& spec = sim.spec();
    const RocketState& r = sim.rocket();
    int active = r.activeEngines;

    // Subtle dark ring backdrop
    CGContextSetRGBFillColor(ctx, 0.05, 0.07, 0.11, 0.75);
    CGContextFillEllipseInRect(ctx, CGRectMake(cx - radius, cy - radius, radius * 2.0, radius * 2.0));
    CGContextSetRGBStrokeColor(ctx, 1.0, 1.0, 1.0, 0.16);
    CGContextSetLineWidth(ctx, 1.2);
    CGContextStrokeEllipseInRect(ctx, CGRectMake(cx - radius, cy - radius, radius * 2.0, radius * 2.0));

    auto drawNozzleDot = [&](double dx, double dy, double dotR, bool lit, bool isSuperHeavy) {
        if (lit) {
            if (isSuperHeavy) CGContextSetRGBFillColor(ctx, 0.36, 0.84, 1.0, 1.0);
            else CGContextSetRGBFillColor(ctx, 1.0, 0.65, 0.18, 1.0);
        } else {
            CGContextSetRGBFillColor(ctx, 0.24, 0.28, 0.35, 0.75);
        }
        CGContextFillEllipseInRect(ctx, CGRectMake(cx + dx - dotR, cy + dy - dotR, dotR * 2.0, dotR * 2.0));
    };

    if (spec.type == VehicleType::SuperHeavy) {
        // Exact 33-Raptor cluster: 20 outer, 10 middle, 3 center!
        for (int i = 0; i < 20; ++i) {
            double a = (i * 2.0 * kPi) / 20.0;
            drawNozzleDot(std::cos(a) * radius * 0.78, std::sin(a) * radius * 0.78, 2.7, false, true);
        }
        for (int i = 0; i < 10; ++i) {
            double a = (i * 2.0 * kPi) / 10.0;
            drawNozzleDot(std::cos(a) * radius * 0.48, std::sin(a) * radius * 0.48, 3.1, active >= 13, true);
        }
        for (int i = 0; i < 3; ++i) {
            double a = (i * 2.0 * kPi) / 3.0 + kPi * 0.5;
            drawNozzleDot(std::cos(a) * radius * 0.19, std::sin(a) * radius * 0.19, 3.5, active >= 3, true);
        }
        drawText(ctx, "RAPTOR " + std::to_string(active) + "/33", cx, cy - radius - 11.0,
                 9.5, true, 0.72, 0.86, 0.98, 0.95, 1);
    } else {
        // Exact 9-Merlin Octaweb: 8 outer + 1 center
        for (int i = 0; i < 8; ++i) {
            double a = (i * 2.0 * kPi) / 8.0;
            bool lit = (active >= 3) && (i == 0 || i == 4);
            drawNozzleDot(std::cos(a) * radius * 0.62, std::sin(a) * radius * 0.62, 4.2, lit, false);
        }
        drawNozzleDot(0, 0, 5.0, active >= 1, false);
        drawText(ctx, "MERLIN " + std::to_string(active) + "/9", cx, cy - radius - 11.0,
                 9.5, true, 1.0, 0.82, 0.55, 0.95, 1);
    }
}

// A live magnified view keeps the actual scale of the descent and the target intact.
// Anchor on the airframe midpoint, not the shifting center of mass.
void Renderer::drawTracker(CGContextRef ctx,double width,double height,const GameSimulation& sim,bool replay) {
    const auto& r = sim.rocket();
    const auto& spec=sim.spec();
    const double size=std::min(width/1240.0,height/755.0);
    const double w=202.0, h=359.0;
    const double fraction=spec.height/sim.camera().viewHeightMeters;
    if (fraction>=0.27 || sim.camera().mode==CameraMode::BoosterFollow) return;
    CGContextSaveGState(ctx);
    CGContextTranslateCTM(ctx,width-size*(w+26),height-size*(h+100));
    CGContextScaleCTM(ctx,size,size);
    CGRect frame=CGRectMake(0,0,w,h);
    fill(ctx,navy,0.82);
    fillRoundedRect(ctx,frame,14);
    stroke(ctx,mutedBlue,1,0.5);
    strokeRoundedRect(ctx,frame,14,1.1);
    stroke(ctx,cyan,0.8,0.13);
    for (int i=0;i<=8;++i) {
        double y=50+i*32;
        line(ctx,14,y,w-14,y);
    }
    for (int i=-2;i<=2;++i) line(ctx,w/2+32*i,43,w/2+32*i,h-46);
    CGContextStrokePath(ctx);
    for(int side : {-1,1}) {
        stroke(ctx,cyan,1,0.58);
        for(int i=0;i<25;++i) {
            const double y=58+i*10;
            const double x=side==1 ? w-14 : 14;
            line(ctx,x,y,x-side*(i%4 ? 4 : 9),y);
        }
        CGContextStrokePath(ctx);
    }
    fill(ctx,mint);
    dot(ctx,21,h-21,3.6);
    drawText(ctx,replay?"REPLAY":"LIVE",33,h-25,12.5,true,0.39,0.97,0.80,1);
    Viewport tracker;
    tracker.width=w;
    tracker.height=h;
    // Fit high pitch angles inside the inset without cropping the fuselage.
    tracker.scale=std::min(206/spec.height,168/(std::abs(std::sin(r.angle))*spec.height+2*spec.diameter));
    tracker.camCenter=r.localToWorld(0,spec.height*0.5);
    tracker.camCenter.y-=23/tracker.scale;
    const double zoom=tracker.scale*sim.camera().viewHeightMeters/height;
    drawText(ctx,fmt1(zoom)+"×",w-15,h-25,12,true,0.71,0.84,0.95,1,2);
    CGContextSaveGState(ctx);
    CGContextClipToRect(ctx,CGRectMake(9,44,w-18,h-84));
    drawRocketPlume(ctx,tracker,sim,r);
    if(spec.type==VehicleType::SuperHeavy) drawSuperHeavy(ctx,tracker,spec,r);
    else drawFalcon9(ctx,tracker,spec,r);
    CGContextRestoreGState(ctx);
    stroke(ctx,mutedBlue,1,0.27);
    line(ctx,14,43,w-14,43); CGContextStrokePath(ctx);
    drawText(ctx,spec.name,w*0.5,17,13.0,true,0.95,0.97,1,1,1);
    CGContextRestoreGState(ctx);
}

void Renderer::drawHUD(CGContextRef ctx, double width, double height, const GameSimulation& sim, bool replay) {
    const auto& r = sim.rocket();
    const auto& spec = sim.spec();
    const auto& mission = sim.mission();
    const auto limits = sim.landingLimits();
    const bool tower = sim.tower().enabled;
    const bool training = sim.isTraining();
    const bool flying = sim.phase()==GamePhase::Flying;
    const bool ship = mission.target==LandingTargetType::DroneShipOCISLY;
    const double scale=std::min(width/1200.0,height/710.0);
    CGContextSaveGState(ctx);
    CGContextScaleCTM(ctx,scale,scale);
    // A single design grid keeps dials, engine cluster, radar, and throttle separate
    // even at the smallest window size. Spare width is distributed between groups.
    const double w=width/scale,h=height/scale;
    auto text = [&](const std::string& word,double x,double y,double size,Ink c,int align=0,bool mono=true) {
        drawText(ctx,word,x,y,size,mono,red(c),green(c),blue(c),1,align);
    };
    auto rule = [&](double x,double y,double xx,double yy) {
        stroke(ctx,0x8eafd0,1,0.23);
        line(ctx,x,y,xx,yy); CGContextStrokePath(ctx);
    };
    gradient(ctx,colorSpace_,0,h,0,h-126,0x020919,0x040d22,0.82,0);
    // Mission header.
    const std::string subtitle = mission.title.substr(mission.title.find(": ")+2);
    fill(ctx,training?mint:amber);
    for (int i=0;i<3;++i) {
        double x=26+i*9;
        CGContextMoveToPoint(ctx,x,h-31);
        CGContextAddLineToPoint(ctx,x+6,h-31);
        CGContextAddLineToPoint(ctx,x+11,h-19);
        CGContextAddLineToPoint(ctx,x+5,h-19);
        CGContextFillPath(ctx);
    }
    text(training?"TRAINING  /  0.5×":"MISSION  0"+std::to_string(int(mission.id)+1)+"  /  04",
         64,h-30,13,training?mint:amber);
    text(training?"TOWER APPROACH":subtitle,27,h-61,21,ice);
    const int elapsed=int(sim.missionTime()*10+(flying?0.0:0.5));
    char clock[32];
    std::snprintf(clock,sizeof(clock),"T+ %02d:%02d.%d",elapsed/600,elapsed/10%60,elapsed%10);
    text(clock,w/2,h-39,16,ice,1);
    const std::string wind=std::string(sim.currentWind() < 0 ? "← " : "→ ")+fmt1(std::abs(sim.currentWind()))+" m/s";
    text("WIND "+wind+"    "+fmt1(r.gForce)+" G",w/2,h-62,12.5,mutedBlue,1);
    double rx = w-26;
    auto mode = [&](const char* key,const char* label,bool on,int keyWidth) {
        rx-=keyWidth;
        fill(ctx,on?0x124448:navy,0.85);
        CGRect box=CGRectMake(rx,h-59,keyWidth,36);
        fillRoundedRect(ctx,box,8);
        stroke(ctx,on?mint:mutedBlue,1,on?0.59:0.32);
        strokeRoundedRect(ctx,box,8,1);
        text(key,rx+12,h-46,13,on?mint:mutedBlue);
        rule(rx+32,h-51,rx+32,h-31);
        text(label,rx+42,h-46,13,on?mint:ice);
        rx-=9;
    };
    mode("P",sim.autopilotEnabled()?"AUTO":"MANUAL",sim.autopilotEnabled(),103);
    mode("H",sim.sasEnabled()?"SAS ON":"SAS OFF",sim.sasEnabled(),109);
    if (!tower) mode("L",r.legsCommanded?"LEGS DOWN":"LEGS UP",r.legsCommanded,123);

    const Vec2 point=tower?r.catchPinCenterWorld(spec):r.nozzleWorldPos();
    // Freeze the closest pass for missed arms, and actual contact for all other results.
    const auto& contact=sim.score();
    const auto& pass=contact.closestPass;
    const bool missed=contact.missedArms();
    const double dx=flying?point.x-sim.targetLandingX():missed?pass.dx:contact.impactDx;
    const double dy=point.y-sim.targetLandingY()-(tower?0:spec.legSpanHeight*r.legDeploy);
    const double vertical=flying?sim.relativeVelocity().y:missed?-pass.descentSpeed:-contact.impactVy;
    const double lateral=flying?sim.relativeVelocity().x:missed?pass.vx:contact.signedImpactVx;
    const double pitch=flying?r.angle*kRadToDeg:missed?pass.tiltDeg:contact.impactAngleDeg;
    const double spin=flying?r.omega*kRadToDeg:missed?pass.spinDeg:contact.impactSpinDeg;
    const bool centered=std::abs(dx)<=limits.maxOffsetM;
    const bool verticalOK=vertical>=-limits.maxDescentSpeed;
    const bool horizontalOK=std::abs(lateral)<=limits.maxHorizontalSpeed;
    const bool pitchOK=std::abs(pitch)<=limits.maxTiltDeg;
    const bool spinOK=limits.maxSpinDeg<=0 || std::abs(spin)<=limits.maxSpinDeg;
    const bool legsOK=tower || r.legDeploy>0.72;
    const auto& burn=sim.burnGuidance();
    const bool trimNeeded=vertical<-8 && r.throttle<0.32 && r.suicideBurnAlt>8 && dy<=r.suicideBurnAlt*1.25;
    const bool ready=verticalOK && horizontalOK && pitchOK && centered && spinOK && legsOK;
    const bool demo=sim.autopilotEnabled();
    if (flying) {
        const int throttle=int(std::round(100*r.throttle));
        auto lesson = [&](const std::string &action,const std::string &explanation,Ink accent) {
            fill(ctx,navy,0.87);
            fillRoundedRect(ctx,CGRectMake(26,h-176,298,80),12);
            fill(ctx,accent);
            fillRoundedRect(ctx,CGRectMake(26,h-160,4,48),2);
            text(action,45,h-128,16,accent);
            text(explanation,45,h-153,14,ice,0,false);
        };
        if (replay) {
            lesson("REPLAY  /  0.5×","Press V or Esc to return to your result.",amber);
        } else if (demo) {
            lesson("AUTOPILOT FLYING","Steer or change thrust to take over.",cyan);
        } else if (training && throttle!=35) {
            int delta=std::abs(35-throttle);
            lesson(std::string("TAP ")+(throttle<35?"W":"S")+"  × "+std::to_string(delta),
                   "Set thrust to 35%  ·  Now "+std::to_string(throttle)+"%",amber);
        } else if (training) {
            lesson("HOLD STEADY","Release the keys. Let the tower catch you.",mint);
        } else if (burn.cue==BurnCue::Release) {
            lesson("RELEASE SPACE","Return to your throttle setting now.",mint);
        } else if (burn.cue==BurnCue::Hold) {
            lesson("HOLD SPACE","Release in "+fmt1(burn.eta)+" s",amber);
        } else if (burn.cue==BurnCue::Press) {
            lesson("PRESS SPACE","Hold until the release cue.",warning);
        } else if (burn.cue==BurnCue::Prepare) {
            lesson("GET READY","Full burn in "+fmt1(burn.eta)+" s",amber);
        } else if (trimNeeded) {
            lesson("RAISE THROTTLE","Use W to reduce descent speed.",amber);
        } else if (!legsOK && dy<115) {
            lesson("DEPLOY LEGS","Press L before touching down.",amber);
        }
    }

    // Bottom instrument panel.
    gradient(ctx,colorSpace_,0,0,0,195,0x010714,0x010714,0.9,0);
    const double left=18,right=w-18;
    fill(ctx,0x051124,0.96);
    CGRect panel=CGRectMake(left,14,right-left,133);
    fillRoundedRect(ctx,panel,15);
    stroke(ctx,0x87bddc,1,0.37);
    strokeRoundedRect(ctx,panel,15,1);
    rule(36,47,w-36,47);
    const double cx=w*0.5;
    const double x0=left+0.178*(right-left), x1=left+0.39*(right-left);
    const double x2=left+0.65*(right-left),x3=left+0.766*(right-left);
    for(double x:{x0,x1,x2,x3}) rule(x,61,x,133);
    const double gaugeInterval=(x0-left)*0.5;

    CGColorRef speedCol=makeColor(colorSpace_,0.38,0.86,1.0,1.0);
    CGColorRef altCol=makeColor(colorSpace_,0.99,0.73,0.41,1.0);
    drawCircularGauge(ctx,left+0.55*gaugeInterval,96,31,std::hypot(vertical,lateral),145,"SPEED","m/s",speedCol);
    drawCircularGauge(ctx,left+1.46*gaugeInterval,96,31,std::max(0.0,r.altitudeBase),600,"ALTITUDE","m",altCol);
    CGColorRelease(speedCol);
    CGColorRelease(altCol);
    auto stat=[&](const char* label,double x,double y,const std::string& reading,bool ok) {
        text(label,x,y,11.5,mutedBlue);
        text(reading,x,y-19,15.5,ok?mint:warning);
    };
    stat(ship?"DECK VERT.":"VERTICAL",x0+20,125,fmt1(vertical)+" m/s",verticalOK);
    stat("DRIFT",x0+20,85,std::string(lateral>0.05?"→ ":lateral< -0.05?"← ":"")+fmt1(std::abs(lateral))+" m/s",horizontalOK);
    stat("PITCH",(x0+x1)*0.5+12,125,fmt1(pitch)+"°",pitchOK);
    stat("ROTATION",(x0+x1)*0.5+12,85,fmt1(spin)+"°/s",spinOK);

    const double center=(x1+x2)*0.5;
    const std::string target=tower?"TOWER":ship?"SHIP":"PAD";
    if (!flying) {
        const bool failure=sim.phase()==GamePhase::Crashed;
        text(missed?"CLOSEST TO ARMS  /  "+fmt1(pass.time)+" s":target+" OFFSET AT CONTACT",
             center,124,12,mutedBlue,1);
        text(offsetLabel(dx),center,89,23,centered?mint:amber,1);
        text(missed?"MISSED CATCH":failure?"SIGNAL LOST":"CONTACT CONFIRMED",center,61,12,failure?warning:mint,1);
    } else {
        text(target+" ALIGNMENT",center,124,12,ice,1);
        const double range=tower?45:60;
        const double half=(x2-x1)*0.5-29;
        const double perMeter=half/range;
        fill(ctx,0x23344a);
        fillRoundedRect(ctx,CGRectMake(center-half,101,half*2,10),5);
        const double safe=limits.maxOffsetM*perMeter;
        fill(ctx,0x1a756b);
        CGContextFillRect(ctx,CGRectMake(center-safe,101,2*safe,10));
        stroke(ctx,0xd7ffec,1.5);
        line(ctx,center,99,center,113); CGContextStrokePath(ctx);
        const double marker=center+clamp(dx,-range,range)*perMeter;
        fill(ctx,navy); dot(ctx,marker,106,7.5);
        fill(ctx,centered?mint:amber); dot(ctx,marker,106,5.5);
        text("ΔX "+fmt1(dx)+" m",center-12,82,13,centered?mint:amber,2);
        text("ΔY "+fmt1(dy)+" m",center+12,82,13,ice);
        std::string advice;
        if(!centered) advice=dx>0?"OFFSET RIGHT":"OFFSET LEFT";
        else if(!verticalOK) advice="REDUCE DESCENT RATE";
        else if(!horizontalOK) advice="REDUCE DRIFT";
        else if(!pitchOK || !spinOK) advice="STABILIZE ATTITUDE";
        else if(!legsOK) advice="EXTEND LEGS";
        else advice="APPROACH STABLE";
        text(advice,center,61,12,ready?mint:amber,1);
    }
    drawEngineClusterWidget(ctx,(x2+x3)*0.5,100,30.5,sim);

    const double barLeft=x3+21,barRight=right-21;
    auto drawBar=[&](const char* name,double y,double fraction,Ink color) {
        text(name,barLeft,y,12,mutedBlue);
        text(fmt0(fraction*100)+"%",barRight,y,14,ice,2);
        fill(ctx,0x213249);
        fillRoundedRect(ctx,CGRectMake(barLeft,y-19,barRight-barLeft,9),4);
        const double length=(barRight-barLeft)*clamp(fraction,0,1);
        if(length>0.5) {
            fill(ctx,color);
            fillRoundedRect(ctx,CGRectMake(barLeft,y-19,length,9),std::min(4.0,length/2));
        }
    };
    const double fuel=clamp(r.fuelMass/spec.initialFuelMass,0,1);
    drawBar("THROTTLE",121,r.actualThrottle,cyan);
    drawBar("PROPELLANT",81,fuel,fuel<0.2?warning:mint);
    if(replay) {
        text("V   Return to result            ESC   Stop replay",cx,26,13,amber,1);
    } else if(flying) {
        text("W/S   Throttle        A/D   Steer        SPACE   Burn        X   Cut        C   Camera        R   Retry        M   Sound        ESC   Menu",
             cx,26,12,mutedBlue,1);
    } else {
        text("R   Retry            N   "+std::string(training ? "First mission" : "Next mission")+"            1–4   Select mission            ESC   Menu",
             cx,26,13,ice,1);
    }
    CGContextRestoreGState(ctx);
}

void Renderer::drawTitle(CGContextRef ctx, double width, double height, const GameSimulation& sim,
                         bool muted, MenuAction hover) {
    const TitleLayout menu(width, height);
    const bool tower = sim.tower().enabled;
    const double t = sim.simTime();

    // Keep the flight world untouched. Only the title camera and this preview pose move.
    Viewport site;
    site.width = width;
    site.height = height;
    site.scale = menu.scale * (tower ? 3.88 : 5.4);
    site.camCenter = {-(tower ? 253 : 334) * menu.scale / site.scale, 0.37 * height / site.scale};
    drawSkyAndBackdrop(ctx, site, sim);
    // Pass a small point of light behind the hardware on a shallow orbital arc.
    CGContextSaveGState(ctx);
    CGContextConcatCTM(ctx, menu.transform);
    constexpr CGFloat cx = 490, cy = -210, radius = 967;
    const double angle = 1.27 + 0.17 * std::cos(t * 0.28 + 1.2);
    CGContextSetLineWidth(ctx, 1.1);
    CGContextSetRGBStrokeColor(ctx, 0.66, 0.91, 1.0, 0.28);
    CGContextAddArc(ctx, cx, cy, radius, 0, 1.83, false);
    CGContextStrokePath(ctx);
    CGContextTranslateCTM(ctx, cx + radius * std::cos(angle), cy + radius * std::sin(angle));
    CGContextRotateCTM(ctx, angle);
    for (double r : {10.0, 5.0, 2.5}) {
        CGContextSetRGBFillColor(ctx, 0.56, 0.92, 1.0, 4.5 / (r * r));
        CGContextFillEllipseInRect(ctx, CGRectMake(-r, -r, r * 2, r * 2));
    }
    CGContextRestoreGState(ctx);
    drawTerrainOrOcean(ctx, site, sim);
    if (tower) {
        drawMechazillaBack(ctx, site, sim);
        drawMechazillaFront(ctx, site, sim);
    } else if (sim.mission().target == LandingTargetType::DroneShipOCISLY) {
        drawDroneShip(ctx, site, sim);
    } else {
        drawLandingPad(ctx, site, sim);
    }

    // Fade the sunset into deep navy beneath the wordmark and controls.
    const CGFloat stops[] = {0, 0.39, 0.61, 1};
    const CGFloat shade[] = {
        0.013, 0.027, 0.068, 0.98, 0.014, 0.043, 0.090, 0.91,
        0.021, 0.073, 0.133, 0.15, 0.021, 0.073, 0.133, 0
    };
    CGGradientRef vignette = CGGradientCreateWithColorComponents(colorSpace_, shade, stops, 4);
    CGContextDrawLinearGradient(ctx, vignette, CGPointMake(menu.transform.tx, 0),
                                CGPointMake(menu.transform.tx + 1280 * menu.scale, 0),
                                kCGGradientDrawsBeforeStartLocation);
    CGGradientRelease(vignette);

    CGContextConcatCTM(ctx, menu.transform);
    Viewport vehicle;
    const RocketSpec& spec = sim.spec();
    vehicle.scale = (tower ? 369.0 : 402.0) / spec.height;
    vehicle.camCenter = {0, 0};
    RocketState preview = sim.rocket();
    preview.pos = {(tower ? 378.0 : 340.0) / vehicle.scale,
                   (-46 + 4 * std::sin(t * 0.8)) / vehicle.scale + preview.comFromBase};
    preview.angle = ((tower ? -3.6 : 2.2) + 0.5 * std::sin(t * 0.65)) * kDegToRad;
    preview.legDeploy = 1.0;
    preview.activeEngines = spec.hoverEngines;
    preview.actualThrottle = 0.72;
    preview.currentThrust = preview.activeEngines * preview.actualThrottle * spec.singleEngineThrust;
    drawRocketPlume(ctx, vehicle, sim, preview);
    if (tower) drawSuperHeavy(ctx, vehicle, spec, preview);
    else drawFalcon9(ctx, vehicle, spec, preview);

    // Use Core Text here too so screenshots match the window at every backing scale.
    auto headline = [&](NSString* text, double x, double y, CGFloat size, CGFloat tracking,
                        NSColor* color, bool italic = false) {
        NSDictionary* attrs = @{
            NSFontAttributeName: [NSFont systemFontOfSize:size weight:NSFontWeightBlack],
            NSForegroundColorAttributeName: color,
            NSKernAttributeName: @(tracking)
        };
        NSAttributedString* str = [[NSAttributedString alloc] initWithString:text attributes:attrs];
        CTLineRef line = CTLineCreateWithAttributedString((__bridge CFAttributedStringRef)str);
        CGContextSaveGState(ctx);
        CGContextTranslateCTM(ctx, x, y);
        CGContextSetTextMatrix(ctx, CGAffineTransformMake(1, 0, italic ? 0.135 : 0, 1, 0, 0));
        CGContextSetTextPosition(ctx, 0, 0);
        CTLineDraw(line, ctx);
        CGContextRestoreGState(ctx);
        CFRelease(line);
    };
    NSColor* ice = [NSColor colorWithDeviceRed:0.95 green:0.98 blue:1 alpha:1];
    NSColor* cyan = [NSColor colorWithDeviceRed:0.27 green:0.87 blue:1 alpha:1];
    NSColor* dark = [NSColor colorWithDeviceRed:0.02 green:0.10 blue:0.14 alpha:1];

    headline(@"ORBITAL", 88, 610, 112, -3.0, ice, true);
    headline(@"CATCH", 88, 496, 136, -3.5, cyan, true);
    CGContextSetRGBFillColor(ctx, 1.0, 0.60, 0.26, 1.0);
    for (int i = 0; i < 3; ++i) {
        CGFloat x = 96 + 13 * i;
        CGContextMoveToPoint(ctx, x, 445);
        CGContextAddLineToPoint(ctx, x + 6, 445);
        CGContextAddLineToPoint(ctx, x + 13, 461);
        CGContextAddLineToPoint(ctx, x + 7, 461);
        CGContextFillPath(ctx);
    }
    headline(@"BOOSTER LANDER", 152, 445, 21, 6.0, ice);

    // Mission browsing stays in the title phase until Play or Watch is selected.
    const MissionConfig& mission = sim.mission();
    const int number = static_cast<int>(mission.id) + 1;
    const size_t split = mission.title.find(": ");
    const std::string title = split == std::string::npos ? mission.title : mission.title.substr(split + 2);
    drawText(ctx, "MISSION  0" + std::to_string(number) + " / 04", 96, 378, 14.0, true,
             1.0, 0.68, 0.39, 1.0);
    headline([NSString stringWithUTF8String:title.c_str()], 95, 316, 26, 0.1, ice);
    const auto& best=records(mission.id);
    const auto value=[](int score) { return score>0 ? std::to_string(score) : std::string("—"); };
    drawText(ctx,"MANUAL BEST "+value(best.manual),388,378,12,true,0.36,0.96,0.84,1,2);
    drawText(ctx,"AUTO BEST "+value(best.assisted),544,378,12,true,0.60,0.84,1.0,1,2);
    if (best.previousManual || best.previousAssisted)
        drawText(ctx,"1.4   MANUAL "+value(best.previousManual)+"   AUTO "+value(best.previousAssisted),
                 96,357,11,true,0.60,0.74,0.84,1,0);
    drawText(ctx, mission.subtitle, 96, 283, 16.0, false, 0.77, 0.86, 0.93, 1.0);

    for (MenuAction action : TitleLayout::buttons) {
        const CGRect box = menu.localBounds(action);
        const CGFloat x = box.origin.x;
        const CGFloat y = CGRectGetMidY(box);
        bool focused = hover == action;
        if (action == MenuAction::Play) {
            CGContextSetRGBFillColor(ctx, focused ? 0.62 : 0.30, 0.97, 0.82, 1.0);
            fillRoundedRect(ctx, box, 12);
            CGContextSetRGBFillColor(ctx, 0.02, 0.10, 0.14, 1.0);
            CGContextMoveToPoint(ctx, x + 26, y - 10);
            CGContextAddLineToPoint(ctx, x + 43, y);
            CGContextAddLineToPoint(ctx, x + 26, y + 10);
            CGContextFillPath(ctx);
            headline(@"PLAY", x + 63, y - 8, 23, 1.8, dark);
            drawText(ctx, "SPACE / ENTER", CGRectGetMaxX(box) - 25, y - 5, 14, true,
                     0.03, 0.23, 0.24, 1.0, 2);
            continue;
        }

        CGContextSetRGBFillColor(ctx, 0.09, 0.22, 0.32, focused ? 1.0 : 0.40);
        fillRoundedRect(ctx, box, 10);
        CGContextSetRGBStrokeColor(ctx, 0.50, 0.86, 1.0, focused ? 1.0 : 0.38);
        strokeRoundedRect(ctx, box, 10, 1.2);
        CGContextSetRGBStrokeColor(ctx, 0.70, 0.91, 1.0, 1.0);
        CGContextSetLineWidth(ctx, 2.4);
        CGContextSetLineCap(ctx, kCGLineCapRound);
        CGContextSetLineJoin(ctx, kCGLineJoinRound);
        if (action == MenuAction::Training) {
            CGContextMoveToPoint(ctx, x + 16, y + 3);
            CGContextAddLineToPoint(ctx, x + 28, y + 10);
            CGContextAddLineToPoint(ctx, x + 40, y + 3);
            CGContextAddLineToPoint(ctx, x + 28, y - 4);
            CGContextClosePath(ctx);
            CGContextMoveToPoint(ctx, x + 20, y);
            CGContextAddLineToPoint(ctx, x + 20, y - 7);
            CGContextAddQuadCurveToPoint(ctx, x + 28, y - 12, x + 36, y - 7);
            CGContextAddLineToPoint(ctx, x + 36, y);
            CGContextStrokePath(ctx);
            headline(@"TRAINING", x + 55, y - 6, 17, 0.6, ice);
            drawText(ctx, "T", CGRectGetMaxX(box) - 18, y - 5, 15, true, 0.63, 0.81, 0.92, 1.0, 2);
        } else if (action == MenuAction::Demo) {
            CGContextStrokeEllipseInRect(ctx, CGRectMake(x + 24, y - 10, 20, 20));
            CGContextSetRGBFillColor(ctx, 0.7, 0.91, 1.0, 1.0);
            CGContextFillEllipseInRect(ctx, CGRectMake(x + 30, y - 4, 8, 8));
            headline(@"AUTO DEMO", x + 58, y - 6, 17, 0.6, ice);
            drawText(ctx, "P", CGRectGetMaxX(box) - 26, y - 5, 15, true, 0.63, 0.81, 0.92, 1.0, 2);
        } else if (action == MenuAction::Sound) {
            const CGPoint speaker[] = {{x + 16, y - 4}, {x + 21, y - 4}, {x + 27, y - 10},
                                       {x + 27, y + 10}, {x + 21, y + 4}, {x + 16, y + 4}};
            CGContextSetRGBFillColor(ctx, 0.7, 0.91, 1.0, 1.0);
            CGContextAddLines(ctx, speaker, 6);
            CGContextFillPath(ctx);
            if (muted) {
                CGContextMoveToPoint(ctx, x + 33, y - 4);
                CGContextAddLineToPoint(ctx, x + 41, y + 4);
                CGContextMoveToPoint(ctx, x + 33, y + 4);
                CGContextAddLineToPoint(ctx, x + 41, y - 4);
            } else {
                for (int radius : {8, 14}) {
                    CGContextMoveToPoint(ctx, x + 26 + radius * std::cos(0.74), y - radius * std::sin(0.74));
                    CGContextAddArc(ctx, x + 26, y, radius, -0.74, 0.74, false);
                }
            }
            CGContextStrokePath(ctx);
            drawText(ctx, muted ? "SOUND OFF" : "SOUND ON", x + 55, y - 5, 14, true, 0.92, 0.97, 1, 1);
        } else {
            const double dir = action == MenuAction::Next ? 1.0 : -1.0;
            const double center = CGRectGetMidX(box);
            CGContextMoveToPoint(ctx, center - dir * 4, y - 8);
            CGContextAddLineToPoint(ctx, center + dir * 4, y);
            CGContextAddLineToPoint(ctx, center - dir * 4, y + 8);
            CGContextStrokePath(ctx);
        }
    }
    drawText(ctx, "W/S   Throttle       A/D   Steer       SPACE   Full burn       M   Sound", 96, 53,
             15, false, 0.68, 0.79, 0.88, 1.0);
}

void Renderer::drawEndOverlay(CGContextRef ctx,double width,double height,const GameSimulation& sim) {
    const bool success=sim.phase()!=GamePhase::Crashed;
    const bool training=sim.isTraining();
    const auto& score=sim.score();
    const auto& pass=score.closestPass;
    const bool missed=score.missedArms();
    const auto limits=sim.landingLimits();
    const double dx=missed?pass.dx:score.impactDx;
    const double descent=missed?pass.descentSpeed:score.impactVy;
    const double drift=missed?std::abs(pass.vx):score.impactVx;
    const double pitch=missed?std::abs(pass.tiltDeg):score.impactAngleDeg;
    const double spin=missed?std::abs(pass.spinDeg):score.impactSpinDeg;
    const Ink mainColor=success?mint:warning;
    const double scale=std::min(width/1200.0,height/710.0);
    const double w=406,h=316;
    CGContextSaveGState(ctx);
    CGContextTranslateCTM(ctx,width-(w+28)*scale,height-(h+104)*scale);
    CGContextScaleCTM(ctx,scale,scale);
    const CGRect frame=CGRectMake(0,0,w,h);
    fill(ctx,navy,0.955);
    fillRoundedRect(ctx,frame,16);
    stroke(ctx,mainColor,1,0.48);
    strokeRoundedRect(ctx,frame,16,1.15);
    auto text = [&](const std::string& val,double x,double y,double size,Ink c,int align=0,bool mono=true) {
        drawText(ctx,val,x,y,size,mono,red(c),green(c),blue(c),1,align);
    };
    text(training?"TRAINING":score.autopilotUsed?"ASSISTED FLIGHT":"MANUAL FLIGHT",24,284,13,mainColor);
    if (!training) {
        const auto& best=records(sim.mission().id);
        const int personal=score.autopilotUsed ? best.assisted : best.manual;
        if (personal>0) text(std::string(score.autopilotUsed?"AUTO BEST  ":"MANUAL BEST  ")+
                             std::to_string(personal),w-24,284,12,mutedBlue,2);
    }
    if(success) {
        text(training?"LESSON COMPLETE":sim.tower().enabled?"BOOSTER CAUGHT":"TOUCHDOWN",24,246,26,ice);
        if(training) {
            text("Try the full approach with N.",24,211,16,mint,0,false);
            text("You will also need to correct the drift.",24,187,15,ice,0,false);
        } else {
            text(std::to_string(score.totalScore)+"  /  1000",24,204,22,amber);
            text("GRADE  "+score.grade,w-24,204,18,ice,2);
            text("Speed "+std::to_string(score.speedPoints)+"   Tilt "+std::to_string(score.anglePoints)+
                 "   Center "+std::to_string(score.centerPoints)+"   Fuel "+std::to_string(score.fuelPoints),
                 24,177,12,mutedBlue);
            text(fmt1(score.fuelRemainingPct)+"% fuel",w-24,28,12,ice,2);
        }
    } else {
        std::string reason,measure,tip;
        auto versus=[](double recorded,double limit,const std::string& unit) {
            return fmt1(recorded)+" "+unit+"   /   Limit "+fmt1(limit)+" "+unit;
        };
        // A pin briefly inside the horizontal band may still have failed
        // the speed or attitude test before a later impact with the mount.
        const auto cause=missed && std::abs(dx)<=limits.maxOffsetM
            ? limits.checkMotion(-descent,drift,pitch,spin) : score.cause;
        switch (cause) {
            case CrashCause::VerticalSpeed:
                reason=missed?"FAST DESCENT AT ARMS":"HARD IMPACT";
                measure=versus(descent,limits.maxDescentSpeed,"m/s");
                tip=training?"Tap W twice early to hold 35% thrust.":"Start your landing burn sooner with SPACE.";
                break;
            case CrashCause::HorizontalSpeed:
                reason="EXCESS DRIFT";
                measure=versus(drift,limits.maxHorizontalSpeed,"m/s");
                tip="Counter the drift before the final descent.";
                break;
            case CrashCause::Tilt:
                reason="EXCESS TILT";
                measure=versus(pitch,limits.maxTiltDeg,"°");
                tip="Level out with A/D before contact.";
                break;
            case CrashCause::Spin:
                reason="EXCESS ROTATION";
                measure=versus(spin,limits.maxSpinDeg,"°/s");
                tip="Use shorter steering taps and keep SAS on.";
                break;
            case CrashCause::Alignment:
                if (sim.tower().enabled && !missed) {
                    reason="MISSED THE ARMS";
                    measure="No pass at catch height";
                    tip="Descend from above the arms.";
                } else {
                    reason=missed?"MISSED THE ARMS":"MISSED TARGET";
                    measure=offsetLabel(dx)+"   /   Limit "+fmt1(limits.maxOffsetM)+" m";
                    tip=dx>0?"Move left before reaching the target.":"Move right before reaching the target.";
                }
                break;
            case CrashCause::Legs:
                reason="LEGS NOT READY";
                measure="Landing gear not fully deployed";
                tip="Press L earlier on final approach.";
                break;
            case CrashCause::Tower:
                reason="TOWER STRIKE";
                measure="Offset at impact   "+fmt1(score.alignmentErrorM)+" m";
                tip="Approach from above the arms, clear of the mast.";
                break;
            case CrashCause::None:
                reason="IMPACT";
                measure=score.crashReason;
                tip="Press R to try again.";
                break;
        }
        text(reason,24,246,26,ice);
        text(measure,24,211,15,warning);
        text(tip,24,183,15,ice,0,false);
    }
    stroke(ctx,mutedBlue,1,0.24);
    line(ctx,24,162,w-24,162); CGContextStrokePath(ctx);
    auto stat=[&](int column,int row,const char* name,const std::string& val){
        double x=24+191*column,y=141-46*row;
        text(name,x,y,11.5,mutedBlue);
        text(val,x,y-21,16,ice);
    };
    stat(0,0,sim.mission().target==LandingTargetType::DroneShipOCISLY?"DECK-RELATIVE SPEED":"VERTICAL SPEED",fmt1(descent)+" m/s");
    stat(1,0,"LATERAL SPEED",fmt1(drift)+" m/s");
    stat(0,1,"PITCH",fmt1(pitch)+"°");
    stat(1,1,missed?"OFFSET AT ARMS":"OFFSET",offsetLabel(dx));
    if (missed) {
        text("IMPACT "+fmt1(sim.missionTime())+" s  /  "+offsetLabel(score.impactDx),24,28,12,mutedBlue);
        text("V  REPLAY",w-24,28,13,cyan,2);
    } else {
        text("V   REPLAY FINAL APPROACH",24,28,13,cyan);
    }
    CGContextRestoreGState(ctx);
}

bool Renderer::renderToPNG(const std::string& path, int width, int height, const GameSimulation& sim) {
    uint32_t bitmapInfo = static_cast<uint32_t>(kCGImageAlphaPremultipliedLast) |
                          static_cast<uint32_t>(kCGBitmapByteOrder32Big);
    CGContextRef bmp = CGBitmapContextCreate(
        nullptr, width, height, 8, width * 4, colorSpace_, bitmapInfo);
    if (!bmp) return false;

    render(bmp, static_cast<double>(width), static_cast<double>(height), sim);

    CGImageRef img = CGBitmapContextCreateImage(bmp);
    CGContextRelease(bmp);
    if (!img) return false;

    @autoreleasepool {
        NSString* nsPath = [NSString stringWithUTF8String:path.c_str()];
        NSURL* url = [NSURL fileURLWithPath:nsPath];
        CGImageDestinationRef dest = CGImageDestinationCreateWithURL(
            (__bridge CFURLRef)url, (__bridge CFStringRef)UTTypePNG.identifier, 1, nullptr);
        if (!dest) {
            CGImageRelease(img);
            return false;
        }
        CGImageDestinationAddImage(dest, img, nullptr);
        bool ok = CGImageDestinationFinalize(dest);
        CFRelease(dest);
        CGImageRelease(img);
        return ok;
    }
}

} // namespace spacex
