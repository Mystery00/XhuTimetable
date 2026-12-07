import { describe, expect, it } from '@ohos/hypium';
import { calendarConflicts, calendarReminderMinutes, ExportAccount, ExportCalendarRecord, ExportedCalendar, ownsCalendar,
  sameCalendarSelection } from '../../../main/ets/platform/CalendarExportPolicy';

export default function calendarExportTest(): void {
  describe('CalendarExport', () => {
    const account: ExportAccount = { studentId: '123', studentName: '学生', accountName: '123(2026-2027-1)@西瓜课表',
      displayName: '学生(2026-2027-1)@西瓜课表', color: '#397765' };
    const record: ExportCalendarRecord = { id: 17, systemName: 'vip.mystery0.xhu.timetable.hw/test-a', complete: true, account };
    const item: ExportedCalendar = { id: 17, title: account.displayName, count: 2, record };
    it('课程和全天事项均按日程开始时刻提前提醒，关闭时不写提醒', 0, () => {
      const minutes = [5, 30];
      expect(calendarReminderMinutes(true, minutes).join(',')).assertEqual('545,570');
      expect(calendarReminderMinutes(false, minutes).join(',')).assertEqual('5,30');
      expect(calendarReminderMinutes(true, []).length).assertEqual(0);
    });
    it('同时核对系统 ID、内部名和本地账户类型，不认同名个人日历', 0, () => {
      expect(ownsCalendar(record, { id: 17, name: record.systemName, type: 'local' })).assertTrue();
      expect(ownsCalendar(record, { id: 17, name: account.displayName, type: 'local' })).assertFalse();
      expect(ownsCalendar(record, { id: 19, name: record.systemName, type: 'local' })).assertFalse();
      expect(ownsCalendar(record, { id: 17, name: record.systemName, type: 'email' })).assertFalse();
    });
    it('中断创建只能找回预登记的随机账户名', 0, () => {
      const pending: ExportCalendarRecord = { account, id: 0, complete: false, systemName: record.systemName };
      expect(ownsCalendar(pending, { id: 8, name: record.systemName, type: 'local' })).assertTrue();
      expect(ownsCalendar(pending, { id: 8, name: account.accountName, type: 'local' })).assertFalse();
    });
    it('首次导出无需覆盖，同账号旧日历必须显式确认且重命名后仍然识别', 0, () => {
      const renamed: ExportedCalendar = { id: 17, record, title: '我的课表', count: 2 };
      expect(calendarConflicts([], account).length).assertEqual(0);
      const conflicts = calendarConflicts([renamed], account);
      expect(conflicts.length).assertEqual(1);
      expect(sameCalendarSelection(conflicts, [])).assertFalse();
      expect(sameCalendarSelection(conflicts, [item])).assertTrue();
    });
    it('确认后发生替换或新增日历时原确认失效', 0, () => {
      const replacement: ExportCalendarRecord = { id: 17, account, complete: true, systemName: 'another-generation' };
      const changed: ExportedCalendar = { id: 17, record: replacement, title: item.title, count: 2 };
      expect(sameCalendarSelection([changed], [item])).assertFalse();
      expect(sameCalendarSelection([item, changed], [item])).assertFalse();
    });
    it('同名不同学号不能互相覆盖', 0, () => {
      const other: ExportAccount = { studentId: '456', studentName: account.studentName, accountName: '456(2026-2027-1)@西瓜课表',
        displayName: account.displayName, color: account.color };
      let rejected = false;
      try { calendarConflicts([item], other); } catch { rejected = true; }
      expect(rejected).assertTrue();
    });
  });
}
