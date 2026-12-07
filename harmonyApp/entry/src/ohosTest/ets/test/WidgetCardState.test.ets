import { describe, expect, it } from '@ohos/hypium';
import {
  buildNextCourseData, buildTodayCourseData, buildWeekCourseData, CardCourseRow, CardWeekColumn,
  WidgetSnapshot, WidgetSnapshotDay, WidgetSnapshotItem
} from '../../../main/ets/widget/WidgetStore';

// 北京时间周一零点，UTC 仍为前一周的周日。
const monday = new Date('2026-12-07T00:00:00+08:00');
const nextMonday = new Date('2026-12-14T00:00:00+08:00');

function snapshot(state: string = 'ready'): WidgetSnapshot {
  const dates = ['07', '08', '09', '10', '11', '12', '13'];
  const days = dates.map((date: string): WidgetSnapshotDay => {
    return { date: '2026-12-' + date, week: 14, items: [] };
  });
  return { version: 1, state, generatedAtMillis: monday.getTime(), validUntilMillis: nextMonday.getTime(), days };
}

function addCourse(data: WidgetSnapshot): void {
  const item: WidgetSnapshotItem = {
    title: '数学', location: '一教', startMillis: monday.getTime(), endMillis: monday.getTime() + 3600000,
    startPeriod: 1, endPeriod: 1, colorArgb: 0, timeText: '00:00–01:00', kind: 'course'
  };
  data.days[0].items.push(item);
}

function checkNotice(data: WidgetSnapshot | undefined, now: Date, badge: string, message: string): void {
  const next = buildNextCourseData(data, now);
  const today = buildTodayCourseData(data, now, 2);
  const week = buildWeekCourseData(data, now);
  [next, today, week].forEach((card: Record<string, Object>) => {
    expect(card['weekBadge']).assertEqual(badge);
    expect(card['emptyText']).assertEqual(message);
  });
  expect(next['hasNext']).assertEqual(false);
  expect(next['courseName']).assertEqual('');
  expect((today['items'] as CardCourseRow[]).length).assertEqual(0);
  expect((week['columns'] as CardWeekColumn[]).length).assertEqual(0);
}

export default function widgetCardStateTest(): void {
  describe('WidgetCardState', () => {
    it('无账号优先显示登录引导', 0, () => {
      checkNotice(snapshot('loggedOut'), nextMonday, '未登录', '打开西瓜课表登录账号');
    });
    it('无快照显示待同步', 0, () => {
      checkNotice(undefined, monday, '待同步', '打开西瓜课表同步课程');
    });
    it('不可用快照即使已到期仍提示同步', 0, () => {
      checkNotice(snapshot('unavailable'), nextMonday, '待同步', '打开西瓜课表同步课程');
    });
    it('覆盖完整且无课时保留各卡片的空课表提示', 0, () => {
      const data = snapshot();
      expect(buildNextCourseData(data, monday)['emptyText']).assertEqual('今天没有课程\n享受自由时光');
      expect(buildTodayCourseData(data, monday, 2)['emptyText']).assertEqual('今天没有课程，享受自由时光');
      expect(buildWeekCourseData(data, monday)['emptyText']).assertEqual('本周暂无课程安排');
    });
    it('有效期内有课时三张卡片正常显示', 0, () => {
      const data = snapshot();
      addCourse(data);
      expect(buildNextCourseData(data, monday)['courseName']).assertEqual('数学');
      expect((buildTodayCourseData(data, monday, 2)['items'] as CardCourseRow[])[0].title).assertEqual('数学');
      expect((buildWeekCourseData(data, monday)['columns'] as CardWeekColumn[])[0].slots[0].title)
        .assertEqual('数学\n@一教');
    });
    it('有效期终点及其后一毫秒均隐藏快照中的课程', 0, () => {
      const data = snapshot();
      addCourse(data);
      data.validUntilMillis = monday.getTime() + 1000;
      checkNotice(data, new Date(data.validUntilMillis), '已过期', '课表已过期\n点击打开应用同步');
      checkNotice(data, new Date(data.validUntilMillis + 1), '已过期', '课表已过期\n点击打开应用同步');
    });
    it('跨周后即使有效期未到也不能把旧周当成空课表', 0, () => {
      const data = snapshot();
      data.validUntilMillis = nextMonday.getTime() + 86400000;
      checkNotice(data, nextMonday, '已过期', '课表已过期\n点击打开应用同步');
    });
    it('当日缺失时三张卡片均提示过期', 0, () => {
      const data = snapshot();
      data.days.splice(1, 1);
      checkNotice(data, new Date('2026-12-08T00:00:00+08:00'), '已过期', '课表已过期\n点击打开应用同步');
    });
    it('本周缺一天时周卡提示过期，当日数据仍可显示', 0, () => {
      const data = snapshot();
      addCourse(data);
      data.days.splice(3, 1);
      expect(buildNextCourseData(data, monday)['hasNext']).assertEqual(true);
      expect((buildTodayCourseData(data, monday, 2)['items'] as CardCourseRow[]).length).assertEqual(1);
      const week = buildWeekCourseData(data, monday);
      expect(week['weekBadge']).assertEqual('已过期');
      expect((week['columns'] as CardWeekColumn[]).length).assertEqual(0);
    });
  });
}
