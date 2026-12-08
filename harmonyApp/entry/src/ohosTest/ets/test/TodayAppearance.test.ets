import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { FeatureKindRequest, FeatureSettingRequest } from '../../../main/ets/components/FeatureContracts';
import { HomeState, SettingItem, SettingsState, TodayWeekDay } from '../../../main/ets/model/NativeModels';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

interface DateRequest { date: string; }
interface AppearanceRequest { values: Record<string, string>; }
interface StoredString { type: string; value: string; }
interface SavedAppearance { todayCourseStyle: string; showTodayWeekStrip: boolean; }

class OfflineAppearanceServices extends OhosServices {
  async requestHttp(payload: string): Promise<string> { throw new Error('Offline fixture'); }
  async setColorMode(value: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(payload: string): Promise<string> { return ''; }
  async syncReminders(payload: string): Promise<string> { return ''; }
}

function write(path: string, value: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
  try { fileIo.writeSync(file.fd, value); } finally { fileIo.closeSync(file); }
}

async function settings(api: NativeRequests): Promise<SettingsState> {
  const kind: FeatureKindRequest = { kind: 'customUi' };
  return JSON.parse(await api.request('settings', kind)) as SettingsState;
}

function setting(page: SettingsState, key: string): string | undefined {
  return page.items.find((row: SettingItem) => row.key === key)?.value;
}

async function save(api: NativeRequests, style: string, strip: boolean): Promise<void> {
  const params: AppearanceRequest = { values: { 'todayCourseStyle': style, 'showTodayWeekStrip': String(strip) } };
  await api.request('saveAppearance', params);
}

async function homeWhen(api: NativeRequests, ready: (state: HomeState) => boolean): Promise<HomeState> {
  for (let i = 0; i < 100; i++) {
    const state = JSON.parse(await api.request('home')) as HomeState;
    if (ready(state)) return state;
    await new Promise<void>((resolve) => setTimeout(resolve, 40));
  }
  throw new Error('Home snapshot did not reach the expected state');
}

async function verifyAppearance(tomorrow: boolean): Promise<void> {
  const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
  const root = context.cacheDir + '/today-appearance-' + util.generateRandomUUID(true);
  const files = root + '/files';
  const stores = files + '/stores';
  fileIo.mkdirSync(stores, true);
  write(stores + '/CacheStore.json', '{"privacy":{"type":"Boolean","value":true},' +
    '"lastSyncCourse":{"type":"String","value":"2099-12-31"}}');
  // 旧版的真实存储结构：CustomUi 是 ConfigStore 中的一个 JSON 字符串。
  const config: Record<string, StoredString> = {};
  config['customUi'] = { type: 'String', value: '{"todayBackgroundAlpha":0.67}' };
  if (tomorrow) config['showTomorrowCourseTime'] = { type: 'String', value: '00:00:00' };
  write(stores + '/ConfigStore.json', JSON.stringify(config));
  const user = '{"studentId":"fixture","password":"","token":"","info":{"studentNo":"fixture","name":"测试",' +
    '"gender":"UNKNOWN","xhuGrade":2026,"college":"","majorName":"","className":"","majorDirection":""}}';
  write(stores + '/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},' +
    '"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":' +
    JSON.stringify(user) + '}}');
  const services = new OfflineAppearanceServices(context);
  const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
  services.setMessageHandler((message: string) => api.receive(message));
  try {
    nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
    nativeApi.updateNetworkState(false);
    const legacy = await settings(api);
    expect(setting(legacy, 'todayCourseStyle')).assertEqual('TIMELINE');
    expect(setting(legacy, 'showTodayWeekStrip')).assertEqual('true');
    expect(Number(setting(legacy, 'todayBackgroundAlpha'))).assertEqual(0.67);

    // 主模型按北京时间判定今日/明日，包含周日跨到新一周的情况。
    const defaultDate = new Date(Date.now() + (8 + (tomorrow ? 24 : 0)) * 3600000).toISOString().slice(0, 10);
    const normal = await homeWhen(api, (s: HomeState) =>
      s.weekDays?.some((day: TodayWeekDay) => day.date === defaultDate && day.isSelected) === true);
    expect(normal.todayCourseStyle).assertEqual('TIMELINE');
    expect(normal.showTodayWeekStrip).assertTrue();
    const other = normal.weekDays!.find((day: TodayWeekDay) => !day.isSelected)!;
    const select: DateRequest = { date: other.date };
    await api.request('todayDate', select);
    const custom = await homeWhen(api, (s: HomeState) => s.customDate === true &&
      s.weekDays?.some((day: TodayWeekDay) => day.date === other.date && day.isSelected) === true);
    expect(custom.title !== normal.title).assertTrue();

    // 仅切换样式须保留选中日期；关掉周历后，日期和标题必须一起复位。
    await save(api, 'CLASSIC', true);
    await homeWhen(api, (s: HomeState) => s.todayCourseStyle === 'CLASSIC' && s.customDate === true &&
      s.title === custom.title && s.showTodayWeekStrip === true);
    await save(api, 'CLASSIC', false);
    const compact = await homeWhen(api, (s: HomeState) => s.customDate === false &&
      s.title === normal.title && s.todayCourseStyle === 'CLASSIC' && s.showTodayWeekStrip === false);
    expect(compact.showTomorrow).assertEqual(tomorrow);
    const reopened = await settings(api);
    expect(setting(reopened, 'todayCourseStyle')).assertEqual('CLASSIC');
    expect(setting(reopened, 'showTodayWeekStrip')).assertEqual('false');
    const stored = JSON.parse(fileIo.readTextSync(stores + '/ConfigStore.json')) as Record<string, StoredString>;
    const persisted = JSON.parse(stored['customUi'].value) as SavedAppearance;
    expect(persisted.todayCourseStyle).assertEqual('CLASSIC');
    expect(persisted.showTodayWeekStrip).assertFalse();

    // 隐藏后的迟到点击不能再锁定历史日期，现代样式也可单独关闭周历条。
    await api.request('todayDate', select);
    // 日期选择由 ViewModel 异步处理。下一次保存可能再次复位，先独立观察迟到点击的结果。
    for (let i = 0; i < 3; i++) {
      await new Promise<void>((resolve) => setTimeout(resolve, 40));
      const unchanged = JSON.parse(await api.request('home')) as HomeState;
      expect(unchanged.customDate).assertFalse();
      expect(unchanged.title).assertEqual(normal.title);
    }
    await save(api, 'TIMELINE', false);
    await homeWhen(api, (s: HomeState) => s.todayCourseStyle === 'TIMELINE' && s.showTodayWeekStrip === false &&
      s.customDate === false && s.title === normal.title);
    const reset: FeatureSettingRequest = { key: 'resetUi', value: '' };
    await api.request('setSetting', reset);
    const restored = await homeWhen(api, (s: HomeState) => s.showTodayWeekStrip === true &&
      s.todayCourseStyle === 'TIMELINE' && s.customDate === false && s.title === normal.title);
    expect(restored.todayOpacity).assertEqual(1);
  } finally {
    nativeApi.disposeCore();
    api.dispose();
    services.dispose();
    fileIo.rmdirSync(root);
  }
}

export default function todayAppearanceTest(): void {
  describe('TodayAppearance', () => {
    it('旧配置使用现代时间轴；关闭周历恢复今日标题，样式和开关独立持久化', 0, async () => {
      await verifyAppearance(false);
    });
    it('启用显示明日课程时，收起周历后恢复明日并可重置外观', 0, async () => {
      await verifyAppearance(true);
    });
  });
}
