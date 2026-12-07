import { describe, expect, it } from '@ohos/hypium';
import { buildWeekColumn, CardWeekSlot, WidgetSnapshotItem } from '../../../main/ets/widget/WidgetStore';

function course(title: string, startPeriod: number, endPeriod: number): WidgetSnapshotItem {
  return { title, location: '', startMillis: 0, endMillis: 0, startPeriod, endPeriod,
    colorArgb: 0, timeText: '', kind: 'course' };
}

function checkColumn(courses: WidgetSnapshotItem[], titles: string[], spans: number[]): void {
  const slots = buildWeekColumn(0, courses).slots;
  expect(slots.length).assertEqual(titles.length);
  slots.forEach((slot: CardWeekSlot, index: number) => {
    expect(slot.title).assertEqual(titles[index]);
    expect(slot.step).assertEqual(spans[index]);
    expect(slot.conflictText).assertEqual('');
  });
}

export default function weekCardTest(): void {
  describe('WeekCourseCard', () => {
    it('第十一节的课程之前保留十节空位', 0, () => {
      checkColumn([course('数学', 11, 11)], ['', '数学'], [10, 1]);
    });
    it('跨第十和第十一节的课程占两节', 0, () => {
      checkColumn([course('物理', 10, 11)], ['', '物理'], [9, 2]);
    });
    it('第十和第十一节相邻课程各占一节且无冲突', 0, () => {
      checkColumn([course('数学', 10, 10), course('物理', 11, 11)], ['', '数学', '物理'], [9, 1, 1]);
    });
  });
}
