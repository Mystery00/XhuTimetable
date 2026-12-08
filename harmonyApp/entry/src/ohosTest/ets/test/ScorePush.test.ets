import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { FeatureSettingRequest } from '../../../main/ets/components/FeatureContracts';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';
import { SettingsState, SettingItem } from '../../../main/ets/model/NativeModels';

interface WireRequest {
  method: string;
  url: string;
  bodyBase64: string;
  headers: Header[];
}

interface Header { name: string; value: string; }
interface Reply { status: number; headers: Header[]; bodyBase64: string; }
interface StartBody { registrationId: string; platform: string; password: string; clientPublicKey: string; }
interface Subscription {
  hasActiveTask: boolean;
  status: string | null;
  expireDate: string | null;
  nextCheckTime: number | null;
  lastCheckTime: number | null;
  lastCheckResult: string | null;
}
interface PrivacyDecision { accepted: boolean; }
interface CopiedText { text: string; }

class ScorePushServices extends OhosServices {
  initCalls: number = 0;
  revocations: number = 0;
  offlineRevoke: boolean = false;
  permission: string = 'DENIED';
  rid: string = '';
  copied: string = '';
  active: boolean = false;
  startErrorBody: string = '';
  starts: StartBody[] = [];
  stops: number = 0;
  keys: number = 0;
  tests: string[] = [];

  async initializePush(payload: string): Promise<string> { this.initCalls++; return ''; }
  async revokePush(payload: string): Promise<string> {
    this.revocations++;
    if (this.offlineRevoke) throw new Error('Push service unavailable');
    return '';
  }
  async requestPushPermission(payload: string): Promise<string> { return this.permission; }
  async getPushRegistrationId(payload: string): Promise<string> { return this.rid; }
  async refreshPushRegistrationId(payload: string): Promise<string> { return this.rid; }
  async copyText(value: string): Promise<string> { this.copied = value; return ''; }
  async syncReminders(payload: string): Promise<string> { return ''; }
  async setColorMode(payload: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(payload: string): Promise<string> { return ''; }

  async requestHttp(payload: string): Promise<string> {
    const req = JSON.parse(payload) as WireRequest;
    if (req.url.includes('/job/')) {
      const token = req.headers.find((header: Header) => header.name.toLowerCase() === 'sessiontoken')?.value;
      if (token !== 'fixture-token') throw new Error('Unexpected session in fixture');
    }
    const path = req.url.split('?')[0];
    const base64 = new util.Base64Helper();
    let body: string;
    let status = 200;
    if (req.method === 'GET' && path.endsWith('/login/publicKey/native')) {
      this.keys++;
      body = '{"publicKey":"MIGbMBAGByqGSM49AgEGBSuBBAAjA4GGAAQAxgdd/rUj4t4KFd5zRrHLuQV68/CsWOynQLbv3yDyVpI6cH035914HnZsYphickVE+JR4LCbLslj4HMEezte7t+sAWDBA5PDYhlwv7mEcc5Y+PE+y9FI/Rj/0eYA2GNOSZkM6ILypP9DYd5sJ97GNNm+bX6Fei3Su3y3wz8U823nScnE=","nonce":"AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="}';
    } else if (req.method === 'POST' && path.endsWith('/job/start')) {
      const json = new util.TextDecoder('utf-8').decodeToString(base64.decodeSync(req.bodyBase64));
      if (this.startErrorBody) {
        status = 409;
        body = this.startErrorBody;
      } else if (req.url.includes('job=auto-score')) {
        this.starts.push(JSON.parse(json) as StartBody);
        this.active = true;
        body = '{"taskId":42,"expireDate":"2027-01-01"}';
      } else if (req.url.includes('job=client-test')) {
        this.tests.push((JSON.parse(json) as StartBody).registrationId);
        body = '';
      } else {
        throw new Error('Unknown job in fixture');
      }
    } else if (req.method === 'GET' && path.endsWith('/job/status') && req.url.includes('job=auto-score')) {
      const state: Subscription = { hasActiveTask: this.active, status: this.active ? 'ACTIVE' : null,
        expireDate: null, nextCheckTime: null, lastCheckTime: null, lastCheckResult: null };
      body = JSON.stringify(state);
    } else if (req.method === 'DELETE' && path.endsWith('/job/stop') && req.url.includes('job=auto-score')) {
      this.stops++;
      this.active = false;
      body = '';
    } else {
      throw new Error('Offline fixture');
    }
    const reply: Reply = { status: status, headers: [{ name: 'Content-Type', value: 'application/json' }],
      bodyBase64: body.length === 0 ? '' : base64.encodeToStringSync(new util.TextEncoder().encodeInto(body)) };
    return JSON.stringify(reply);
  }
}

function write(path: string, value: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
  try { fileIo.writeSync(file.fd, value); } finally { fileIo.closeSync(file); }
}

async function sandbox(consent: boolean, run: (api: NativeRequests, services: ScorePushServices, files: string) => Promise<void>): Promise<void> {
  const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
  const root = context.cacheDir + '/score-push-' + util.generateRandomUUID(true);
  const files = root + '/files';
  fileIo.mkdirSync(files + '/stores', true);
  if (consent) write(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true}}');
  const user = '{"studentId":"fixture","password":"fixture-password","token":"fixture-token","info":' +
    '{"studentNo":"fixture","name":"测试","gender":"UNKNOWN","xhuGrade":2026,"college":"","majorName":"",' +
    '"className":"","majorDirection":""}}';
  write(files + '/stores/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},' +
    '"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":' +
    JSON.stringify(user) + '}}');
  const services = new ScorePushServices(context);
  const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
  services.setMessageHandler((message: string) => api.receive(message));
  try {
    nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
    nativeApi.updateNetworkState(true);
    await run(api, services, files);
  } finally { nativeApi.disposeCore(); api.dispose(); services.dispose(); fileIo.rmdirSync(root); }
}


async function pushRow(api: NativeRequests): Promise<SettingItem | undefined> {
  const page = JSON.parse(await api.request('settings')) as SettingsState;
  return page.items.find((row: SettingItem) => row.key === 'pushId');
}

async function startError(api: NativeRequests): Promise<string> {
  try {
    await api.request('startAutoScore');
    return '';
  } catch (error) {
    return (error as Error).message;
  }
}

export default function scorePushTest(): void {
  describe('ScorePush', () => {
    it('首次启动等待隐私同意，桥接停止推送失败也能撤回授权', 0, async () => {
      await sandbox(false, async (api, services) => {
        await api.request('bootstrap');
        await expect(api.request('startAutoScore')).assertPromiseIsRejected();
        expect(services.initCalls).assertEqual(0);
        const decision: PrivacyDecision = { accepted: true };
        await api.request('privacy', decision);
        await api.request('bootstrap');
        expect(services.initCalls > 0).assertTrue();
        const unlock: FeatureSettingRequest = { key: 'debugMode', value: 'true' };
        const revoke: FeatureSettingRequest = { key: 'revokePrivacy', value: '' };
        await api.request('setSetting', unlock);
        services.offlineRevoke = true;
        await api.request('setSetting', revoke);
        expect(services.revocations).assertEqual(1);
        const initialized = services.initCalls;
        await api.request('bootstrap');
        await expect(api.request('startAutoScore')).assertPromiseIsRejected();
        expect(services.initCalls).assertEqual(initialized);
      });
    });

    it('拒绝通知权限及缺少注册 ID 均不会发起订阅或请求公钥', 0, async () => {
      await sandbox(true, async (api, services) => {
        await api.request('bootstrap');
        expect(services.initCalls > 0).assertTrue();
        services.rid = 'test-device-rid';
        expect(await startError(api)).assertEqual('通知权限未开启，请在系统设置中允许西瓜课表发送通知后重试');
        services.permission = 'GRANTED';
        services.rid = '';
        expect(await startError(api)).assertEqual('尚未获取推送注册 ID，请稍后重试');
        expect((await pushRow(api))?.summary).assertEqual('暂未获取，请稍后重试');
        expect(services.starts.length).assertEqual(0);
        expect(services.keys).assertEqual(0);
      });
    });

    it('共享服务端错误在鸿蒙界面映射，诊断文件保留状态码并过滤敏感正文', 0, async () => {
      await sandbox(true, async (api, services, files) => {
        services.permission = 'GRANTED';
        services.rid = 'private-rid-' + util.generateRandomUUID(true);
        await api.request('bootstrap');
        services.startErrorBody = '{"code":409,"message":"已有进行中的任务，请先取消后再开启"}';
        expect(await startError(api)).assertEqual('已有进行中的任务，请先取消后再开启');
        services.startErrorBody = 'private-response-' + util.generateRandomUUID(true);
        expect(await startError(api)).assertEqual('开启结果未确认，请刷新成绩提醒状态');
        nativeApi.flushLogs();
        const path = files + '/diagnostics/runtime.log';
        let logs = '';
        for (let i = 0; i < 50; i++) {
          if (fileIo.accessSync(path)) logs = fileIo.readTextSync(path);
          if (logs.includes('response http code: 409')) break;
          await new Promise<void>((resolve) => setTimeout(resolve, 50));
        }
        expect(logs.includes('response http code: 409')).assertTrue();
        expect(logs.includes('/job/start')).assertTrue();
        expect(logs.includes(services.rid)).assertFalse();
        expect(logs.includes(services.startErrorBody)).assertFalse();
        expect(logs.includes('fixture-token')).assertFalse();
      });
    });

    it('订阅使用设备返回的 ID、加密口令与 HARMONYOS 平台，支持查询与取消', 0, async () => {
      await sandbox(true, async (api, services) => {
        services.rid = util.generateRandomUUID(true);
        services.permission = 'GRANTED';
        await api.request('startAutoScore');
        expect(services.starts.length).assertEqual(1);
        expect(services.keys).assertEqual(1);
        expect(services.starts[0].registrationId).assertEqual(services.rid);
        expect(services.starts[0].platform).assertEqual('HARMONYOS');
        expect(services.starts[0].password.length > 0 && services.starts[0].clientPublicKey.length > 0).assertTrue();
        expect(services.starts[0].password === 'fixture-password').assertFalse();
        const active = JSON.parse(await api.request('autoScoreStatus')) as Subscription;
        expect(active.hasActiveTask && active.status === 'ACTIVE').assertTrue();
        await api.request('stopAutoScore');
        const stopped = JSON.parse(await api.request('autoScoreStatus')) as Subscription;
        expect(stopped.hasActiveTask).assertFalse();
        expect(services.stops).assertEqual(1);
      });
    });

    it('设置展示和复制当前 ID，开发者推送测试受模式开关保护', 0, async () => {
      await sandbox(true, async (api, services) => {
        services.rid = util.generateRandomUUID(true);
        services.permission = 'GRANTED';
        const row = await pushRow(api);
        expect(row?.value).assertEqual(services.rid);
        expect(row?.summary).assertEqual(services.rid);
        const copy: CopiedText = { text: row!.value };
        await api.request('copyText', copy);
        expect(services.copied).assertEqual(services.rid);
        await expect(api.request('testPush')).assertPromiseIsRejected();
        const enable: FeatureSettingRequest = { key: 'debugMode', value: 'true' };
        await api.request('setSetting', enable);
        await api.request('testPush');
        expect(services.tests.join()).assertEqual(services.rid);
      });
    });
  });
}
