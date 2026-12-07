import { common } from '@kit.AbilityKit';
import { NativeClient } from '../platform/NativeClient';
import { CalendarExportService, ExportEvent } from '../platform/CalendarExportService';
import { calendarConflicts, ExportAccount, ExportedCalendar } from '../platform/CalendarExportPolicy';
import { FeatureEmpty } from './FeatureControls';
import { dialogWidth } from './DialogLayout';
import { ProfilePageHeader } from './ProfileUiControls';
import { bottomSheetOptions, SheetSurface } from './SheetSurface';

interface AccountOptions { selected: string; accounts: ExportAccount[]; }
interface ExportRequest { studentId: string; accountName: string; includeCustomCourse: boolean; includeCustomThing: boolean; }

@Component
export struct ExportCalendarPage {
  client?: NativeClient;
  @Prop navigationInset: number = 0;
  onBack: () => void = () => {};
  registerBackHandler: (handler: (() => boolean) | undefined) => void = () => {};
  private service?: CalendarExportService;
  private active: boolean = false;
  @State private granted: boolean = false;
  @State private entries: ExportedCalendar[] = [];
  @State private accounts: ExportAccount[] = [];
  @State private index: number = 0;
  @State private sheet: boolean = false;
  @State private customCourse: boolean = false;
  @State private customThing: boolean = false;
  @State private remind: boolean = false;
  @State private minutes: number[] = [];
  @State private busy: boolean = false;
  @State private refreshing: boolean = false;
  @State private message: string = '';
  @State private error: string = '';

  aboutToAppear(): void {
    this.active = true;
    this.service = new CalendarExportService(this.getUIContext().getHostContext() as common.UIAbilityContext);
    this.registerBackHandler((): boolean => this.busy);
    this.refresh();
  }
  aboutToDisappear(): void { this.active = false; this.registerBackHandler(undefined); }

  private failed(error: Error): void {
    this.message = '';
    this.error = error.message || '日历操作失败，请检查日历权限后重试';
    this.granted = this.service!.granted();
  }

  private async refresh(request: boolean = false): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    this.error = '';
    try {
      this.granted = request ? await this.service!.requestPermission() : this.service!.granted();
      this.entries = this.granted ? await this.service!.list() : [];
      if (request && !this.granted) this.error = '日历权限未开启，请在系统设置中允许读取和写入日历后重试';
    } catch (e) { this.failed(e as Error); }
    finally { this.busy = false; this.refreshing = false; }
  }

  private async openOptions(): Promise<void> {
    if (this.busy) return;
    this.busy = true;
    this.message = ''; this.error = '';
    try {
      const data = JSON.parse(await this.client!.request('calendarExportOptions')) as AccountOptions;
      if (!this.active) return;
      if (!data.accounts.length) throw new Error('请先登录要导出的账号');
      this.accounts = data.accounts;
      this.index = Math.max(0, data.accounts.findIndex((a: ExportAccount) => a.studentId === data.selected));
      this.customCourse = false; this.customThing = false; this.remind = false; this.minutes = [];
      this.sheet = true;
    } catch (e) { this.failed(e as Error); }
    finally { this.busy = false; }
  }

  private async checkExport(): Promise<void> {
    if (this.busy) return;
    this.busy = true; this.error = '';
    const account = this.accounts[this.index];
    try {
      const conflicts = calendarConflicts(await this.service!.list(false), account);
      if (!this.active || !this.sheet) return;
      if (conflicts.length) {
        this.getUIContext().showAlertDialog({
          width: dialogWidth(this.getUIContext()), alignment: DialogAlignment.Center, title: '已存在同名日历',
          message: '系统日历中已存在「' + conflicts[0].title + '」，继续导出将会删除旧日历及其日程并重新创建，是否继续？',
          primaryButton: { value: '取消', action: () => {} },
          secondaryButton: { value: '确认覆盖', fontColor: $r('app.color.danger'), action: () => { this.write(account, conflicts); } }
        });
      } else {
        await this.exportEvents(account, conflicts);
      }
    } catch (e) { this.failed(e as Error); }
    finally { this.busy = false; }
  }

  private async write(account: ExportAccount, approved: ExportedCalendar[]): Promise<void> {
    if (this.busy || !this.sheet) return;
    this.busy = true;
    try { await this.exportEvents(account, approved); }
    catch (e) { this.failed(e as Error); }
    finally { this.busy = false; }
  }

  private async exportEvents(account: ExportAccount, approved: ExportedCalendar[]): Promise<void> {
    this.error = ''; this.message = '正在获取本学期课程…';
    const request: ExportRequest = { studentId: account.studentId, accountName: account.accountName,
      includeCustomCourse: this.customCourse, includeCustomThing: this.customThing };
    const events = JSON.parse(await this.client!.request('calendarExportEvents', request)) as ExportEvent[];
    if (!this.active) return;
    const reminders = this.remind ? this.minutes.slice() : [];
    this.message = '正在写入系统日历 0/' + events.length;
    await this.service!.write(account, events, reminders, approved, (n: number) => {
      this.message = '正在写入系统日历 ' + n + '/' + events.length;
    });
    this.sheet = false;
    this.message = '已导出 ' + events.length + ' 个日程到系统日历';
    this.entries = await this.service!.list();
  }

  private confirmDelete(item: ExportedCalendar): void {
    this.getUIContext().showAlertDialog({
      width: dialogWidth(this.getUIContext()), alignment: DialogAlignment.Center, title: '删除导出日历', message: '确认删除「' + item.title + '」及其中的 ' + item.count + ' 个日程吗？',
      primaryButton: { value: '取消', action: () => {} },
      secondaryButton: { value: '删除', fontColor: $r('app.color.danger'), action: () => { this.remove(item); } }
    });
  }
  private async remove(item: ExportedCalendar): Promise<void> {
    if (this.busy) return;
    this.busy = true; this.error = ''; this.message = '正在删除导出日历…';
    try {
      await this.service!.remove(item);
      this.message = '已删除导出日历';
      this.entries = await this.service!.list();
    } catch (e) { this.failed(e as Error); }
    finally { this.busy = false; }
  }

  @Builder
  private statusText() {
    if (this.error || this.message) {
      Text(this.error || this.message).fontSize(14)
        .fontColor(this.error ? $r('app.color.danger') : $r('app.color.text_secondary')).padding(12)
    }
  }
  @Builder
  private toggleRow(title: string, selected: boolean, changed: (value: boolean) => void) {
    Row() {
      Text(title).fontSize(15).fontColor($r('app.color.text_primary')).layoutWeight(1)
      Toggle({ type: ToggleType.Switch, isOn: selected }).accessibilityText(title).onChange(changed)
    }.width('100%').height(44)
  }
  @Builder
  private optionsContent() {
    Column({ space: 10 }) {
      Row() {
        Button('×').accessibilityText('关闭').fontSize(22).fontColor($r('app.color.text_secondary')).backgroundColor(Color.Transparent)
          .onClick(() => { this.sheet = false; })
        Text('导出到系统日历').fontSize(17).fontWeight(FontWeight.Bold).fontColor($r('app.color.text_primary')).layoutWeight(1)
        Button('开始导出').id('calendar-start').onClick(() => { this.checkExport(); })
      }.width('100%')
      Row() {
        Text('导出账号').fontSize(15).fontColor($r('app.color.text_primary')).layoutWeight(1)
        Select(this.accounts.map((a: ExportAccount): SelectOption => ({ value: a.studentName + ' (' + a.studentId + ')' })))
          .selected(this.index).value(this.accounts[this.index]?.studentName + ' (' + this.accounts[this.index]?.studentId + ')')
          .onSelect((index: number) => { this.index = index; })
      }.width('100%')
      this.toggleRow('包含自定义课程', this.customCourse, (v: boolean) => { this.customCourse = v; })
      this.toggleRow('包含自定义事项', this.customThing, (v: boolean) => { this.customThing = v; })
      this.toggleRow('课前日程提醒', this.remind, (v: boolean) => {
        this.remind = v;
        if (v && this.minutes.length === 0) this.minutes = [5];
      })
      if (this.remind) {
        Flex({ wrap: FlexWrap.Wrap }) {
          ForEach([5, 10, 15, 20, 30], (m: number) => {
            Button(m + ' 分钟').fontSize(13).margin(2)
              .backgroundColor(this.minutes.includes(m) ? $r('app.color.primary') : $r('app.color.container'))
              .fontColor(this.minutes.includes(m) ? Color.White : $r('app.color.text_primary'))
              .onClick(() => {
                this.minutes = this.minutes.includes(m) ? this.minutes.filter((n: number) => n !== m) : this.minutes.concat(m);
                if (this.minutes.length === 0) this.remind = false;
              })
          }, (m: number) => m.toString())
        }
      }
      this.statusText()
    }.padding({ left: 20, right: 20, bottom: 20 }).enabled(!this.busy)
  }
  @Builder
  private optionsSheet() {
    SheetSurface({ content: () => { this.optionsContent() } })
  }

  build() {
    Column() {
      ProfilePageHeader({ title: '日历导出管理', busy: this.busy, onBack: () => { if (!this.busy) this.onBack(); } })
      if (!this.sheet) { this.statusText() }
      Stack({ alignContent: Alignment.BottomEnd }) {
        Refresh({ refreshing: $$this.refreshing }) {
          if (!this.granted || !this.entries.length) {
            Column({ space: 12 }) {
              FeatureEmpty({ title: this.granted ? '暂无已导出的日历账户' : '需要日历读写权限',
                description: this.granted ? '点击右下角 + 按钮将本学期课程导出至系统日历' : '请允许西瓜课表读取和写入系统日历' })
              if (!this.granted) { Button('授予日历权限').onClick(() => { this.refresh(true); }).enabled(!this.busy) }
            }.width('100%').height('100%').justifyContent(FlexAlign.Center)
          } else {
            List({ space: 10 }) {
              ForEach(this.entries, (item: ExportedCalendar) => {
                ListItem() {
                  Row({ space: 12 }) {
                    Circle({ width: 14, height: 14 }).fill(item.record.account.color)
                    Column({ space: 4 }) {
                      Text(item.title).fontSize(16).fontWeight(FontWeight.Medium).fontColor($r('app.color.text_primary'))
                      Text(item.record.account.studentId + ' · ' + item.count + ' 个日程' + (item.record.complete ? '' : ' · 导出未完成'))
                        .fontSize(13).fontColor($r('app.color.text_secondary'))
                    }.layoutWeight(1).alignItems(HorizontalAlign.Start)
                    Button('删除').fontColor($r('app.color.danger')).backgroundColor(Color.Transparent)
                      .onClick(() => this.confirmDelete(item)).enabled(!this.busy)
                  }.padding(16).width('100%').borderRadius(16).backgroundColor($r('app.color.card'))
                }
              }, (item: ExportedCalendar) => item.id + ':' + item.count + ':' + item.title + ':' + item.record.complete)
            }.padding({ left: 16, right: 16, bottom: 88 }).width('100%').height('100%')
          }
        }.width('100%').height('100%').onRefreshing(() => { this.refresh(); })
        if (this.granted) {
          Button('+').fontSize(26).width(56).height(56).borderRadius(16).margin(16).accessibilityText('导出新日历')
            .id('calendar-add').onClick(() => { this.openOptions(); }).enabled(!this.busy)
        }
      }.layoutWeight(1).width('100%')
    }.width('100%').height('100%').padding({ bottom: this.navigationInset }).backgroundColor($r('app.color.background'))
      .bindSheet($$this.sheet, this.optionsSheet(), bottomSheetOptions((action: DismissSheetAction) => {
        if (!this.busy) action.dismiss();
      }))
  }
}
