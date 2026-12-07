import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

import { mergeFeedbackMessages } from '../../../main/ets/components/FeedbackMessages';
import { DisplayItem, ListResult } from '../../../main/ets/model/NativeModels';

interface Snapshot { state: string; message: string; events: string[]; }
interface Batch { items: DisplayItem[]; adminOnline: boolean; }
interface Frame { contentType: string; content: string; }
interface Query { kind: string; page: number; }
interface Header { name: string; value: string; }
interface Reply { status: number; headers: Header[]; bodyBase64: string; }
interface ReadValue { value: string; }
interface CursorStore { firstFeedbackMessageId: ReadValue; }

function row(id: string, sender: string, body: string, status: string = 'NORMAL', kind: string = 'TEXT'): string {
  // 直接生成协议中的 Long，避免测试端 JavaScript 先舍入。
  return '{"id":' + id + ',"time":1700000000000,"fromUserId":"' + sender +
    '","content":' + JSON.stringify(body) + ',"messageType":"' + kind + '","status":"' + status + '"}';
}
function frame(body: string): string {
  const msg: Frame = { contentType: 'DATA', content: body };
  return JSON.stringify(msg);
}
class FeedbackServices extends OhosServices {
  events: string[] = [];
  state: string = 'CONNECTED';
  history?: string;
  async feedbackSnapshot(payload: string): Promise<string> {
    const snapshot: Snapshot = { state: this.state, message: '', events: this.events };
    this.events = [];
    return JSON.stringify(snapshot);
  }
  async requestHttp(payload: string): Promise<string> {
    if (!(JSON.parse(payload) as Url).url.includes('/api/rest/access/external/pull') || this.history === undefined) {
      throw new Error('History unavailable in fixture');
    }
    const reply: Reply = { status: 200, headers: [{ name: 'Content-Type', value: 'application/json' }],
      bodyBase64: new util.Base64Helper().encodeToStringSync(new util.TextEncoder().encodeInto(this.history)) };
    return JSON.stringify(reply);
  }
  async setColorMode(value: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(value: string): Promise<string> { return ''; }
  async syncReminders(plan: string): Promise<string> { return ''; }
}
interface Url { url: string; }
function write(path: string, value: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
  try { fileIo.writeSync(file.fd, value); } finally { fileIo.closeSync(file); }
}

async function sandbox(run: (api: NativeRequests, services: FeedbackServices, files: string) => Promise<void>): Promise<void> {
  const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
  const root = context.cacheDir + '/feedback-test-' + util.generateRandomUUID(true);
  const files = root + '/files';
  fileIo.mkdirSync(files + '/stores', true);
  write(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true}}');
  write(files + '/stores/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":"{\\"studentId\\":\\"fixture\\",\\"password\\":\\"\\",\\"token\\":\\"\\",\\"info\\":{\\"studentNo\\":\\"fixture\\",\\"name\\":\\"测试\\",\\"gender\\":\\"UNKNOWN\\",\\"xhuGrade\\":2026,\\"college\\":\\"\\",\\"majorName\\":\\"\\",\\"className\\":\\"\\",\\"majorDirection\\":\\"\\"}}"}}');
  const services = new FeedbackServices(context);
  const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
  services.setMessageHandler((message: string) => api.receive(message));
  try {
    nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
    nativeApi.updateNetworkState(true);
    await run(api, services, files);
  } finally { nativeApi.disposeCore(); api.dispose(); services.dispose(); fileIo.rmdirSync(root); }
}

async function history(api: NativeRequests): Promise<DisplayItem[]> {
  const request: Query = { kind: 'feedback', page: 1 };
  return (JSON.parse(await api.request('query', request)) as ListResult).items;
}
async function drain(api: NativeRequests): Promise<Batch> {
  return JSON.parse(await api.request('feedbackStatus')) as Batch;
}
function cursor(files: string): string {
  return String((JSON.parse(fileIo.readTextSync(files + '/stores/CacheStore.json')) as CursorStore).firstFeedbackMessageId.value);
}

export default function feedbackMessagesTest(): void {
  describe('FeedbackMessages', () => {
    it('历史不可用时直接展示入站并推进已读游标', 0, async () => {
      await sandbox(async (api, services, files) => {
        let failed = false;
        try { await history(api); } catch { failed = true; }
        expect(failed).assertTrue();
        services.events = ['pong', frame(row('101', 'admin', '离线历史期间收到回复'))];
        const batch = await drain(api);
        expect(batch.items?.length ?? 0).assertEqual(1);
        expect(batch.items[0].detail).assertEqual('离线历史期间收到回复');
        expect(batch.items[0].status).assertEqual('received');
        expect(cursor(files)).assertEqual('101');
        expect((await drain(api)).items.length).assertEqual(0);
      });
    });
    it('本人回推、重复帧与后到历史按完整消息编号去重排列', 0, async () => {
      await sandbox(async (api, services) => {
        const earlier = row('99', 'admin', '早期历史');
        const mine = row('9007199254740992', 'fixture', '我的回复');
        const reply = row('9007199254740993', 'admin', '稍晚的回复');
        services.events = [frame(reply), frame(mine), frame(reply)];
        const live = mergeFeedbackMessages([], (await drain(api)).items);
        expect(live.length).assertEqual(2);
        expect(live[0].status).assertEqual('sent');
        expect(live[1].detail).assertEqual('稍晚的回复');
        services.history = '[' + earlier + ',' + mine + ']';
        const merged = mergeFeedbackMessages(live, await history(api));
        expect(merged.map((item: DisplayItem) => item.id).join()).assertEqual('99,9007199254740992,9007199254740993');
        expect(mergeFeedbackMessages(merged, live).length).assertEqual(3);
      });
    });
    it('断开前收到的附件仍交付，旧历史不能撤销撤回或倒退游标', 0, async () => {
      await sandbox(async (api, services, files) => {
        const url = 'https://example.invalid/image.png';
        const original = row('321', 'admin', url, 'NORMAL', 'IMAGE');
        services.state = 'DISCONNECTED';
        services.events = [frame(original), frame(row('320', 'admin', url, 'NORMAL', 'FILE'))];
        const batch = await drain(api);
        expect(batch.adminOnline).assertFalse();
        expect(batch.items[0].image).assertEqual(url);
        expect(batch.items[1].url).assertEqual(url);
        services.events = [frame(row('321', 'admin', url, 'RECALL', 'IMAGE'))];
        const recalled = mergeFeedbackMessages(batch.items, (await drain(api)).items);
        services.history = '[' + original + ']';
        const merged = mergeFeedbackMessages(recalled, await history(api));
        expect(merged[1].detail).assertEqual('消息已撤回');
        expect(merged[1].image).assertEqual('');
        services.history = '[' + row('12', 'fixture', '更早的消息') + ']';
        await history(api);
        expect(cursor(files)).assertEqual('321');
      });
    });
  });
}
