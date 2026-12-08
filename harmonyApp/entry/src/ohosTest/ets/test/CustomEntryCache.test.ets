import { common } from '@kit.AbilityKit';
import { url, util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { EditorField, EditorState, ListResult } from '../../../main/ets/model/NativeModels';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

const courses = 'customCourses';
const things = 'customThings';
const coursePath = '/api/rest/external/course/custom';
const thingPath = '/api/rest/external/thing/custom';

interface Entry {
  kind: string;
  user: string;
  year: number;
  term: number;
  id: string;
  page: number;
  values?: Record<string, string>;
}

function entry(kind: string, user: string = 'alpha', year: number = 2026, term: number = 1): Entry {
  return { kind, user, year, term, id: '52', page: 3 };
}

interface Header { name: string; value: string; }
interface HttpRequest { method: string; url: string; headers: Header[]; bodyBase64: string; }
interface Reply { status: number; headers: Header[]; bodyBase64: string; }
interface Page { current: number; total: number; hasNext: boolean; items: Object[]; }
interface Course {
  courseId: number; courseName: string; weekStr: string; weekList: number[]; day: string; dayIndex: number;
  startDayTime: number; endDayTime: number; startTime: string; endTime: string; location: string;
  teacher: string; extraData: string[]; createTime: number;
}
interface Thing {
  thingId: number; title: string; location: string; allDay: boolean; startTime: number; endTime: number;
  remark: string; color: string; metadata: string; createTime: number;
}
interface CourseWrite { courseName: string; extraData: string[]; year: number; term: number; }
interface ThingWrite { title: string; metadata: string; }
interface Mutation { method: string; path: string; user: string; id: string; body: string; }
interface AccountChange { operation: string; id: string; }
interface SettingChange { key: string; value: string; }
interface PrivacyDecision { accepted: boolean; }

function courseRow(id: number, scope: string): Course {
  return { courseId: id, courseName: scope + '/' + id, weekStr: '1,2', weekList: [1, 2], day: 'MONDAY',
    dayIndex: 1, startDayTime: 1, endDayTime: 2, startTime: '08:00:00', endTime: '09:40:00',
    location: '旧教室', teacher: '旧教师', extraData: ['来源：蹭课', scope], createTime: 1700000000000 };
}

function thingRow(id: number, user: string): Thing {
  return { thingId: id, title: user + '/' + id, location: '旧地点', allDay: false, startTime: 1700000000000,
    endTime: 1700003600000, remark: '旧备注', color: '#ABCDEF', metadata: '{"owner":"' + user + '"}',
    createTime: 1700000000000 };
}

class EntryServices extends OhosServices {
  pages: number[] = [];
  writes: Mutation[] = [];
  deleted: Set<string> = new Set();
  allowWrites: boolean = true;

  async requestHttp(payload: string): Promise<string> {
    const request = JSON.parse(payload) as HttpRequest;
    const target = new url.URL(request.url);
    const path = target.pathname;
    const user = request.headers.find((h: Header) => h.name.toLowerCase() === 'sessiontoken')?.value ?? '';
    // 首页自动刷新使用其他接口，只有两个管理列表的 GET 参与计数。
    let body: string;
    if (request.method === 'GET' && (path === coursePath + '/list' || path === thingPath + '/list')) {
      const index = Number(target.params.get('index'));
      const size = Number(target.params.get('size'));
      const course = path === coursePath + '/list';
      const scope = user + '/' + target.params.get('year') + '/' + target.params.get('term');
      const base = course ? coursePath : thingPath;
      this.pages.push(index);
      const rows: Object[] = [];
      for (let id = 1; id <= 52; id++) {
        if (!this.deleted.has(base + '/' + user + '/' + id)) {
          rows.push(course ? courseRow(id, scope) : thingRow(id, user));
        }
      }
      const page: Page = { current: index, total: rows.length, hasNext: (index + 1) * size < rows.length,
        items: rows.slice(index * size, (index + 1) * size) };
      body = JSON.stringify(page);
    } else if ((path === coursePath || path === thingPath) && ['PUT', 'POST', 'DELETE'].includes(request.method)) {
      const id = target.params.get('id') ?? '';
      const raw = request.bodyBase64 === '' ? '' :
        new util.TextDecoder('utf-8').decodeToString(new util.Base64Helper().decodeSync(request.bodyBase64));
      this.writes.push({ method: request.method, path, user, id, body: raw });
      if (request.method === 'DELETE' && this.allowWrites) this.deleted.add(path + '/' + user + '/' + id);
      body = this.allowWrites ? 'true' : 'false';
    } else {
      throw new Error('Offline fixture has no response for ' + path);
    }
    const result: Reply = { status: 200, headers: [{ name: 'Content-Type', value: 'application/json' }],
      bodyBase64: new util.Base64Helper().encodeToStringSync(new util.TextEncoder().encodeInto(body)) };
    return JSON.stringify(result);
  }

  async syncReminders(payload: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(payload: string): Promise<string> { return ''; }
  async setColorMode(payload: string): Promise<string> { return ''; }
}

function writeStore(path: string, value: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY);
  try { fileIo.writeSync(file.fd, value); } finally { fileIo.closeSync(file); }
}

function userStoreEntry(id: string): string {
  const data = '{"studentId":"' + id + '","password":"","token":"' + id + '","info":{"studentNo":"' + id +
    '","name":"测试","gender":"UNKNOWN","xhuGrade":2026,"college":"","majorName":"","className":"","majorDirection":""}}';
  return '"user_' + id + '":{"type":"String","value":' + JSON.stringify(data) + '}';
}

async function sandbox(run: (api: NativeRequests, services: EntryServices) => Promise<void>): Promise<void> {
  const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
  const root = context.cacheDir + '/custom-entry-' + util.generateRandomUUID(true);
  const stores = root + '/files/stores';
  fileIo.mkdirSync(stores, true);
  writeStore(stores + '/CacheStore.json', '{"privacy":{"type":"Boolean","value":true}}');
  writeStore(stores + '/UserStore.json', '{"mainUser":{"type":"String","value":"alpha"},' +
    '"loggedUserList":{"type":"StringSet","value":["alpha","beta"]},' +
    userStoreEntry('alpha') + ',' + userStoreEntry('beta') + '}');
  const services = new EntryServices(context);
  const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
  services.setMessageHandler((message: string) => api.receive(message));
  try {
    nativeApi.initializeCore(root + '/files', root + '/cache', services.getAppInfo(), services);
    nativeApi.updateNetworkState(true);
    await run(api, services);
  } finally { nativeApi.disposeCore(); api.dispose(); services.dispose(); fileIo.rmdirSync(root); }
}

async function page(api: NativeRequests, target: Entry): Promise<ListResult> {
  return JSON.parse(await api.request('query', target)) as ListResult;
}

async function editor(api: NativeRequests, target: Entry): Promise<Record<string, string>> {
  const model = JSON.parse(await api.request('editor', target)) as EditorState;
  const values: Record<string, string> = {};
  model.fields.forEach((field: EditorField) => { values[field.key] = field.value; });
  return values;
}

function verifyWrite(write: Mutation, target: Entry, method: string): void {
  expect(write.method).assertEqual(method);
  expect(write.user).assertEqual(target.user);
  expect(write.path).assertEqual(target.kind === courses ? coursePath : thingPath);
  expect(write.id).assertEqual(target.id);
}

export default function customEntryCacheTest(): void {
  describe('CustomEntryCache', () => {
    it('课程第三页编辑、保存、重开和删除共零次额外列表请求，蹭课来源随更新保留', 0, async () => {
      await sandbox(async (api, services) => {
        const target = entry(courses);
        target.page = 1;
        expect((await page(api, target)).hasMore).assertTrue();
        target.page = 3;
        expect((await page(api, target)).items[11].id).assertEqual('52');
        const reads = services.pages.length;
        const values = await editor(api, target);
        expect(values['courseName']).assertEqual('alpha/2026/1/52');
        values['courseName'] = ' 修改后课程 ';
        values['teacher'] = '新教师';
        values['weeks'] = '4,2-3';
        values['day'] = '4';
        values['startPeriod'] = '6';
        values['endPeriod'] = '8';
        values['location'] = '新教室';
        target.values = values;
        await api.request('save', target);
        verifyWrite(services.writes[0], target, 'PUT');
        const body = JSON.parse(services.writes[0].body) as CourseWrite;
        expect(body.extraData.join('|')).assertEqual('来源：蹭课|alpha/2026/1');
        expect(body.courseName).assertEqual('修改后课程');
        expect(body.year).assertEqual(2026);
        expect(body.term).assertEqual(1);
        const reopened = await editor(api, target);
        expect([reopened['courseName'], reopened['teacher'], reopened['weeks'], reopened['day'],
          reopened['startPeriod'], reopened['endPeriod'], reopened['location']].join('|'))
          .assertEqual('修改后课程|新教师|2,3,4|4|6|8|新教室');
        await api.request('delete', target);
        verifyWrite(services.writes[1], target, 'DELETE');
        expect(services.pages.length).assertEqual(reads);
        await expect(api.request('editor', target)).assertPromiseIsRejected();
        expect((await page(api, target)).items.length).assertEqual(11);
      });
    });

    it('事项后页修改保留隐藏元数据，倒计时重开使用已保存时间，删除不重扫', 0, async () => {
      await sandbox(async (api, services) => {
        const target = entry(things);
        expect((await page(api, target)).items[11].title).assertEqual('alpha/52');
        const reads = services.pages.length;
        const values = await editor(api, target);
        values['title'] = ' 新事项 ';
        values['countdown'] = 'true';
        values['startDate'] = '2026-09-14';
        values['startTime'] = '09:15';
        values['location'] = '图书馆';
        values['remark'] = '更新后的备注';
        values['color'] = '#123456';
        target.values = values;
        await api.request('save', target);
        verifyWrite(services.writes[0], target, 'PUT');
        const body = JSON.parse(services.writes[0].body) as ThingWrite;
        const metadata = JSON.parse(body.metadata) as Record<string, string>;
        expect(metadata['owner']).assertEqual('alpha');
        expect(metadata['key_save_as_count_down']).assertEqual('true');
        const reopened = await editor(api, target);
        expect([reopened['title'], reopened['countdown'], reopened['allDay'], reopened['startDate'],
          reopened['startTime'], reopened['endDate'], reopened['endTime'], reopened['location'],
          reopened['remark'], reopened['color']].join('|'))
          .assertEqual('新事项|true|true|2026-09-14|09:15|2026-09-15|09:15|图书馆|更新后的备注|#123456');
        await api.request('delete', target);
        verifyWrite(services.writes[1], target, 'DELETE');
        expect(services.pages.length).assertEqual(reads);
        await expect(api.request('editor', target)).assertPromiseIsRejected();
      });
    });

    it('同号同编号跨年、学期与不同账号互相隔离，事项跨学期仍属于同一账号', 0, async () => {
      await sandbox(async (api, services) => {
        const scopes = [entry(courses), entry(courses, 'alpha', 2025), entry(courses, 'alpha', 2026, 2),
          entry(courses, 'beta'), entry(things), entry(things, 'beta')];
        for (const target of scopes) await page(api, target);
        const reads = services.pages.length;
        const names: string[] = [];
        for (const target of scopes) {
          const values = await editor(api, target);
          names.push(values[target.kind === courses ? 'courseName' : 'title']);
        }
        expect(names.join('|')).assertEqual('alpha/2026/1/52|alpha/2025/1/52|alpha/2026/2/52|beta/2026/1/52|alpha/52|beta/52');
        expect((await editor(api, entry(things, 'alpha', 2025, 2)))['title']).assertEqual('alpha/52');
        expect(services.pages.length).assertEqual(reads);
      });
    });

    it('未加载记录逐页回退，写入失败后可重开原值并重试', 0, async () => {
      await sandbox(async (api, services) => {
        for (const kind of [courses, things]) {
          const target = entry(kind);
          const name = kind === courses ? 'courseName' : 'title';
          services.pages = [];
          const values = await editor(api, target);
          expect(services.pages.length >= 2).assertTrue();
          expect(services.pages[0]).assertEqual(0);
          expect(services.pages[1]).assertEqual(1);
          const reads = services.pages.length;
          const original = values[name];
          values[name] = '被拒绝的修改';
          target.values = values;
          services.allowWrites = false;
          await expect(api.request('save', target)).assertPromiseIsRejected();
          await expect(api.request('delete', target)).assertPromiseIsRejected();
          expect((await editor(api, target))[name]).assertEqual(original);
          services.allowWrites = true;
          await api.request('save', target);
          expect((await editor(api, target))[name]).assertEqual('被拒绝的修改');
          expect(services.pages.length).assertEqual(reads);
        }
      });
    });

    it('切换主账号、撤回再同意隐私授权会重新取数，已退出的账号不能重开原记录', 0, async () => {
      await sandbox(async (api, services) => {
        const alpha = entry(courses);
        const beta = entry(things, 'beta');
        await page(api, alpha);
        await page(api, beta);
        const switchMain: AccountChange = { operation: 'main', id: 'beta' };
        await api.request('account', switchMain);
        services.pages = [];
        expect((await editor(api, alpha))['courseName']).assertEqual('alpha/2026/1/52');
        expect(services.pages.join()).assertEqual('0,1');
        services.pages = [];
        expect((await editor(api, beta))['title']).assertEqual('beta/52');
        expect(services.pages.join()).assertEqual('0,1');

        const enableDebug: SettingChange = { key: 'debugMode', value: 'true' };
        const revoke: SettingChange = { key: 'revokePrivacy', value: '' };
        const accept: PrivacyDecision = { accepted: true };
        await api.request('setSetting', enableDebug);
        await api.request('setSetting', revoke);
        services.pages = [];
        await expect(api.request('editor', beta)).assertPromiseIsRejected();
        expect(services.pages.length).assertEqual(0);
        await api.request('privacy', accept);
        expect((await editor(api, beta))['title']).assertEqual('beta/52');
        expect(services.pages.join()).assertEqual('0,1');

        const logout: AccountChange = { operation: 'logout', id: 'beta' };
        await api.request('account', logout);
        services.pages = [];
        await expect(api.request('editor', beta)).assertPromiseIsRejected();
        expect(services.pages.length).assertEqual(0);
      });
    });

    it('新建课程和事项无需读取旧记录，发送新增请求', 0, async () => {
      await sandbox(async (api, services) => {
        for (const kind of [courses, things]) {
          const target = entry(kind);
          target.id = '';
          const values = await editor(api, target);
          if (kind === courses) {
            values['courseName'] = '新增课程';
            values['weeks'] = '1';
          } else {
            values['title'] = '新增事项';
            values['startDate'] = '2026-09-14'; values['endDate'] = '2026-09-14';
            values['startTime'] = '10:00'; values['endTime'] = '11:00';
          }
          target.values = values;
          await api.request('save', target);
          verifyWrite(services.writes[services.writes.length - 1], target, 'POST');
        }
        expect(services.pages.length).assertEqual(0);
      });
    });
  });
}
