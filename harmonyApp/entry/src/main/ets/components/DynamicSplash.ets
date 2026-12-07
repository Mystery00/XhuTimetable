import { localImage } from './AppComponents';

export interface LaunchSplash {
  path: string;
  seconds: number;
  background: string;
  link: string;
}

// 首次收到图片加载成功回调才开始计时。以截止时刻计算，切回前台时也能得到正确剩余时间。
export class SplashCountdown {
  private deadline: number = -1;
  private finished: boolean = false;

  loaded(seconds: number, now: number): void {
    if (this.deadline < 0 && !this.finished) this.deadline = now + seconds * 1000;
  }

  remaining(now: number): number {
    return this.deadline < 0 ? -1 : Math.max(0, Math.ceil((this.deadline - now) / 1000));
  }

  finish(): boolean {
    if (this.finished) return false;
    this.finished = true;
    return true;
  }
}

@Component
export struct DynamicSplash {
  splash: LaunchSplash = { path: '', seconds: 0, background: '', link: '' };
  @Prop bottomInset: number = 0;
  onDone: () => void = () => {};
  onHideWeek: () => Promise<void> = async () => {};
  onInvalid: () => void = () => {};
  onOpenLink: () => void = () => {};
  @State private seconds: number = -1;
  @State private hiding: boolean = false;
  private clock: SplashCountdown = new SplashCountdown();
  private timer: number = -1;
  private loadTimeout: number = -1;
  private active: boolean = false;

  aboutToAppear(): void {
    this.active = true;
    this.loadTimeout = setTimeout(() => this.finish(), 5000);
  }

  aboutToDisappear(): void {
    this.active = false;
    this.clearTimers();
  }

  private clearTimers(): void {
    if (this.timer >= 0) clearInterval(this.timer);
    if (this.loadTimeout >= 0) clearTimeout(this.loadTimeout);
    this.timer = -1;
    this.loadTimeout = -1;
  }

  private finish(broken: boolean = false): void {
    if (!this.active || !this.clock.finish()) return;
    this.clearTimers();
    if (broken) this.onInvalid();
    this.onDone();
  }

  private tick(): void {
    if (!this.active || this.hiding) return;
    this.seconds = this.clock.remaining(Date.now());
    if (this.seconds === 0) this.finish();
  }

  private loaded(): void {
    if (!this.active || this.timer >= 0) return;
    clearTimeout(this.loadTimeout);
    this.loadTimeout = -1;
    this.clock.loaded(this.splash.seconds, Date.now());
    this.timer = setInterval(() => this.tick(), 250);
    this.tick();
  }

  private async hide(): Promise<void> {
    if (this.hiding) return;
    this.hiding = true;
    try {
      await this.onHideWeek();
      if (this.active) {
        this.getUIContext().getPromptAction().showToast({ message: '启动图将会隐藏7天' });
        this.finish();
      }
    } catch {
      if (this.active) this.getUIContext().getPromptAction().showToast({ message: '设置隐藏期限失败，请重试' });
    } finally { this.hiding = false; }
  }

  @Builder
  private pill(hide: boolean) {
    Text(hide ? '隐藏' : (this.seconds > 0 ? '跳 过 ' + this.seconds : '跳 过'))
      .fontSize(13).fontWeight(FontWeight.Medium).fontColor(Color.White).textAlign(TextAlign.Center)
      .fontFeature('tnum').constraintSize({ minWidth: hide ? 64 : 82 }).padding({ left: 16, right: 16, top: 8, bottom: 8 })
      .backgroundColor('#73000000').borderRadius(100).border({ width: 0.5, color: '#40FFFFFF' })
      .id(hide ? 'splash-hide' : 'splash-skip').enabled(!this.hiding)
      .onClick(() => { if (hide) this.hide(); else this.finish(); })
  }

  build() {
    Stack({ alignContent: Alignment.Bottom }) {
      Image(localImage(this.splash.path)).width('100%').height('100%').objectFit(ImageFit.Cover)
        .id('splash-image').onComplete(() => this.loaded())
        .onError(() => this.finish(true))
        .onClick(() => { if (this.splash.link) this.onOpenLink(); })
      Row() {
        this.pill(true)
        Blank()
        this.pill(false)
      }.width('100%').padding({ left: 24, right: 24, bottom: this.bottomInset + 20 })
        .hitTestBehavior(HitTestMode.Transparent)
    }.width('100%').height('100%').backgroundColor(this.splash.background || $r('app.color.background'))
  }
}
