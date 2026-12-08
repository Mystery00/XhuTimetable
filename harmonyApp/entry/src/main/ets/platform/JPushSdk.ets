import { common, Want } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { CallBackMsg, JCollectControl, JMessage, JPushInterface } from '@jg/push';
import BuildProfile from 'entry/BuildProfile';
import type { PushSdk } from './PushService';
import { RemotePushState } from './RemotePushState';

class PushCallbacks extends CallBackMsg {
  private registered: (id: string) => void;
  private clicked: () => void;

  constructor(registered: (id: string) => void, clicked: () => void) {
    super();
    this.registered = registered;
    this.clicked = clicked;
  }

  onRegister(id: string): void {
    this.registered(id);
  }

  onClickMessage(message: JMessage): void {
    if (message.notificationType !== 1) this.clicked();
  }
}

export class JPushSdk implements PushSdk {
  private state?: RemotePushState;

  configure(context: common.UIAbilityContext, onRegister: (id: string) => void, onClick: () => void,
    isCurrent: () => boolean): void {
    const application = context.getApplicationContext();
    const state = new RemotePushState(context);
    this.state = state;
    JPushInterface.setContext(application);
    JPushInterface.setDebug(false);
    JPushInterface.setAppKey(BuildProfile.JPUSH_APP_KEY);
    JPushInterface.setChannel(BuildProfile.JPUSH_CHANNEL);
    JPushInterface.setUserRequestNotificationPermission(application, true);
    JPushInterface.setCallBackMsg(new PushCallbacks((id: string) => {
      if (!isCurrent() || !id.trim()) return;
      onRegister(id);
      state.registered().catch(() => {
        hilog.warn(0x0000, 'XhuPush', 'Failed to persist push registration state');
      });
    }, onClick));
  }

  async start(context: common.UIAbilityContext, isCurrent: () => boolean): Promise<void> {
    const application = context.getApplicationContext();
    JPushInterface.setSmartPushEnable(application, false);
    await Promise.all([
      JPushInterface.setDataInsightsEnable(application, false),
      JCollectControl.setListWifi(application, false),
      JCollectControl.setEnableAppTerminate(application, false)
    ]);
    await new RemotePushState(context).start(isCurrent,
      () => JPushInterface.init(context), () => JPushInterface.turnOnPush(context));
  }

  async stop(context: common.UIAbilityContext): Promise<void> {
    this.state = undefined;
    await new RemotePushState(context).stop(async (): Promise<number> => {
      JPushInterface.setCallBackMsg(new PushCallbacks(() => {}, () => {}));
      JPushInterface.setAppKey(BuildProfile.JPUSH_APP_KEY);
      return (await JPushInterface.turnOffPush(context)).code;
    });
  }

  registrationId(): Promise<string> {
    return this.state?.registrationId(() => JPushInterface.getRegistrationId()) ?? Promise.resolve('');
  }

  async click(want: Want, context: common.ApplicationContext): Promise<void> {
    // 普通启动也会收到 Want，由 SDK 识别极光消息后通过 onClickMessage 统一导航。
    await JPushInterface.setClickWant(want, context);
  }
}
