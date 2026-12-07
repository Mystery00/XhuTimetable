import { abilityAccessCtrl, common, Permissions } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { preferences } from '@kit.ArkData';
import { calendarManager } from '@kit.CalendarKit';
import { calendarConflicts, calendarReminderMinutes, ExportAccount, ExportCalendarRecord, ExportedCalendar, ownsCalendar,
  sameCalendarSelection } from './CalendarExportPolicy';

export interface ExportEvent {
  title: string;
  startTime: number;
  endTime: number;
  location: string;
  description: string;
  isAllDay: boolean;
}

const permissions: Permissions[] = ['ohos.permission.READ_CALENDAR', 'ohos.permission.WRITE_CALENDAR'];

export class CalendarExportService {
  private context: common.UIAbilityContext;
  private static writing: boolean = false;

  constructor(context: common.UIAbilityContext) { this.context = context; }

  granted(): boolean {
    const token = this.context.applicationInfo.accessTokenId;
    const manager = abilityAccessCtrl.createAtManager();
    return permissions.every((permission: Permissions) =>
      manager.checkAccessTokenSync(token, permission) === abilityAccessCtrl.GrantStatus.PERMISSION_GRANTED);
  }

  async requestPermission(): Promise<boolean> {
    await abilityAccessCtrl.createAtManager().requestPermissionsFromUser(this.context, permissions);
    return this.granted();
  }

  private store(): preferences.Preferences {
    return preferences.getPreferencesSync(this.context, { name: 'exported_calendars' });
  }

  private records(): ExportCalendarRecord[] {
    return JSON.parse(this.store().getSync('accounts', '[]') as string) as ExportCalendarRecord[];
  }

  private save(records: ExportCalendarRecord[]): void {
    const store = this.store();
    store.putSync('accounts', JSON.stringify(records));
    store.flushSync();
  }

  private forget(name: string): void {
    this.save(this.records().filter((r: ExportCalendarRecord) => r.systemName !== name));
  }

  private matches(record: ExportCalendarRecord, calendar: calendarManager.Calendar): boolean {
    const account = calendar.getAccount();
    return ownsCalendar(record, { id: calendar.id, name: account.name, type: account.type });
  }

  async list(countEvents: boolean = true): Promise<ExportedCalendar[]> {
    const records = this.records();
    const calendars = await calendarManager.getCalendarManager(this.context).getAllCalendars();
    const result: ExportedCalendar[] = [];
    for (const calendar of calendars) {
      const record = records.find((r: ExportCalendarRecord) => this.matches(r, calendar));
      if (record) {
        const count = countEvents ? (await calendar.getEvents()).length : 0;
        result.push({ id: calendar.id, record, title: calendar.getAccount().displayName || record.account.displayName, count });
      }
    }
    return result;
  }

  private async removeOwned(target: ExportedCalendar): Promise<void> {
    const manager = calendarManager.getCalendarManager(this.context);
    const record = this.records().find((r: ExportCalendarRecord) => r.systemName === target.record.systemName);
    const live = (await manager.getAllCalendars()).find((c: calendarManager.Calendar) => c.id === target.id);
    if (!record || !live || !this.matches(record, live)) throw new Error('日历已变化，请刷新后重试');
    await manager.deleteCalendar(live);
    this.forget(record.systemName);
  }

  async remove(target: ExportedCalendar): Promise<void> {
    if (CalendarExportService.writing) throw new Error('已有日历操作正在进行');
    CalendarExportService.writing = true;
    try { await this.removeOwned(target); } finally { CalendarExportService.writing = false; }
  }

  async write(account: ExportAccount, events: ExportEvent[], reminders: number[], approved: ExportedCalendar[],
    progress: (written: number) => void): Promise<void> {
    if (CalendarExportService.writing) throw new Error('已有日历操作正在进行');
    CalendarExportService.writing = true;
    try {
      const existing = calendarConflicts(await this.list(false), account);
      if (!sameCalendarSelection(existing, approved)) throw new Error('已有日历发生变化，请重新确认导出');
      const manager = calendarManager.getCalendarManager(this.context);
      const records = this.records();
      const record: ExportCalendarRecord = { account, id: 0, complete: false,
        systemName: 'vip.mystery0.xhu.timetable.hw/' + util.generateRandomUUID(true) };
      records.push(record);
      this.save(records);
      let stage = '创建系统日历';
      let calendar: calendarManager.Calendar | undefined;
      try {
        calendar = await manager.createCalendar({ name: record.systemName, type: calendarManager.CalendarType.LOCAL,
          displayName: account.displayName });
        if (!this.matches(record, calendar)) throw new Error('系统日历标识不匹配');
        record.id = calendar.id;
        this.save(records);
        stage = '设置日历颜色和提醒';
        await calendar.setConfig({ color: account.color, enableReminder: reminders.length > 0 });
        stage = '写入日程';
        for (let i = 0; i < events.length; i += 50) {
          const batch = events.slice(i, i + 50).map((e: ExportEvent): calendarManager.Event => ({
            type: calendarManager.EventType.NORMAL, title: e.title, startTime: e.startTime, endTime: e.endTime,
            location: { location: e.location }, description: e.description, isAllDay: e.isAllDay,
            timeZone: 'Asia/Shanghai', reminderTime: calendarReminderMinutes(e.isAllDay, reminders)
          }));
          await calendar.addEvents(batch);
          progress(i + batch.length);
        }
        stage = '核对写入结果';
        if ((await calendar.getEvents()).length !== events.length) {
          throw new Error('系统日历写入数量不一致，已停止覆盖');
        }
        record.complete = true;
        this.save(records);
      } catch (error) {
        if (calendar && this.matches(record, calendar)) {
          await manager.deleteCalendar(calendar);
          this.forget(record.systemName);
        }
        throw new Error(stage + '失败：' + (error as Error).message);
      }
      // 新日历的所有批次写入成功，才移除用户逐项确认的旧日历。
      for (const old of existing) await this.removeOwned(old);
    } finally { CalendarExportService.writing = false; }
  }
}
