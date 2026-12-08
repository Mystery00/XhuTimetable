import { describe, expect, it } from '@ohos/hypium';
import { profileShareText } from '../../../main/ets/model/ProfileShare';

const expected: string[] = [
  '查课查成绩，我就用西瓜课表~ 下载链接：https://xgkb.mystery0.vip',
  '西瓜子都在用的课表，最方便的学习助手~ 下载链接：https://xgkb.mystery0.vip',
  '西瓜课表，轻松查课，快速查成绩~ 下载链接：https://xgkb.mystery0.vip',
  '西瓜子们的必备神器，下载西瓜课表，追求高效学习~ 下载链接：https://xgkb.mystery0.vip',
  '西瓜课表，移动学习的首选工具，随时随地掌握课程~ 下载链接：https://xgkb.mystery0.vip'
];

export default function profileShareTest(): void {
  describe('ProfileShare', () => {
    it('五个等宽区间分别选中共享端的五条完整分享文案', 0, () => {
      const samples: number[] = [0.1, 0.3, 0.5, 0.7, 0.9];
      const texts = samples.map((sample: number) => profileShareText(sample));
      expect(new Set<string>(texts).size).assertEqual(5);
      texts.forEach((text: string, index: number) => expect(text).assertEqual(expected[index]));
    });

    it('随机值从零到接近一，每个分界点均落入正确区间', 0, () => {
      expect(profileShareText(0)).assertEqual(expected[0]);
      const boundaries: number[] = [0.2, 0.4, 0.6, 0.8];
      boundaries.forEach((value: number, index: number) => {
        expect(profileShareText(value - Number.EPSILON)).assertEqual(expected[index]);
        expect(profileShareText(value)).assertEqual(expected[index + 1]);
      });
      expect(profileShareText(1 - Number.EPSILON)).assertEqual(expected[4]);
    });
  });
}
