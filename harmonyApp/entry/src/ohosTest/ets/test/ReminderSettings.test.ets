import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

interface Url { url: string; }
interface Update { key: string; value: string; }
interface Kind { kind: string; }
interface AccountOperation { id: string; operation: string; }
interface Setting { key: string; value: string; }
interface Settings { items: Setting[]; }
interface OwnerValue { value: string; }
interface ReminderCache { harmonyReminderOwner?: OwnerValue; }
interface Reminder { type: string; title: string; content: string; hour: number; minute: number; }
interface Header { name: string; value: string; }
interface Reply { status: number; headers: Header[]; bodyBase64: string; }

class ReminderSettingsServices extends OhosServices {
  allowed: boolean = false;
  permissionRequests: number = 0;
  plans: Reminder[][] = [];
  failNextPublish: boolean = false;
  beforePublish?: () => void;

  async requestReminderPermission(payload: string): Promise<string> {
    this.permissionRequests++;
    return this.allowed.toString();
  }
  async syncReminders(payload: string): Promise<string> {
    const plan = JSON.parse(payload) as Reminder[];
    if (plan.length > 0) this.beforePublish?.();
    if (plan.length > 0 && this.failNextPublish) {
      this.failNextPublish = false;
      throw new Error('Reminder service unavailable');
    }
    this.plans.push(plan);
    return '';
  }
  async requestHttp(payload: string): Promise<string> {
    if (!(JSON.parse(payload) as Url).url.includes('/api/rest/external/exam/list')) throw new Error('Unexpected network access');
    // 以北京时间后天为考试日期，确保一天内任何时刻运行都在七天窗口内。
    const beijing = new Date(Date.now() + 8 * 3600000 + 2 * 86400000);
    const day = beijing.toISOString().slice(0, 10);
    const start = Date.parse(day + 'T09:00:00+08:00');
    const body = '{"current":0,"total":1,"hasNext":false,"items":[{"courseNo":"test","courseName":"离线考试样例",' +
      '"location":"一教","seatNo":"1","examName":"期末","examRegion":"","examDay":"' + day +
      '","examStartTime":"09:00:00","examEndTime":"10:00:00","examStartTimeMills":' + start +
      ',"examEndTimeMills":' + (start + 3600000) + '}]}';
    const reply: Reply = { status: 200, headers: [{ name: 'Content-Type', value: 'application/json' }],
      bodyBase64: new util.Base64Helper().encodeToStringSync(new util.TextEncoder().encodeInto(body)) };
    return JSON.stringify(reply);
  }
  async syncWidgetSnapshot(payload: string): Promise<string> { return ''; }
  async setColorMode(value: string): Promise<string> { return ''; }
}
function write(path: string, value: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
  try { fileIo.writeSync(file.fd, value); } finally { fileIo.closeSync(file); }
}

async function sandbox(run: (api: NativeRequests, services: ReminderSettingsServices, files: string) => Promise<void>): Promise<void> {
  const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
  const root = context.cacheDir + '/reminder-settings-' + util.generateRandomUUID(true);
  const files = root + '/files';
  fileIo.mkdirSync(files + '/stores', true);
  write(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true}}');
  write(files + '/stores/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":"{\\"studentId\\":\\"fixture\\",\\"password\\":\\"\\",\\"token\\":\\"\\",\\"info\\":{\\"studentNo\\":\\"fixture\\",\\"name\\":\\"测试\\",\\"gender\\":\\"UNKNOWN\\",\\"xhuGrade\\":2026,\\"college\\":\\"\\",\\"majorName\\":\\"\\",\\"className\\":\\"\\",\\"majorDirection\\":\\"\\"}}"}}');
  const services = new ReminderSettingsServices(context);
  const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
  services.setMessageHandler((message: string) => api.receive(message));
  try {
    nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
    nativeApi.updateNetworkState(true);
    await run(api, services, files);
  } finally { nativeApi.disposeCore(); api.dispose(); services.dispose(); fileIo.rmdirSync(root); }
}

async function update(api: NativeRequests, key: string, value: string): Promise<string> {
  const request: Update = { key, value };
  return api.request('setSetting', request);
}
async function setting(api: NativeRequests, key: string): Promise<string | undefined> {
  const request: Kind = { kind: 'settings' };
  const page = JSON.parse(await api.request('settings', request)) as Settings;
  return page.items.find((item: Setting) => item.key === key)?.value;
}
export default function reminderSettingsTest(): void {
  describe('ReminderSettings', () => {
    it('拒绝授权保留旧值，接受后配置、次日考试计划与撤销保持一致', 0, async () => {
      await sandbox(async (api, services) => {
        expect(await setting(api, 'notifyTime')).assertEqual('');
        expect(services.permissionRequests).assertEqual(0);
        await update(api, 'notifyCourse', 'false');
        await expect(update(api, 'notifyTime', '20:30')).assertPromiseIsRejected();
        expect(services.permissionRequests).assertEqual(1);
        expect(await setting(api, 'notifyTime')).assertEqual('');
        services.allowed = true;
        await update(api, 'notifyTime', '20:30');
        const plan = services.plans[services.plans.length - 1];
        expect(plan.length).assertEqual(1);
        expect(plan[0].type).assertEqual('exam');
        expect(plan[0].hour).assertEqual(20);
        expect(plan[0].minute).assertEqual(30);
        expect(plan[0].content.includes('离线考试样例')).assertTrue();
        services.failNextPublish = true;
        await expect(update(api, 'notifyTime', '19:45')).assertPromiseIsRejected();
        expect(await setting(api, 'notifyTime')).assertEqual('20:30');
        await update(api, 'notifyExam', 'false');
        expect(services.plans[services.plans.length - 1].length).assertEqual(0);
        expect(services.permissionRequests).assertEqual(2);
      });
    });
    it('首次发布前落盘归属，退出最后账号返回时已提交空计划', 0, async () => {
      await sandbox(async (api, services, files) => {
        services.allowed = true;
        let ownerRecorded = false;
        services.beforePublish = () => {
          const cache = JSON.parse(fileIo.readTextSync(files + '/stores/CacheStore.json')) as ReminderCache;
          ownerRecorded = (cache.harmonyReminderOwner?.value.length ?? 0) > 0;
        };
        await update(api, 'notifyCourse', 'false');
        await update(api, 'notifyTime', '20:30');
        expect(ownerRecorded).assertTrue();
        expect(services.plans[services.plans.length - 1].length).assertEqual(1);
        const logout: AccountOperation = { id: 'fixture', operation: 'logout' };
        await api.request('account', logout);
        expect(services.plans[services.plans.length - 1].length).assertEqual(0);
      });
    });
  });
}
