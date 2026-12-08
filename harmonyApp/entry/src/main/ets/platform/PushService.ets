import { common, Want } from '@kit.AbilityKit';
import { RemotePushState } from './RemotePushState';
import { BusinessError } from '@kit.BasicServicesKit';
import { notificationManager } from '@kit.NotificationKit';
import { hilog } from '@kit.PerformanceAnalysisKit';

export interface PushSdk {
  configure(context: common.UIAbilityContext, onRegister: (id: string) => void, onClick: () => void,
    isCurrent: () => boolean): void;
  start(context: common.UIAbilityContext, isCurrent: () => boolean): Promise<void>;
  stop(context: common.UIAbilityContext): Promise<void>;
  registrationId(): Promise<string>;
  click(want: Want, context: common.ApplicationContext): Promise<void>;
}

function increment(key: string): void {
  AppStorage.setOrCreate(key, (AppStorage.get<number>(key) ?? 0) + 1);
}

export class PushService {
  private load: () => Promise<PushSdk>;
  private registrationChanged: () => void;
  private notificationClicked: () => void;
  private needsShutdown: (context: common.UIAbilityContext) => boolean;
  private sdk?: PushSdk;
  private allowed = false;
  private ready = false;
  private clickReady = false;
  private generation = 0;
  private id = '';
  private pendingWant?: Want;
  private initializing?: Promise<void>;
  private stopping: Promise<void> = Promise.resolve();

  constructor(load: () => Promise<PushSdk>, registrationChanged: () => void, notificationClicked: () => void,
    needsShutdown: (context: common.UIAbilityContext) => boolean = () => false) {
    this.load = load;
    this.registrationChanged = registrationChanged;
    this.notificationClicked = notificationClicked;
    this.needsShutdown = needsShutdown;
  }

  initialize(context: common.UIAbilityContext): Promise<void> {
    this.allowed = true;
    if (this.ready) return Promise.resolve();
    if (this.initializing) return this.initializing;
    const epoch = this.generation;
    const isCurrent = (): boolean => this.allowed && this.generation === epoch;
    this.initializing = this.stopping.then(async () => {
      if (!isCurrent()) return;
      const sdk = this.sdk ?? await this.load();
      if (!isCurrent()) return;
      this.sdk = sdk;
      sdk.configure(context, (id: string) => {
        if (isCurrent() && id.trim()) this.cache(id.trim());
      }, () => {
        if (isCurrent()) this.notificationClicked();
      }, isCurrent);
      this.clickReady = true;
      if (this.pendingWant) {
        const want = this.pendingWant;
        this.pendingWant = undefined;
        this.receiveWant(want, context);
      }
      // 点击由本地 Want 提供，即使极光注册仍在等待网络也可以导航。
      await sdk.start(context, isCurrent);
      if (!isCurrent()) return;
      this.ready = true;
      await this.readId(epoch);
    }).catch(() => {
      hilog.warn(0x0000, 'XhuPush', 'Push initialization unavailable');
    }).finally(() => {
      if (this.generation === epoch) this.initializing = undefined;
    });
    return this.initializing;
  }

  revoke(context: common.UIAbilityContext): Promise<void> {
    this.allowed = false;
    this.ready = false;
    this.clickReady = false;
    this.generation++;
    this.initializing = undefined;
    this.pendingWant = undefined;
    this.cache('');
    // 先屏蔽在途回调。停止不能排在长连接初始化后面，否则离线时可能无法撤权。
    const stopping = this.stopping.then(async () => {
      if (!this.sdk && this.needsShutdown(context)) this.sdk = await this.load();
      await this.sdk?.stop(context);
    });
    this.stopping = stopping.catch(() => {
      hilog.warn(0x0000, 'XhuPush', 'Push shutdown failed');
    });
    return this.stopping;
  }

  registrationId(): string {
    return this.allowed ? this.id : '';
  }

  async refresh(context: common.UIAbilityContext): Promise<string> {
    if (!this.allowed) return '';
    if (!this.ready) this.initialize(context);
    else await this.readId(this.generation);
    return this.registrationId();
  }

  async requestPermission(context: common.UIAbilityContext): Promise<string> {
    if (!this.allowed) return 'NOT_DETERMINED';
    const epoch = this.generation;
    try {
      if (!await notificationManager.isNotificationEnabled()) {
        if (epoch !== this.generation) return 'NOT_DETERMINED';
        await notificationManager.requestEnableNotification(context);
      }
      const granted = await notificationManager.isNotificationEnabled();
      return epoch !== this.generation ? 'NOT_DETERMINED' : granted ? 'GRANTED' : 'DENIED';
    } catch (error) {
      if (epoch === this.generation && (error as BusinessError).code === 1600004) return 'DENIED';
      hilog.warn(0x0000, 'XhuPush', 'Notification permission unavailable');
      return 'NOT_DETERMINED';
    }
  }

  receiveWant(want: Want, context: common.UIAbilityContext): void {
    if (this.generation > 0 && !this.allowed) return;
    if (want.parameters?.['reminderHome'] === true) return;
    if (this.clickReady && this.sdk) {
      this.sdk.click(want, context.getApplicationContext()).catch(() => {
        hilog.warn(0x0000, 'XhuPush', 'Push notification click unavailable');
      });
    } else {
      // 冷启动时先保存 Want，等共享层读出授权状态并注册监听后再让 SDK 识别。
      this.pendingWant = want;
    }
  }

  private async readId(epoch: number): Promise<void> {
    const previous = this.id;
    try {
      const id = (await this.sdk?.registrationId())?.trim();
      // 读取期间若收到新注册回调，其 ID 比查询快照更新。
      if (epoch !== this.generation || this.id !== previous) return;
      if (id) this.cache(id);
      else if (!this.id) hilog.info(0x0000, 'XhuPush', 'Push registration ID pending');
    } catch {
      hilog.warn(0x0000, 'XhuPush', 'Push registration ID unavailable');
    }
  }

  private cache(id: string): void {
    if (id === this.id) return;
    this.id = id;
    this.registrationChanged();
  }
}

// Ability 和页面共用进程级回调；仅在获得隐私授权后才加载含有极光依赖的模块。
export const pushService = new PushService(async (): Promise<PushSdk> => {
  const sdk = await import('./JPushSdk');
  return new sdk.JPushSdk();
}, () => increment('pushRegistrationRevision'), () => increment('pushScoreRequest'),
  (context: common.UIAbilityContext): boolean => new RemotePushState(context).needsShutdown());
