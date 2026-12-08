import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { hilog } from '@kit.PerformanceAnalysisKit';

export class RemotePushState {
  private store: preferences.Preferences;

  constructor(context: common.UIAbilityContext) {
    this.store = preferences.getPreferencesSync(context.getApplicationContext(), { name: 'remote_push' });
  }

  needsShutdown(): boolean {
    return this.store.getSync('started', false) === true;
  }

  async start(isCurrent: () => boolean, init: () => Promise<void>, turnOn: () => void): Promise<void> {
    if (!isCurrent()) return;
    if (!this.needsShutdown()) {
      this.store.putSync('started', true);
      await this.store.flush();
      if (!isCurrent()) return;
    }
    if (this.store.getSync('resumeAfterRevoke', false) === true) {
      // 极光 1.5.1 会在恢复成功后自行调用 init；turnOnPush 返回时注册尚未完成。
      turnOn();
    } else {
      await init();
    }
  }

  async registrationId(readId: () => Promise<string>): Promise<string> {
    // 恢复尚未得到回调时，SDK 的缓存可能仍是上次授权的 ID。
    if (this.store.getSync('resumeAfterRevoke', false) === true) return '';
    return readId();
  }

  async registered(): Promise<void> {
    if (this.store.getSync('resumeAfterRevoke', false) !== true) return;
    this.store.deleteSync('resumeAfterRevoke');
    await this.store.flush();
  }

  async stop(turnOff: () => Promise<number>): Promise<void> {
    this.store.putSync('resumeAfterRevoke', true);
    this.store.deleteSync('started');
    await this.store.flush();
    // SDK 自行串行化 turnOffPush / turnOnPush。远端结果不参与本地撤权，也不回写新授权的状态。
    turnOff().then((code: number) => {
      if (code !== 0) hilog.warn(0x0000, 'XhuPush', 'Remote push shutdown unavailable, code %{public}d', code);
    }).catch(() => {
      hilog.warn(0x0000, 'XhuPush', 'Remote push shutdown unavailable');
    });
  }
}
