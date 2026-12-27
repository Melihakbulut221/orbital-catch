#define main gameMain
#include "main.mm"
#undef main
#include <cassert>
#include <cstdlib>
@interface TestView : SpaceXGameView
-(void)check;
@end
@implementation TestView
- (void)key:(int)code {
    NSEvent *event = [NSEvent keyEventWithType:NSEventTypeKeyDown location:NSZeroPoint modifierFlags:0 timestamp:0 windowNumber:0 context:nil characters:@" " charactersIgnoringModifiers:@" " isARepeat:NO keyCode:code];
    [self keyDown:event]; [self keyUp:event];
}
- (void)click:(MenuAction)action {
    TitleLayout menu(self.bounds.size.width,self.bounds.size.height);
    CGRect b=menu.bounds(action);
    NSEvent *event = [NSEvent mouseEventWithType:NSEventTypeLeftMouseDown location:NSMakePoint(CGRectGetMidX(b),CGRectGetMidY(b)) modifierFlags:0 timestamp:0 windowNumber:0 context:nil eventNumber:1 clickCount:1 pressure:1];
    [self mouseDown:event];
}
-(void)advance:(int)ticks {
    for(int i=0;i<ticks;++i) {
        _lastTime=CACurrentMediaTime()-1.0/60;
        [self onTick:nil];
    }
}
-(void)check {
    const std::string w=getenv("W") ? getenv("W") : ".";
    [self advance:360];
    assert(_sim->phase()==GamePhase::Title);
    [self click:MenuAction::Training];
    assert(_sim->isTraining());
    [self advance:30];
    _renderer->renderToPNG(w+"/training.png",1200,795,*_sim);
    [self key:13]; [self key:13];
    assert(std::abs(_sim->rocket().throttle-0.35)<0.0001);
    [self advance:2400];
    assert(_sim->phase()==GamePhase::CaughtSuccess);
    assert(_sim->bestScore(_sim->mission().id)==0);
    _renderer->renderToPNG(w+"/training_success.png",960,600,*_sim);
    assert(_history.size()>90 && _history.size()<=151);
    [self key:9]; assert(_replaying);
    [self advance:70]; assert(_replaying && _replayFrame>0);
    [self key:53]; assert(!_replaying && _sim->phase()==GamePhase::CaughtSuccess);
    [self key:9]; [self advance:720]; assert(!_replaying && _sim->phase()==GamePhase::CaughtSuccess);
    [self key:45]; [self advance:5];
    assert(!_sim->isTraining() && _sim->phase()==GamePhase::Flying);
    _renderer->renderToPNG(w+"/small_start.png",960,600,*_sim);
    [self advance:360];
    assert(_sim->phase()==GamePhase::Crashed);
    assert(_history.size()<=151);
    _renderer->renderToPNG(w+"/crash.png",960,600,*_sim);
    [self key:9]; [self advance:30];
    assert(_replaying);
    [self key:9]; assert(!_replaying);
    [self key:53]; assert(_sim->phase()==GamePhase::Title && _history.empty());
    [self key:21]; [self click:MenuAction::Demo];
    [self advance:365];
    _renderer->renderToPNG(w+"/small_ship.png",960,600,*_sim);
    [self advance:600]; assert(_sim->phase()==GamePhase::LandedSuccess);
    [self key:53]; [self key:17]; assert(_sim->isTraining() && _sim->phase()==GamePhase::Flying);
    std::cout<<"PASS preflight, training, W trim, AP, failure, debrief and replay with automatic and keyboard return.\n";
    for(double width:{960.,1024.,1440.,1920.}) {
        for(double height:{600.,768.,820.,1080.}) {
            TitleLayout layout(width,height);
            for(auto a : TitleLayout::buttons) {
                auto box=layout.bounds(a);
                assert(CGRectContainsRect(CGRectMake(0,0,width,height),box));
                for(auto b:TitleLayout::buttons) if(a!=b) assert(!CGRectIntersectsRect(box,layout.bounds(b)));
            }
        }
    }
    std::cout<<"PASS title controls on 16 window sizes\n";
}
@end
int main(){
 @autoreleasepool {
    [NSApplication sharedApplication];
    TestView* v=[[TestView alloc] initWithFrame:NSMakeRect(0,0,960,600)];
    [v check]; [v stopLoop];
 }
}
