import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

const north = 'https://calendar.invalid/north.png?term=1';
const south = 'https://calendar.invalid/south.png?term=1';
const png = 'iVBORw0KGgoAAAANSUhEUgAAAAMAAAAECAIAAADETxJQAAAAE0lEQVR4nGPk9jnLAAZMEAoHCwArXgEspwXQqgAAAABJRU5ErkJggg==';
interface ImageRequest { url: string; }
interface Query { kind: string; }
interface CalendarItem { id: string; image: string; url: string; }
interface CalendarList { items: CalendarItem[]; }
interface Header { name: string; value: string; }
interface Reply { status: number; headers: Header[]; bodyBase64: string; }

function write(path: string, value: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
  try { fileIo.writeSync(file.fd, value); } finally { fileIo.closeSync(file); }
}

class CalendarServices extends OhosServices {
  lists: number = 0;
  images: number = 0;
  online: boolean = true;
  northGate?: Promise<void>;
  corrupt: boolean = false;
  shared: string[] = [];
  async requestHttp(payload: string): Promise<string> {
    const url = (JSON.parse(payload) as ImageRequest).url;
    const isList = url.endsWith('/api/rest/external/calendar/school/list');
    let body = png;
    if (isList) {
      this.lists++;
      const list = '[{"area":"北区","imageUrl":"' + north + '"},{"area":"南区","imageUrl":"' + south + '"}]';
      body = new util.Base64Helper().encodeToStringSync(new util.TextEncoder().encodeInto(list));
    } else if (url === north || url === south) {
      this.images++;
      if (url === north && this.northGate) await this.northGate;
      if (this.corrupt) body = 'bm90IGFuIGltYWdl';
    } else { throw new Error('Unexpected offline fixture URL'); }
    if (!this.online) throw new Error('Unexpected network access while offline');
    const result: Reply = { status: 200, headers: [{ name: 'Content-Type', value: isList ? 'application/json' : 'image/png' }], bodyBase64: body };
    return JSON.stringify(result);
  }
  async shareFiles(value: string): Promise<string> { this.shared = JSON.parse(value) as string[]; return ''; }
  async setColorMode(value: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(value: string): Promise<string> { return ''; }
  async syncReminders(plan: string): Promise<string> { return ''; }
  offline(): void { this.online = false; nativeApi.updateNetworkState(false); }
}

async function sandbox(run: (api: NativeRequests, services: CalendarServices, files: string) => Promise<void>): Promise<void> {
  const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
  const root = context.cacheDir + '/calendar-cache-test-' + util.generateRandomUUID(true);
  const files = root + '/files';
  fileIo.mkdirSync(files + '/stores', true);
  write(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true}}');
  write(files + '/stores/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":"{\\"studentId\\":\\"fixture\\",\\"password\\":\\"\\",\\"token\\":\\"\\",\\"info\\":{\\"studentNo\\":\\"fixture\\",\\"name\\":\\"测试\\",\\"gender\\":\\"UNKNOWN\\",\\"xhuGrade\\":2026,\\"college\\":\\"\\",\\"majorName\\":\\"\\",\\"className\\":\\"\\",\\"majorDirection\\":\\"\\"}}"}}');
  const services = new CalendarServices(context);
  const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
  services.setMessageHandler((message: string) => api.receive(message));
  try {
    nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
    nativeApi.updateNetworkState(true);
    await run(api, services, files);
  } finally { nativeApi.disposeCore(); api.dispose(); services.dispose(); fileIo.rmdirSync(root); }
}

async function query(api: NativeRequests): Promise<CalendarItem[]> {
  const request: Query = { kind: 'schoolCalendar' };
  return (JSON.parse(await api.request('query', request)) as CalendarList).items;
}

async function call(api: NativeRequests, action: string, url: string): Promise<string> {
  const request: ImageRequest = { url: url };
  return api.request(action, request);
}

export default function schoolCalendarCacheTest(): void {
  describe('SchoolCalendarCache', () => {
    it('打开与切换校区后可离线重开、显示、分享同一本地文件', 0, async () => {
      await sandbox(async (api, services, files) => {
        const items = await query(api);
        expect(items[0].image).assertEqual(north);
        const paths: string[] = [];
        for (const item of items) {
          const path = JSON.parse(await call(api, 'cacheSchoolCalendar', item.url)) as string;
          expect(path.startsWith(files + '/Pictures/school-calendar/')).assertTrue();
          expect(fileIo.statSync(path).size > 0).assertTrue();
          paths.push(path);
        }
        expect(paths[0] !== paths[1]).assertTrue();
        expect(fileIo.readTextSync(files + '/stores/CacheStore.json').includes('schoolCalendarList-')).assertTrue();
        services.offline();
        const offline = await query(api);
        expect(offline[0].image).assertEqual(paths[0]);
        expect(offline[1].image).assertEqual(paths[1]);
        for (let i = 0; i < offline.length; i++) {
          await call(api, 'shareSchoolCalendar', offline[i].url);
          expect(services.shared.join()).assertEqual(paths[i]);
        }
        expect(services.lists).assertEqual(1);
        expect(services.images).assertEqual(2);
      });
    });

    it('快速换校区时独立缓存，同校区的并发分享只需一次下载', 0, async () => {
      await sandbox(async (api, services) => {
        await query(api);
        let releaseNorth: () => void = () => {};
        services.northGate = new Promise<void>((resolve) => { releaseNorth = resolve; });
        const first = call(api, 'cacheSchoolCalendar', north);
        let timer = -1;
        try {
          for (let i = 0; i < 100 && services.images === 0; i++) await new Promise<void>((resolve) => setTimeout(resolve, 20));
          expect(services.images).assertEqual(1);
          const second = Promise.all([call(api, 'cacheSchoolCalendar', south), call(api, 'shareSchoolCalendar', south)]);
          const deadline = new Promise<string[]>((_resolve, reject) => {
            timer = setTimeout(() => reject(new Error('Other campus blocked')), 3000);
          });
          const results = await Promise.race([second, deadline]);
          expect(JSON.parse(results[0]) as string).assertEqual(services.shared[0]);
        } finally { clearTimeout(timer); releaseNorth(); await first; }
        expect(services.images).assertEqual(2);
      });
    });

    it('升级时只有旧版分享缓存，未保存清单也能离线分享', 0, async () => {
      await sandbox(async (api, services, files) => {
        const dir = files + '/Pictures/school-calendar/4fcaadb2cd13bd9ab4d18dd021a1f1bda975cb527395dadf2d0d3ea578231465';
        fileIo.mkdirSync(dir, true);
        // 旧版未剥离片段，.png#page 使用默认的 .jpg 后缀。
        const path = dir + '/校历.jpg';
        const f = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY);
        try { fileIo.writeSync(f.fd, new util.Base64Helper().decodeSync(png).buffer); }
        finally { fileIo.closeSync(f); }
        services.offline();
        await call(api, 'shareSchoolCalendar', 'https://calendar.invalid/old.png#page');
        expect(services.shared.join()).assertEqual(path);
        expect(services.lists + services.images).assertEqual(0);
      });
    });

    it('离线未缓存时给出明确提示，且不调用分享和网络', 0, async () => {
      await sandbox(async (api, services) => {
        await query(api);
        services.offline();
        let message = '';
        try { await call(api, 'shareSchoolCalendar', south); } catch (e) { message = (e as Error).message; }
        expect(message.includes('当前离线') && message.includes('尚未缓存')).assertTrue();
        expect(services.shared.length).assertEqual(0);
        expect(services.images).assertEqual(0);
        expect(services.lists).assertEqual(1);
      });
    });

    it('分享拒绝客户端提供的路径、文件 URI、越界及清单外地址', 0, async () => {
      await sandbox(async (api, services, files) => {
        const privateFile = files + '/stores/CacheStore.json';
        for (const input of [privateFile, 'file://' + privateFile, '../ConfigStore.json',
          'https://calendar.invalid/%2e%2e/private', 'https://unknown.invalid/other.png']) {
          await expect(call(api, 'shareSchoolCalendar', input)).assertPromiseIsRejected();
        }
        expect(services.images).assertEqual(0);
        expect(services.shared.length).assertEqual(0);
      });
    });

    it('在线分享可补缓存，损坏图片和中途失败的下载不会当作有效缓存', 0, async () => {
      await sandbox(async (api, services) => {
        await call(api, 'shareSchoolCalendar', north);
        const path = services.shared[0];
        write(path, 'corrupt fixture');
        services.shared = [];
        services.corrupt = true;
        await expect(call(api, 'shareSchoolCalendar', north)).assertPromiseIsRejected();
        expect(services.shared.length).assertEqual(0);
        expect(fileIo.listFileSync(path.substring(0, path.lastIndexOf('/'))).length).assertEqual(1);
        services.corrupt = false;
        await call(api, 'shareSchoolCalendar', north);
        expect(services.shared[0]).assertEqual(path);
        expect(services.images).assertEqual(3);
        expect(services.lists).assertEqual(1);
      });
    });
  });
}
