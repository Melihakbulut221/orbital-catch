#define main gameMain
#include "main.mm"
#undef main
#include <cassert>
#include <cstdlib>
@interface TestView : SpaceXGameView
-(void)check;
-(void)checkRestored;
@end
@implementation TestView
-(void)tick {
    _lastTime=CACurrentMediaTime()-1./60;
    [self onTick:nil];
}
-(void)check {
    const auto id=MissionId::StarbaseIFT5;
    auto& records=_renderer->records(id);
    assert(records.manual==0 && records.assisted==0);
    assert(records.previousManual==803 && records.previousAssisted==0);
    _sim->startTraining(); _sim->setDirectThrottle(0.35);
    for(int i=0;i<3500 && _sim->phase()==GamePhase::Flying;++i) [self tick];
    assert(_sim->phase()==GamePhase::CaughtSuccess && records.manual==0 && records.assisted==0);
    _sim->loadMission(id,true);
    for(int i=0;i<450 && _sim->phase()==GamePhase::Flying;++i) [self tick];
    assert(_sim->phase()==GamePhase::Crashed && records.manual==0 && records.assisted==0);
    _sim->loadMission(id,true);
    _sim->setAutopilot(true);
    for(int i=0;i<1400 && _sim->phase()==GamePhase::Flying;++i) {
        if(_sim->missionTime()>17.95) _sim->setAutopilot(false);
        [self tick];
    }
    assert(!_sim->autopilotEnabled());
    assert(_sim->phase()==GamePhase::CaughtSuccess && _sim->score().autopilotUsed);
    assert(records.assisted>0 && records.manual==0);
    auto& synthetic=const_cast<ScoreBreakdown&>(_sim->score());
    synthetic.autopilotUsed=false; synthetic.totalScore=721;
    [self tick]; assert(records.manual==0);
    [self recordLanding]; assert(records.manual==721);
    synthetic.totalScore=500;
    [self recordLanding]; assert(records.manual==721);
    std::cout<<"PASS training/crash exclusion, manual takeover after AUTO, successful transitions only, lower scores ignored.\n";
}
-(void)checkRestored {
    const auto id=MissionId::StarbaseIFT5;
    auto& records=_renderer->records(id);
    assert(records.manual==721 && records.assisted>0);
    assert(_renderer->records(MissionId::Falcon9LZ1).manual==0);
    _renderer->renderToPNG(std::string(getenv("W") ? getenv("W") : ".")+"/records.png",960,600,*_sim);
    std::cout<<"PASS restored separate per-mission records from isolated test suite.\n";
}
@end
int main(){
 @autoreleasepool {
    [NSApplication sharedApplication];
    NSString* suite=[@"com.orbitalcatch.tests." stringByAppendingString:NSUUID.UUID.UUIDString];
    NSUserDefaults* store=[[NSUserDefaults alloc] initWithSuiteName:suite];
    [store setInteger:803 forKey:previousRecordKey(MissionId::StarbaseIFT5,false)];
    TestView* v=[[TestView alloc] initWithFrame:NSMakeRect(0,0,960,600) records:store];
    [v check]; [v stopLoop];
    TestView* restored=[[TestView alloc] initWithFrame:NSMakeRect(0,0,960,600)
                                              records:[[NSUserDefaults alloc] initWithSuiteName:suite]];
    [restored checkRestored]; [restored stopLoop];
    [store removePersistentDomainForName:suite];
 }
}
