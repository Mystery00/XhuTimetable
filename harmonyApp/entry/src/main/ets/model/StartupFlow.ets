import { LaunchSplash, StartupSnapshot } from './NativeModels';

export type StartupScreen = 'loading' | 'privacy' | 'error' | 'term' | 'content';

export class StartupFlow {
  coldStart: boolean = true;
  private screen: StartupScreen = 'loading';
  private pendingSplash?: LaunchSplash;

  update(app: StartupSnapshot): StartupScreen {
    if (!app.privacy) {
      this.coldStart = false;
      this.pendingSplash = undefined;
      this.screen = 'privacy';
    } else {
      if (!app.loggedIn) this.pendingSplash = undefined;
      if (this.coldStart && app.startupPhase === 'ready') {
        this.coldStart = false;
        this.pendingSplash = app.loggedIn ? app.splash : undefined;
      }
      if (app.startupPhase !== 'ready' && app.startupPhase !== 'error') this.screen = 'loading';
      else if (app.termAlert !== undefined) this.screen = 'term';
      else this.screen = app.startupPhase === 'ready' ? 'content' : 'error';
    }
    return this.screen;
  }

  takeSplash(): LaunchSplash | undefined {
    if (this.screen !== 'content') return undefined;
    const splash = this.pendingSplash;
    this.pendingSplash = undefined;
    return splash;
  }
}

export function formatTermDate(value: string): string {
  const day = new Date(value + 'T00:00:00Z').getUTCDay();
  if (Number.isNaN(day)) return value;
  const week = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六'];
  return value.substring(0, 4) + '年' + value.substring(5, 7) + '月' + value.substring(8, 10) + '日（' + week[day] + '）';
}
