import { common, Want } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { RemotePushState } from '../../../main/ets/platform/RemotePushState';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import { PushSdk, PushService } from '../../../main/ets/platform/PushService';

class OfflinePush implements PushSdk {
  starts = 0;
  stops = 0;
  clicks = 0;
  id = '';
  fail = false;
  failStop = false;
  starting?: Promise<void>;
  reading?: Promise<string>;
  registered: (id: string) => void = () => {};
  clicked: () => void = () => {};

  configure(context: common.UIAbilityContext, onRegister: (id: string) => void, onClick: () => void): void {
    this.registered = onRegister;
    this.clicked = onClick;
  }

  async start(context: common.UIAbilityContext, isCurrent: () => boolean): Promise<void> {
    this.starts++;
    if (this.fail) throw new Error('模拟推送服务不可用');
    await this.starting;
  }

  async stop(context: common.UIAbilityContext): Promise<void> {
    this.stops++;
    if (this.failStop) throw new Error('Offline');
  }
  async registrationId(): Promise<string> { return this.reading ?? this.id; }
  async click(want: Want, context: common.ApplicationContext): Promise<void> {
    if (want.action === 'offline-notification') {
      this.clicks++;
      this.clicked();
    }
  }
}

export default function pushServiceTest(): void {
  describe('PushService', () => {
    it('冷启动通知等待授权，重复初始化只注册一次，撤权拒绝过期回调', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const sdk = new OfflinePush();
      let loads = 0;
      let clicks = 0;
      const service = new PushService(async (): Promise<PushSdk> => { loads++; return sdk; },
        () => {}, () => { clicks++; });
      const want: Want = { action: 'offline-notification' };
      service.receiveWant(want, context);
      expect(await service.refresh(context)).assertEqual('');
      expect(await service.requestPermission(context)).assertEqual('NOT_DETERMINED');
      expect(loads).assertEqual(0);
      await Promise.all([service.initialize(context), service.initialize(context)]);
      expect(loads).assertEqual(1);
      expect(sdk.starts).assertEqual(1);
      expect(sdk.clicks).assertEqual(1);
      service.receiveWant(want, context);
      expect(sdk.clicks).assertEqual(2);
      sdk.registered('offline-id');
      expect(service.registrationId()).assertEqual('offline-id');
      const stale = sdk.registered;
      const staleClick = sdk.clicked;
      await service.revoke(context);
      expect(sdk.stops).assertEqual(1);
      service.receiveWant(want, context);
      await service.initialize(context);
      expect(sdk.clicks).assertEqual(2);
      const priorClicks = clicks;
      stale('old-id');
      staleClick();
      expect(service.registrationId()).assertEqual('');
      expect(clicks).assertEqual(priorClicks);
      sdk.registered('fresh-id');
      expect(service.registrationId()).assertEqual('fresh-id');
    });

    it('模拟器注册失败可重试，空 ID 不覆盖后到的成功回调', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const sdk = new OfflinePush();
      sdk.fail = true;
      let changes = 0;
      const service = new PushService(async (): Promise<PushSdk> => sdk, () => { changes++; }, () => {});
      await service.initialize(context);
      expect(service.registrationId()).assertEqual('');
      sdk.fail = false;
      expect(await service.refresh(context)).assertEqual('');
      await service.initialize(context);
      expect(sdk.starts).assertEqual(2);
      sdk.registered('offline-id');
      const revision = changes;
      expect(await service.refresh(context)).assertEqual('offline-id');
      expect(changes).assertEqual(revision);
      sdk.id = 'rotated-id';
      expect(await service.refresh(context)).assertEqual('rotated-id');
      let finishRead: (id: string) => void = () => {};
      sdk.reading = new Promise<string>((resolve) => { finishRead = resolve; });
      const reading = service.refresh(context);
      sdk.registered('newer-callback');
      finishRead('old-snapshot');
      expect(await reading).assertEqual('newer-callback');
    });

    it('新实例共享应用级启动、撤权及待恢复状态，只有有效注册才完成恢复', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const application = context.getApplicationContext();
      const prefs = preferences.getPreferencesSync(application, { name: 'remote_push' });
      const started = prefs.getSync('started', false);
      const resume = prefs.getSync('resumeAfterRevoke', false);
      const hadStarted = prefs.hasSync('started');
      const hadResume = prefs.hasSync('resumeAfterRevoke');
      try {
        prefs.deleteSync('started');
        prefs.deleteSync('resumeAfterRevoke');
        await prefs.flush();
        let initializations = 0;
        let resumes = 0;
        const start = async (): Promise<void> => { initializations++; };
        const turnOn = (): void => { resumes++; };
        const first = new RemotePushState(context);
        await first.start(() => true, start, turnOn);
        expect(initializations).assertEqual(1);
        expect(resumes).assertEqual(0);
        expect(prefs.getSync('started', false)).assertEqual(true);
        expect(new RemotePushState(context).needsShutdown()).assertTrue();
        const second = new RemotePushState(context);
        let stopped = false;
        await second.stop(async (): Promise<number> => { stopped = true; return 1; });
        expect(stopped).assertTrue();
        expect(prefs.getSync('resumeAfterRevoke', false)).assertEqual(true);
        expect(new RemotePushState(context).needsShutdown()).assertFalse();
        await new RemotePushState(context).start(() => true, start, turnOn);
        await new RemotePushState(context).start(() => true, start, turnOn);
        expect(await new RemotePushState(context).registrationId(async () => 'old-id')).assertEqual('');
        expect(resumes).assertEqual(2);
        expect(initializations).assertEqual(1);
        await new RemotePushState(context).registered();
        expect(await new RemotePushState(context).registrationId(async () => 'fresh-id')).assertEqual('fresh-id');
        expect(prefs.getSync('resumeAfterRevoke', false)).assertEqual(false);
        await new RemotePushState(context).start(() => true, start, turnOn);
        expect(initializations).assertEqual(2);

        // 厂商停止仍挂起时，本地撤权已完成；其迟到结果不能清掉重新授权后的记录。
        let finishStop: (code: number) => void = () => {};
        const pending = new Promise<number>((resolve) => { finishStop = resolve; });
        await new RemotePushState(context).stop(() => pending);
        await new RemotePushState(context).start(() => true, start, turnOn);
        await new RemotePushState(context).registered();
        finishStop(0);
        await pending;
        expect(new RemotePushState(context).needsShutdown()).assertTrue();
        expect(prefs.getSync('resumeAfterRevoke', false)).assertEqual(false);
      } finally {
        if (hadStarted) prefs.putSync('started', started);
        else prefs.deleteSync('started');
        if (hadResume) prefs.putSync('resumeAfterRevoke', resume);
        else prefs.deleteSync('resumeAfterRevoke');
        await prefs.flush();
      }
    });

    it('离线停止失败仍完成撤权，忽略旧注册回调并允许重新同意', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const sdk = new OfflinePush();
      const service = new PushService(async (): Promise<PushSdk> => sdk, () => {}, () => {});
      await service.initialize(context);
      sdk.registered('previous');
      const old = sdk.registered;
      sdk.failStop = true;
      await service.revoke(context);
      old('late');
      expect(await service.refresh(context)).assertEqual('');
      expect(await service.requestPermission(context)).assertEqual('NOT_DETERMINED');
      await service.initialize(context);
      sdk.registered('new');
      expect(service.registrationId()).assertEqual('new');
    });

    it('即刻撤回授权阻止已经排队的 SDK 加载', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      let loads = 0;
      const service = new PushService(async (): Promise<PushSdk> => { loads++; return new OfflinePush(); },
        () => {}, () => {});
      const initializing = service.initialize(context);
      await service.revoke(context);
      await initializing;
      expect(loads).assertEqual(0);
      expect(await service.refresh(context)).assertEqual('');
    });
    it('注册长连接未完成时刷新可以返回且允许撤回', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const sdk = new OfflinePush();
      let finishStart: () => void = () => {};
      sdk.starting = new Promise<void>((resolve) => { finishStart = resolve; });
      const service = new PushService(async (): Promise<PushSdk> => sdk, () => {}, () => {});
      service.receiveWant({ action: 'offline-notification' }, context);
      const initializing = service.initialize(context);
      await new Promise<void>((resolve) => setTimeout(resolve, 0));
      expect(sdk.starts).assertEqual(1);
      expect(sdk.clicks).assertEqual(1);
      expect(await service.refresh(context)).assertEqual('');
      await service.revoke(context);
      expect(sdk.stops).assertEqual(1);
      sdk.registered('stale');
      finishStart();
      await initializing;
      expect(service.registrationId()).assertEqual('');
    });
  });
}
