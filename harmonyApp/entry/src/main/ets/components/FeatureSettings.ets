import { SelectOption, SettingItem, SettingsState } from '../model/NativeModels';
import { NativeClient } from '../platform/NativeClient';
import { FeatureKindRequest, FeatureSettingRequest, FeatureShareRequest, FeatureUrlRequest } from './FeatureContracts';
import { FeatureChoiceDialog, FeatureError, FeatureTextDialog, featureError } from './FeatureControls';
import { SettingDateDialog, SettingTimeDialog } from './DateTimeDialogs';
import { ProfilePageHeader } from './ProfileUiControls';
import { dialogWidth } from './DialogLayout';
import { withOpacity } from './AppComponents';

const roundedSettingIcons: Record<string, string> = {
  'bottomBarStyle': 'settings_dock.svg',
  'showTomorrowCourseTime': 'settings_auto_mode.svg',
  'showPoemsTranslate': 'settings_translate.svg',
  'resetPoemsToken': 'settings_refresh.svg',
  'version': 'settings_info.svg',
  'website': 'settings_language.svg',
  'privacy': 'settings_policy.svg',
  'filing': 'settings_verified_user.svg',
  'licenses': 'settings_description.svg',
  'pushId': 'settings_notifications_none.svg',
  'diagnostics': 'settings_bug_report.svg',
  'revokePrivacy': 'settings_restart_alt.svg'
};

// ic_poems 为纯描边路径，ArkUI Image.fillColor 会错误填充开放路径内部，改用单个 Path 放在 Shape 中按 24px viewPort 缩放并自动响应深浅色。
const poemsStrokePath: string = [
  'M9.76 11.07c0.81 1.72 1.62 3.72 2.34 5.99 0.78 2.44 1.28 4.7 1.62 6.69',
  'M3.51 17.74c1.1 -0.77 2.31 -1.55 3.62 -2.32 1.26 -0.75 2.49 -1.41 3.65 -2',
  'M2.79 23.46c-0.1 -0.68 -0.17 -1.51 -0.14 -2.44l0.04 -1.18c0.22 -0.99 1.02 -2.95 1.79 -4.34l1.2 -1.39 0.51 -0.59c0.55 -0.53 0.83 -0.92 0.61 -0.86l-0.29 0.02c-0.21 0.01 -2.01 0.12 -3.08 -1.23 -1.09 -1.36 -0.55 -3.1 -0.44 -3.45 0.51 -1.64 1.85 -2.4 2.15 -2.57',
  'M21.67 17.92c-0.1 0.12 -1.54 1.75 -3.64 1.46 -1.56 -0.22 -2.56 -1.36 -2.99 -2.18 -0.71 -1.34 -0.62 -2.5 -0.62 -2.51 0.07 -0.95 0.03 -1.05 -0.13 -1.58 -0.1 -0.36 -0.36 -1.02 -1.71 -2.22 -0.98 -0.87 -1.85 -1.39 -2.63 -1.9 -2.07 -1.35 -2.22 -1.39 -2.93 -1.9 -0.76 -0.53 -1.83 -1.36 -3.04 -2.55l0.22 -1.16 0.27 -0.27c0.4 -0.4 1.18 -0.35 2.72 -0.24 0.58 0.04 0.85 0.09 1.11 -0.1 0.37 -0.27 0.29 -0.7 0.73 -1.17 0 0 0.27 -0.29 0.78 -0.49 1.2 -0.48 3.63 0.43 4.13 2.04 0.19 0.62 -0.13 1.54 -0.79 3.36 -0.39 1.08 -0.77 1.97 -1.05 2.6l0.16 -0.06c0.29 -0.1 1.16 -0.39 1.92 -0.64h0.59c0.9 -0.02 1.95 0.45 2.53 1.25 0.73 1 0.25 1.88 1.05 2.53 0.47 0.39 1.08 0.44 1.43 0.41 1.28 -0.12 2.47 -1.77 2.79 -4.12'
].join(' ');

interface SettingGroup {
  title: string;
  items: SettingItem[];
}

interface SettingUpdateResult {
  message: string;
}

interface TeamMember {
  title: string;
  subtitle: string;
  icon: string;
}

interface TeamMembersResult {
  items: TeamMember[];
}

interface TestCrashRequest {
  confirmed: boolean;
}

const teamTitle: string = '西瓜课表团队出品';

@Component
export struct FeatureSettings {
  client: NativeClient | undefined = undefined;
  @Prop navigationInset: number = 0;
  @Prop @Watch('routeChanged') route: string = 'settings';
  onBack: () => void = () => {};
  onChanged: () => void = () => {};
  onNavigate: (route: string) => void = () => {};
  @State private items: SettingItem[] = [];
  @State private teamMembers: TeamMember[] = [];
  @State private failedTeamIcons: string[] = [];
  @State private loading: boolean = false;
  @State private busyKey: string = '';
  @StorageProp('pushRegistrationRevision') @Watch('refreshPushId') private pushRegistrationRevision: number = 0;
  @State private switchRevision: number = 0;
  @State private error: string = '';
  private active: boolean = false;
  private epoch: number = 0;
  private teamEpoch: number = 0;
  private dialog?: CustomDialogController;

  aboutToAppear(): void { this.active = true; this.openPage(); }
  aboutToDisappear(): void { this.active = false; this.epoch++; this.teamEpoch++; this.dialog?.close(); }

  private routeChanged(): void {
    this.dialog?.close();
    this.busyKey = '';
    if (this.active) { this.items = []; this.openPage(); }
  }

  private openPage(): void {
    const current = ++this.teamEpoch;
    this.teamMembers = [];
    this.failedTeamIcons = [];
    this.load();
    if (this.route === 'settings') this.loadTeam(current);
  }

  private async loadTeam(current: number): Promise<void> {
    try {
      const result = JSON.parse(await this.client!.request('teamMembers')) as TeamMembersResult;
      if (this.active && current === this.teamEpoch && Array.isArray(result?.items)) {
        this.teamMembers = result.items;
      }
    } catch {
      // 团队资料不可用时省略此组，其他设置仍可操作。
    }
  }

  private async load(): Promise<void> {
    const current = ++this.epoch;
    const pushRevision = this.pushRegistrationRevision;
    this.loading = true;
    this.error = '';
    const request: FeatureKindRequest = { kind: this.route };
    try {
      const result = JSON.parse(await this.client!.request('settings', request)) as SettingsState;
      if (this.active && current === this.epoch) this.items = result.items;
    } catch (error) {
      if (this.active && current === this.epoch) this.error = featureError(error as Error);
    } finally {
      if (this.active && current === this.epoch) {
        this.loading = false;
        if (pushRevision !== this.pushRegistrationRevision) this.refreshPushId();
      }
    }
  }

  private async refreshPushId(): Promise<void> {
    if (!this.active || this.route !== 'settings' || this.loading) return;
    const current = this.epoch;
    const revision = this.pushRegistrationRevision;
    try {
      const request: FeatureKindRequest = { kind: 'settings' };
      const result = JSON.parse(await this.client!.request('settings', request)) as SettingsState;
      if (!this.active || current !== this.epoch || revision !== this.pushRegistrationRevision) return;
      const pushId = result.items.find((item: SettingItem) => item.key === 'pushId');
      if (pushId !== undefined) this.items = this.items.map((item: SettingItem) => item.key === 'pushId' ? pushId : item);
    } catch (error) {
      if (this.active && current === this.epoch && revision === this.pushRegistrationRevision) this.error = featureError(error as Error);
    }
  }

  private async update(key: string, value: string, successMessage: string = ''): Promise<void> {
    if (this.busyKey.length > 0 || !this.active) return;
    this.busyKey = key;
    this.error = '';
    const current = this.epoch;
    const request: FeatureSettingRequest = { key: key, value: value };
    try {
      const previous = this.items.find((item: SettingItem) => item.key === key)?.value;
      const enablingReminder = ((key === 'notifyCourse' || key === 'notifyExam') && value === 'true' && previous === 'false') ||
        (key === 'notifyTime' && value.length > 0 && previous === '' &&
          this.items.some((item: SettingItem) => (item.key === 'notifyCourse' || item.key === 'notifyExam') && item.value === 'true'));
      const response = await this.client!.request('setSetting', request, enablingReminder);
      if (!this.active || current !== this.epoch) return;
      const result = JSON.parse(response) as SettingUpdateResult | null;
      const message = result?.message || successMessage;
      if (message) this.getUIContext().getPromptAction().showToast({ message: message });
      if (key === 'debugMode' && value === 'false') {
        this.items = this.items.filter((item: SettingItem) => item.group !== '开发者选项');
      }
      this.onChanged();
      if (key === 'revokePrivacy') return;
      this.busyKey = '';
      await this.load();
    } catch (error) {
      if (this.active && current === this.epoch) {
        this.error = featureError(error as Error);
        this.busyKey = '';
        this.switchRevision++;
        if (key === 'notifyCourse' || key === 'notifyExam' || key === 'notifyTime') {
          this.getUIContext().getPromptAction().showToast({ message: this.error });
        }
      }
    }
  }

  private groups(): SettingGroup[] {
    const groups: SettingGroup[] = [];
    this.items.forEach((item: SettingItem) => {
      const previous = groups[groups.length - 1];
      if (previous !== undefined && previous.title === item.group) previous.items.push(item);
      else groups.push({ title: item.group, items: [item] });
    });
    const about = groups.findIndex((group: SettingGroup) => group.title === '关于与支持');
    if (about >= 0 && this.teamMembers.length > 0) {
      groups.splice(about + 1, 0, { title: teamTitle, items: [] });
    }
    return groups;
  }

  private summary(item: SettingItem): string {
    if (item.summary.length > 0) return item.summary;
    if (item.type === 'select') return item.options.find((option: SelectOption) => option.value === item.value)?.label || item.value;
    if (item.type === 'date' || item.type === 'time' || item.type === 'text' || item.type === 'number') return item.value;
    return '';
  }

  private async navigate(item: SettingItem): Promise<void> {
    const route = item.route ?? '';
    if (!route) return;
    if (/^https?:\/\//.test(route)) {
      const request: FeatureUrlRequest = { url: route };
      try { await this.client!.request('openUrl', request); }
      catch (error) { if (this.active) this.error = featureError(error as Error); }
    } else this.onNavigate(route);
  }

  private async runAction(key: string, action: string, payload: Object = new Object(), success: string = ''): Promise<void> {
    this.busyKey = key;
    this.error = '';
    const current = this.epoch;
    try {
      await this.client!.request(action, payload);
      if (this.active && current === this.epoch && success) {
        this.getUIContext().getPromptAction().showToast({ message: success });
      }
    } catch (error) {
      if (this.active && current === this.epoch) {
        this.error = featureError(error as Error);
        this.getUIContext().getPromptAction().showToast({ message: this.error });
      }
    } finally {
      if (this.active && current === this.epoch) this.busyKey = '';
    }
  }

  private edit(item: SettingItem): void {
    if (this.busyKey.length > 0 || this.loading || item.enabled === false) return;
    if (item.type === 'navigate' || item.type === 'switchNavigation') { this.navigate(item); return; }
    if (item.type === 'toggle') { this.update(item.key, (item.value !== 'true').toString()); return; }
    if (item.type === 'info') {
      if (item.key === 'featurePullTimes') this.load();
      return;
    }
    if (item.key === 'diagnostics') { this.runAction(item.key, 'reportLog'); return; }
    if (item.key === 'pushId') {
      if (!item.value) {
        this.getUIContext().getPromptAction().showToast({ message: item.summary || '暂无推送注册 ID' });
        this.refreshPushId();
      } else {
        const request: FeatureShareRequest = { text: item.value };
        this.runAction(item.key, 'copyText', request, '已复制推送注册 ID');
      }
      return;
    }
    if (item.key === 'testPush') {
      this.runAction(item.key, 'testPush', new Object(), '测试请求已发送，请等待服务端推送（1分钟后、10分钟后）');
      return;
    }
    if (item.key === 'copyDeviceId') {
      this.runAction(item.key, 'copyDeviceId', new Object(), '已复制设备 ID');
      return;
    }
    if (item.key === 'testCrash') {
      const current = this.epoch;
      this.getUIContext().showAlertDialog({
        width: dialogWidth(this.getUIContext()), alignment: DialogAlignment.Center,
        title: item.title, message: '应用将立即崩溃并退出，确认触发测试崩溃吗？',
        primaryButton: { value: '取消', action: () => {} },
        secondaryButton: { value: '确认崩溃', fontColor: $r('app.color.danger'), action: () => {
          if (!this.active || current !== this.epoch || this.busyKey.length > 0) return;
          const request: TestCrashRequest = { confirmed: true };
          this.runAction(item.key, 'testCrash', request);
        } }
      });
      return;
    }
    if (item.type === 'action') {
      let message = item.summary || '确定执行此操作吗？';
      let confirm = '确定';
      let success = '';
      if (item.key === 'resetBackground') {
        message = '确认恢复启动图展示，并清除当前已设置的自定义课表背景图吗？';
        confirm = '确认重置';
        success = '已重置启动图与背景设置';
      } else if (item.key === 'resetPoemsToken') {
        message = '确认清除当前今日诗词的本地缓存凭证吗？重置后需重启应用生效。';
        confirm = '确认重置';
        success = '重置成功，重启应用后生效';
      } else if (item.key === 'revokePrivacy') {
        message = '确认撤销当前隐私政策授权吗？撤销后将返回隐私政策页，重新同意后可继续使用。';
        confirm = '确认撤销';
        success = '已撤销隐私授权';
      }
      this.getUIContext().showAlertDialog({
        width: dialogWidth(this.getUIContext()), alignment: DialogAlignment.Center,
        title: item.title, message: message,
        primaryButton: { value: '取消', action: () => {} },
        secondaryButton: { value: confirm, fontColor: item.key === 'revokePrivacy' ? $r('app.color.danger') : $r('app.color.primary'),
          action: () => this.update(item.key, item.value, success) }
      });
      return;
    }
    this.dialog?.close();
    if (item.key === 'notifyTime') {
      const parts = (item.value || '20:30').split(':');
      const selected = new Date();
      selected.setHours(Number(parts[0]), Number(parts[1]), 0, 0);
      const current = this.epoch;
      this.getUIContext().showTimePickerDialog({
        selected: selected,
        useMilitaryTime: true,
        onAccept: (result: TimePickerResult) => {
          if (!this.active || current !== this.epoch) return;
          const time = result.hour.toString().padStart(2, '0') + ':' + result.minute.toString().padStart(2, '0');
          this.update(item.key, time);
        }
      });
      return;
    }
    if (item.type === 'time') {
      this.dialog = new CustomDialogController({ builder: SettingTimeDialog({ title: '自动切换明日课表时间',
        initialValue: item.value, onConfirm: (value: string) => this.update(item.key, value) }),
        alignment: DialogAlignment.Center, customStyle: true, autoCancel: true });
    } else if (item.type === 'date') {
      this.dialog = new CustomDialogController({ builder: SettingDateDialog({ title: item.title,
        initialValue: item.value, automatic: item.key === 'termStartDate',
        onAutomatic: () => this.update('resetTermStartDate', ''), onConfirm: (value: string) => this.update(item.key, value) }),
        alignment: DialogAlignment.Center, customStyle: true, autoCancel: true });
    } else if (item.type === 'select') {
      this.dialog = new CustomDialogController({ builder: FeatureChoiceDialog({ title: item.title,
        options: item.options, selected: [item.value], onConfirm: (values: string[]) => this.update(item.key, values[0]) }),
        customStyle: true, autoCancel: true });
    } else {
      this.dialog = new CustomDialogController({ builder: FeatureTextDialog({ title: item.title, message: item.summary,
        initialValue: item.value, numeric: item.type === 'number', onConfirm: (value: string) => this.update(item.key, value) }),
        customStyle: true, autoCancel: true });
    }
    this.dialog.open();
  }

  @Builder
  private teamRow(member: TeamMember, index: number) {
    Row({ space: 16 }) {
      Stack() {
        if (member.icon.length > 0 && !this.failedTeamIcons.includes(member.icon)) {
          Image(member.icon).width(36).height(36).borderRadius(18).objectFit(ImageFit.Cover)
            .onError(() => {
              if (this.active && !this.failedTeamIcons.includes(member.icon)) {
                this.failedTeamIcons = this.failedTeamIcons.concat([member.icon]);
              }
            })
        } else {
          Text(member.title.slice(0, 1)).width(36).height(36).borderRadius(18).textAlign(TextAlign.Center)
            .fontSize(16).fontColor($r('app.color.on_primary_container')).backgroundColor($r('app.color.primary_container'))
        }
      }.width(40).height(40).id('setting-team-avatar-' + index).accessibilityText(member.title)
      Column({ space: 4 }) {
        Text(member.title).fontSize(16).fontColor($r('app.color.text_primary')).width('100%')
        Text(member.subtitle).fontSize(12).fontColor($r('app.color.text_secondary')).width('100%')
      }.layoutWeight(1).alignItems(HorizontalAlign.Start)
    }.width('100%').padding({ left: 16, right: 16, top: 12, bottom: 12 }).id('setting-team-member-' + index)
  }

  @Builder
  private settingRow(item: SettingItem) {
    Row({ space: 16 }) {
      Row({ space: 16 }) {
        if (item.icon === 'ic_poems' && roundedSettingIcons[item.key] === undefined) {
          Shape() {
            Path().commands(poemsStrokePath).fill(Color.Transparent)
              .stroke($r('app.color.text_primary')).strokeWidth('1.2px')
              .strokeLineCap(LineCapStyle.Round).strokeLineJoin(LineJoinStyle.Round)
          }.viewPort({ x: '0px', y: '0px', width: '24px', height: '24px' })
            .fill(Color.Transparent).width(24).height(24).accessibilityLevel('no')
        } else if (item.group !== '开发者选项' || item.key === 'revokePrivacy') {
          Image($rawfile(roundedSettingIcons[item.key] ?? ('shared/' + (item.icon || 'ic_settings') + '.svg')))
            .width(24).height(24).fillColor($r('app.color.text_primary')).accessibilityLevel('no')
        }
        Column({ space: 4 }) {
          Text(item.title).fontSize(16).fontColor($r('app.color.text_primary')).width('100%')
          if (this.summary(item).length > 0) {
            Text(this.summary(item)).fontSize(12).fontColor($r('app.color.text_secondary')).width('100%')
          }
        }.layoutWeight(1).alignItems(HorizontalAlign.Start)
      }.layoutWeight(1).padding({ top: 16, bottom: 16 }).onClick(() => this.edit(item))
      if (item.type === 'switchNavigation' || item.type === 'time') {
        Divider().vertical(true).height(32).color($r('app.color.outline'))
      }
      if (this.busyKey === item.key) {
        LoadingProgress().width(28).height(28).color($r('app.color.primary'))
      } else if (item.type === 'toggle' || item.type === 'switchNavigation' || item.type === 'time') {
        Toggle({ type: ToggleType.Switch, isOn: item.type === 'time' ? item.value.length > 0 : item.value === 'true' })
          .id('setting-toggle-' + item.key).selectedColor($r('app.color.primary'))
          .enabled(this.busyKey.length === 0 && !this.loading && item.enabled !== false)
          .onChange((value: boolean) => {
            if (item.type === 'time') {
              if (value && item.value.length === 0) this.edit(item);
              else if (!value && item.value.length > 0) this.update(item.key, '');
              // 时间弹窗取消时，开关以持久化值重新渲染。
              this.switchRevision++;
            } else if (value !== (item.value === 'true')) this.update(item.key, value.toString());
          })
      }
    }.width('100%').padding({ left: 16, right: 16 }).opacity(item.enabled === false ? 0.45 : 1)
      .id('setting-' + item.key)
  }

  build() {
    Column() {
      ProfilePageHeader({ title: this.route === 'classSettings' ? '课程设置' : '软件设置', busy: this.loading,
        onBack: () => this.onBack() })
      List() {
        if (this.error.length > 0) { ListItem() { FeatureError({ message: this.error, onRetry: () => this.load() }) } }
        ForEach(this.groups(), (group: SettingGroup) => {
          ListItem() {
            Column() {
              if (group.title.length > 0) {
                Text(group.title).fontSize(14).fontWeight(600).fontColor($r('app.color.primary')).width('100%')
                  .padding({ left: 8, right: 8, top: 8, bottom: 6 })
              }
              Column() {
                if (group.title === teamTitle) {
                  Column() {
                    ForEach(this.teamMembers, (member: TeamMember, index: number) => { this.teamRow(member, index) },
                      (member: TeamMember, index: number) => index + ':' + JSON.stringify(member))
                  }.width('100%').id('settings-team')
                } else {
                  ForEach(group.items, (item: SettingItem) => { this.settingRow(item) },
                    (item: SettingItem) => item.key + ':' + JSON.stringify(item) + ':' + this.switchRevision)
                }
              }.width('100%').backgroundColor($r('app.color.card')).borderRadius(20).clip(true)
                .border({ width: 0.5, color: withOpacity($r('app.color.outline'), 0.35) })
            }.width('100%').padding({ left: 16, right: 16, top: 6, bottom: 6 })
          }
        }, (group: SettingGroup) => group.title + ':' + JSON.stringify(group.items))
        if (this.loading && this.items.length === 0) {
          ListItem() { Row() { LoadingProgress().width(40).height(40).color($r('app.color.primary')) }
            .height(180).width('100%').justifyContent(FlexAlign.Center) }
        }
      }.layoutWeight(1).width('100%').contentEndOffset(24 + this.navigationInset).scrollBar(BarState.Auto)
    }.width('100%').height('100%').backgroundColor($r('app.color.background'))
  }
}
