import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { FeatureSettingRequest } from '../../../main/ets/components/FeatureContracts';
import { SettingItem, SettingsState } from '../../../main/ets/model/NativeModels';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

interface Member { title: string; subtitle: string; icon: string; }
interface Members { items: Member[]; }
interface Header { name: string; value: string; }
interface HttpRequest { method: string; url: string; headers: Header[]; }
interface CrashDecision { confirmed: boolean; }

class DeveloperSettingsServices extends OhosServices {
  teamBody?: string;
  teamCalls: number = 0;
  requestDeviceId: string = '';
  copied: string = '';
  crashCalls: number = 0;

  async requestHttp(payload: string): Promise<string> {
    const request = JSON.parse(payload) as HttpRequest;
    if (request.method !== 'GET' || !request.url.split('?')[0].endsWith('/api/rest/external/common/team')) {
      throw new Error('Offline fixture');
    }
    this.teamCalls++;
    this.requestDeviceId = request.headers.find((header: Header) => header.name.toLowerCase() === 'deviceid')?.value ?? '';
    if (this.teamBody === undefined) throw new Error('Team unavailable');
    const bytes = new util.TextEncoder().encodeInto(this.teamBody);
    const body = new util.Base64Helper().encodeToStringSync(bytes);
    return '{"status":200,"headers":[{"name":"Content-Type","value":"application/json"}],"bodyBase64":"' + body + '"}';
  }

  async copyText(text: string): Promise<string> {
    const result = await super.copyText(text);
    this.copied = text;
    return result;
  }

  // 模拟终止进程这一平台边界，保留上层开发者开关和二次确认的真实判断。
  async testCrash(payload: string): Promise<string> { this.crashCalls++; return ''; }
  async setColorMode(value: string): Promise<string> { return ''; }
  async syncReminders(value: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(value: string): Promise<string> { return ''; }
  async downloadSplash(value: string): Promise<string> { throw new Error('Offline fixture'); }
}

function writeStore(path: string, data: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY);
  try { fileIo.writeSync(file.fd, data); } finally { fileIo.closeSync(file); }
}

async function sandbox(run: (api: NativeRequests, services: DeveloperSettingsServices) => Promise<void>,
  corruptCache: boolean = false): Promise<void> {
  const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
  const root = context.cacheDir + '/developer-settings-' + util.generateRandomUUID(true);
  const files = root + '/files';
  fileIo.mkdirSync(files + '/stores', true);
  const splashDir = files + '/Pictures/splash';
  const fileName = '6a5b3640ce5770b2e816f2b54e9926f8c19b183c64a2cd720c1bceedfc407d65.jpg';
  fileIo.mkdirSync(splashDir, true);
  writeStore(splashDir + '/' + fileName, 'fixture image');
  writeStore(splashDir + '/unfinished.part', 'partial download');
  const splash = '[{"splashId":7,"imageUrl":"https://fixture.invalid/splash.jpg","backgroundColor":"abcdef",' +
    '"locationUrl":"","showTime":3,"startShowTime":1,"endShowTime":4102444800000}]';
  writeStore(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true},' +
    '"splashList":{"type":"String","value":' + JSON.stringify(corruptCache ? '[' : splash) + '},' +
    '"hideSplashBefore":{"type":"String","value":"2099-12-31"},' +
    '"featurePullLastExecuteTime":{"type":"StringSet","value":' +
    (corruptCache ? '["bad-timestamp"]' : '["1704110400000","1717200000000"]') + '}}');
  const user = '{"studentId":"fixture","password":"","token":"","info":{"studentNo":"fixture","name":"测试",' +
    '"gender":"UNKNOWN","xhuGrade":2026,"college":"","majorName":"","className":"","majorDirection":""}}';
  writeStore(files + '/stores/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},' +
    '"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":' +
    JSON.stringify(user) + '}}');
  const services = new DeveloperSettingsServices(context);
  const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
  services.setMessageHandler((message: string) => api.receive(message));
  try {
    nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
    nativeApi.updateNetworkState(true);
    await run(api, services);
  } finally {
    nativeApi.disposeCore();
    api.dispose();
    services.dispose();
    fileIo.rmdirSync(root);
  }
}

async function settings(api: NativeRequests): Promise<SettingItem[]> {
  return (JSON.parse(await api.request('settings')) as SettingsState).items;
}

async function members(api: NativeRequests): Promise<Member[]> {
  return (JSON.parse(await api.request('teamMembers')) as Members).items;
}

function item(items: SettingItem[], key: string): SettingItem | undefined {
  return items.find((row: SettingItem) => row.key === key);
}

async function debugMode(api: NativeRequests, enabled: boolean): Promise<void> {
  const request: FeatureSettingRequest = { key: 'debugMode', value: String(enabled) };
  await api.request('setSetting', request);
}

export default function developerSettingsTest(): void {
  describe('DeveloperSettings', () => {
    it('团队独立加载，网络失败回退缓存，空名单仍可使用设置', 0, async () => {
      await sandbox(async (api, services) => {
        expect(item(await settings(api), 'nightMode')?.type).assertEqual('select');
        expect(services.teamCalls).assertEqual(0);
        expect((await members(api)).length).assertEqual(0);
        expect(services.teamCalls > 0).assertTrue();
        services.teamBody = '[{"title":"示例成员","subtitle":"界面设计","icon":"https://fixture.invalid/avatar.png"}]';
        const loaded = await members(api);
        expect(loaded.length).assertEqual(1);
        expect(loaded[0].title).assertEqual('示例成员');
        expect(loaded[0].subtitle).assertEqual('界面设计');
        expect(loaded[0].icon).assertEqual('https://fixture.invalid/avatar.png');
        services.teamBody = undefined;
        expect((await members(api))[0]?.title).assertEqual('示例成员');
        services.teamBody = '[]';
        expect((await members(api)).length).assertEqual(0);
        services.teamBody = undefined;
        expect((await members(api)).length).assertEqual(0);
        const calls = services.teamCalls;
        expect(item(await settings(api), 'nightMode')?.type).assertEqual('select');
        expect(services.teamCalls).assertEqual(calls);
      });
    });

    it('开发者模式控制调试信息、复制设备标识及确认崩溃', 0, async () => {
      await sandbox(async (api, services) => {
        const locked = await settings(api);
        for (const key of ['copyDeviceId', 'splashInfo', 'featurePullTimes', 'testCrash']) {
          expect(item(locked, key) === undefined).assertTrue();
        }
        const yes: CrashDecision = { confirmed: true };
        const no: CrashDecision = { confirmed: false };
        await expect(api.request('copyDeviceId')).assertPromiseIsRejected();
        await expect(api.request('testCrash', yes)).assertPromiseIsRejected();
        expect(services.copied).assertEqual('');
        expect(services.crashCalls).assertEqual(0);

        await debugMode(api, true);
        const open = await settings(api);
        expect(item(open, 'splashInfo')?.summary).assertEqual('已缓存 1 张图片，清单 1 项 · 隐藏至 2099年12月31日');
        expect(item(open, 'featurePullTimes')?.summary.includes('2024年06月01日 08时00分00秒\n2024年01月01日 20时00分00秒'))
          .assertTrue();
        expect(item(open, 'testCrash')?.type).assertEqual('action');
        services.teamBody = '[]';
        await members(api);
        const deviceId = services.requestDeviceId;
        expect(/^hmos-[0-9a-f-]{36}$/i.test(deviceId)).assertTrue();
        expect(item(open, 'copyDeviceId')?.summary).assertEqual(deviceId);
        await api.request('copyDeviceId');
        expect(services.copied).assertEqual(deviceId);

        await expect(api.request('testCrash')).assertPromiseIsRejected();
        await expect(api.request('testCrash', no)).assertPromiseIsRejected();
        expect(services.crashCalls).assertEqual(0);
        await api.request('testCrash', yes);
        expect(services.crashCalls).assertEqual(1);
        await debugMode(api, false);
        expect(item(await settings(api), 'copyDeviceId') === undefined).assertTrue();
        await expect(api.request('copyDeviceId')).assertPromiseIsRejected();
        await expect(api.request('testCrash', yes)).assertPromiseIsRejected();
        expect(services.crashCalls).assertEqual(1);
      });
    });

    it('损坏的调试缓存仍可读取其余设置并关闭开发者模式', 0, async () => {
      await sandbox(async (api) => {
        await debugMode(api, true);
        const rows = await settings(api);
        expect(item(rows, 'splashInfo')?.summary.includes('暂时无法读取')).assertTrue();
        expect(item(rows, 'featurePullTimes')?.summary.includes('暂时无法读取')).assertTrue();
        expect(item(rows, 'debugMode')?.value).assertEqual('true');
        expect(item(rows, 'nightMode')?.type).assertEqual('select');
        expect(item(rows, 'copyDeviceId')?.summary.startsWith('hmos-')).assertTrue();
        await debugMode(api, false);
        expect(item(await settings(api), 'debugMode') === undefined).assertTrue();
      }, true);
    });
  });
}
