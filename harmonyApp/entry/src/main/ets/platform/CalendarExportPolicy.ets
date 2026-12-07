export interface ExportAccount {
  studentId: string;
  studentName: string;
  accountName: string;
  displayName: string;
  color: string;
}

export interface ExportCalendarRecord {
  account: ExportAccount;
  systemName: string;
  id: number;
  complete: boolean;
}

export interface SystemCalendarIdentity {
  id: number;
  name: string;
  type: string;
}

export interface ExportedCalendar {
  id: number;
  record: ExportCalendarRecord;
  title: string;
  count: number;
}

export function calendarReminderMinutes(allDay: boolean, minutes: number[]): number[] {
  // CalendarKit 全天提醒以当日 09:00 为基点，导出选项以全天日程的零点为基点。
  return allDay ? minutes.map((m: number) => 9 * 60 + m) : minutes;
}

// 创建前先持久化随机账户名。系统分配 ID 后必须同时匹配 ID、内部名称和类型。
export function ownsCalendar(record: ExportCalendarRecord, live: SystemCalendarIdentity): boolean {
  return live.type === 'local' && live.id > 0 && record.systemName === live.name &&
    (record.id === live.id || (record.id === 0 && !record.complete));
}

export function calendarConflicts(list: ExportedCalendar[], account: ExportAccount): ExportedCalendar[] {
  if (list.some((item: ExportedCalendar) => item.title === account.displayName &&
    item.record.account.accountName !== account.accountName)) {
    throw new Error('另一导出账号使用相同的日历名称，请先在管理列表核对');
  }
  return list.filter((item: ExportedCalendar) => item.record.account.accountName === account.accountName);
}

export function sameCalendarSelection(current: ExportedCalendar[], approved: ExportedCalendar[]): boolean {
  return current.length === approved.length && current.every((item: ExportedCalendar) =>
    approved.some((old: ExportedCalendar) => old.id === item.id && old.record.systemName === item.record.systemName));
}
