import { describe, expect, it } from '@ohos/hypium';
import { detailValue } from '../../../main/ets/components/FeatureContracts';
import { DisplayItem } from '../../../main/ets/model/NativeModels';
import { ScoreListState } from '../../../main/ets/model/ScoreListState';

function score(id: string, value: string, creditGpa: string): DisplayItem {
  return {
    id, title: '数学', subtitle: '必修 · 正常', detail: '', time: '', location: '', color: '',
    status: '', badge: '正常', value, image: '', url: '', fields: [
      { key: 'courseNo', label: '课程编号', value: 'M101' },
      { key: 'teachingClassName', label: '教学班', value: '一班' },
      { key: 'scoreType', label: '成绩性质', value: '正常' },
      { key: 'creditGpa', label: '学分绩点', value: creditGpa }
    ]
  };
}

export default function scoreListStateTest(): void {
  describe('ScoreListState', () => {
    const rows = [score('score:0', '75', '5'), score('score:1', '90', '8'), score('score:2', '75', '6')];
    it('默认、降序、升序再回默认，同分保序且每行保留自己的学分绩点', 0, () => {
      let state = new ScoreListState();
      const orders = ['75/5,90/8,75/6', '90/8,75/5,75/6', '75/5,75/6,90/8', '75/5,90/8,75/6'];
      orders.forEach((order: string) => {
        const values = state.sortedIndexes(rows).map((index: number): string =>
          rows[index].value + '/' + detailValue(rows[index], 'creditGpa'));
        expect(values.join(',')).assertEqual(order);
        state = state.nextSort();
      });
    });
    it('单行收起跟随行键，切换排序再分别展开收起不串行', 0, () => {
      let state = new ScoreListState().toggleRow(rows[0].id);
      for (let i = 0; i < 3; i++) {
        state = state.nextSort();
        expect(state.isExpanded(rows[0].id)).assertEqual(false);
        expect(state.isExpanded(rows[1].id)).assertEqual(true);
      }
      state = state.toggleRow(rows[1].id).toggleRow(rows[0].id);
      expect(state.isExpanded(rows[0].id)).assertEqual(true);
      expect(state.isExpanded(rows[1].id)).assertEqual(false);
    });
    it('全部收起及新查询清除单行例外，新批次保留当前排序与展开偏好', 0, () => {
      let state = new ScoreListState().toggleRow(rows[0].id).nextSort().toggleAll();
      expect(state.isExpanded(rows[0].id)).assertEqual(false);
      expect(state.isExpanded(rows[1].id)).assertEqual(false);
      state = state.toggleRow(rows[1].id).newBatch();
      expect(state.isExpanded(rows[1].id)).assertEqual(false);
      expect(state.sortMode).assertEqual('SCORE_DESC');
      expect(state.toggleAll().isExpanded(rows[0].id)).assertEqual(true);
    });
  });
}
