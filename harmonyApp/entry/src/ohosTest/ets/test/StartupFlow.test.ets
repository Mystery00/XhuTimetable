import { describe, expect, it } from '@ohos/hypium';
import { StartupFlow, formatTermDate } from '../../../main/ets/model/StartupFlow';
import { LaunchSplash, StartupSnapshot, TermAlert } from '../../../main/ets/model/NativeModels';

const alert: TermAlert = { oldDate: '2026-02-23', newDate: '2026-03-02', customDate: '2026-02-25',
  serverChangeDescription: '推迟 7 天', customDiffDescription: '早于新云端 5 天' };
const splash: LaunchSplash = { path: '/splash/example.png', seconds: 5, background: '#FFFFFF', link: '' };

function snapshot(phase: string, loggedIn: boolean = true): StartupSnapshot {
  return { privacy: phase !== 'privacy', loggedIn: loggedIn, startupPhase: phase };
}

export default function startupFlowTest(): void {
  describe('StartupFlow', () => {
    it('keepsPrivacyAheadOfTermAndSkipsFirstInstallSplash', 0, () => {
      const flow = new StartupFlow();
      const privacy = snapshot('privacy', false);
      privacy.termAlert = alert;
      expect(flow.update(privacy)).assertEqual('privacy');
      const ready = snapshot('ready');
      ready.splash = splash;
      expect(flow.update(ready)).assertEqual('content');
      expect(flow.takeSplash() === undefined).assertTrue();
    });

    it('waitsForTermDecisionBeforeConsumingColdSplashOnce', 0, () => {
      const flow = new StartupFlow();
      expect(flow.update(snapshot('loading'))).assertEqual('loading');
      expect(flow.coldStart).assertTrue();
      const ready = snapshot('ready');
      ready.termAlert = alert;
      ready.splash = splash;
      expect(flow.update(ready)).assertEqual('term');
      expect(flow.takeSplash() === undefined).assertTrue();
      expect(flow.update(ready)).assertEqual('term');
      expect(flow.update(snapshot('ready'))).assertEqual('content');
      expect(flow.takeSplash()?.path).assertEqual(splash.path);
      expect(flow.update(snapshot('ready'))).assertEqual('content');
      expect(flow.takeSplash() === undefined).assertTrue();
    });

    it('keepsFailedInitializationBehindPendingTermThenAllowsRetryOrLogin', 0, () => {
      const flow = new StartupFlow();
      const failed = snapshot('error', false);
      failed.termAlert = alert;
      expect(flow.update(failed)).assertEqual('term');
      expect(flow.update(snapshot('error', false))).assertEqual('error');
      expect(flow.update(snapshot('loading', false))).assertEqual('loading');
      expect(flow.update(snapshot('ready', false))).assertEqual('content');
    });

    it('keepsOfflineTimetableAccessibleWhileRetrying', 0, () => {
      const flow = new StartupFlow();
      const offline = snapshot('ready');
      offline.startupError = '网络无法使用，正在使用本地课表';
      expect(flow.update(offline)).assertEqual('content');
      offline.startupRetrying = true;
      expect(flow.update(offline)).assertEqual('content');
      expect(flow.update(snapshot('ready'))).assertEqual('content');
    });

    it('formatsEveryTermDateWithLocalCalendarWeekday', 0, () => {
      expect(formatTermDate(alert.newDate)).assertEqual('2026年03月02日（星期一）');
      expect(formatTermDate(alert.oldDate)).assertEqual('2026年02月23日（星期一）');
      expect(formatTermDate(alert.customDate)).assertEqual('2026年02月25日（星期三）');
    });
  });
}
