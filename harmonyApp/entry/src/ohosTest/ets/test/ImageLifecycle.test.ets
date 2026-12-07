import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

interface AvatarAction { mode: string; value?: string; }
interface Setting { key: string; value: string; }
interface Query { kind: string; }
interface RequestUrl { url: string; }
interface Header { name: string; value: string; }
interface Response { status: number; headers: Header[]; bodyBase64: string; }
interface GalleryItem { id: string; selected: boolean; }
interface Gallery { items: GalleryItem[]; }

function write(path: string, value: string): void {
  const f = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC | fileIo.OpenMode.WRITE_ONLY);
  try { fileIo.writeSync(f.fd, value); } finally { fileIo.closeSync(f); }
}

class ImageServices extends OhosServices {
  picked: string = '';
  downloads: number = 0;
  rejectDownload: boolean = false;
  url: string = 'https://fixture.invalid/gallery.jpg?signature=first';
  async pickImage(kind: string): Promise<string> { return this.picked; }
  async requestHttp(payload: string): Promise<string> {
    const url = (JSON.parse(payload) as RequestUrl).url;
    let body: string;
    if (url.includes('/api/rest/external/background/list')) {
      body = '[{"backgroundId":7,"resourceId":9,"thumbnailUrl":"https://fixture.invalid/thumb","imageUrl":' +
        JSON.stringify(this.url) + '}]';
    } else if (url === this.url) {
      this.downloads++;
      if (this.rejectDownload) throw new Error('Fixture download interrupted');
      body = 'offline image fixture';
    } else { throw new Error('Offline fixture'); }
    const response: Response = { status: 200, headers: [{ name: 'Content-Type', value: url === this.url ? 'image/jpeg' : 'application/json' }],
      bodyBase64: new util.Base64Helper().encodeToStringSync(new util.TextEncoder().encodeInto(body)) };
    return JSON.stringify(response);
  }
  async setColorMode(value: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(payload: string): Promise<string> { return ''; }
  async syncReminders(plan: string): Promise<string> { return ''; }
}

async function withSandbox(run: (files: string, api: NativeRequests, services: ImageServices) => Promise<void>,
  seed?: (files: string) => void): Promise<void> {
  const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
  const root = context.cacheDir + '/image-life-' + util.generateRandomUUID(true);
  const files = root + '/files';
  fileIo.mkdirSync(files + '/stores', true);
  write(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true}}');
  write(files + '/stores/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":"{\\"studentId\\":\\"fixture\\",\\"password\\":\\"\\",\\"token\\":\\"\\",\\"info\\":{\\"studentNo\\":\\"fixture\\",\\"name\\":\\"测试\\",\\"gender\\":\\"UNKNOWN\\",\\"xhuGrade\\":2026,\\"college\\":\\"\\",\\"majorName\\":\\"\\",\\"className\\":\\"\\",\\"majorDirection\\":\\"\\"}}"}}');
  seed?.(files);
  const services = new ImageServices(context);
  const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
  services.setMessageHandler((message: string) => api.receive(message));
  try {
    nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
    nativeApi.updateNetworkState(true);
    await run(files, api, services);
  } finally {
    nativeApi.disposeCore();
    api.dispose();
    services.dispose();
    fileIo.rmdirSync(root);
  }
}

async function avatar(api: NativeRequests, mode: string): Promise<void> {
  const action: AvatarAction = { mode: mode, value: 'boy1' };
  await api.request('avatar', action);
}

async function background(api: NativeRequests, value: string): Promise<void> {
  const action: Setting = { key: 'backgroundImage', value: value };
  await api.request('setSetting', action);
}

async function selected(api: NativeRequests): Promise<string[]> {
  const query: Query = { kind: 'backgrounds' };
  const gallery = JSON.parse(await api.request('query', query)) as Gallery;
  return gallery.items.filter((item: GalleryItem) => item.selected).map((item: GalleryItem) => item.id);
}

export default function imageLifecycleTest(): void {
  describe('ImageLifecycle', () => {
    it('真实桥接替换和重置，两处共用时仅在最后一次解除引用后删除', 0, async () => {
      await withSandbox(async (files, api, services) => {
        const a = files + '/image-' + util.generateRandomUUID(true) + '.jpg';
        const b = files + '/image-' + util.generateRandomUUID(true) + '.heic';
        write(a, 'first');
        write(b, 'second');
        write(files + '/keep.jpg', 'keep');
        services.picked = a;
        await avatar(api, 'pick');
        await api.request('pickBackground');
        services.picked = b;
        await avatar(api, 'pick');
        expect(fileIo.readTextSync(a)).assertEqual('first');
        await avatar(api, 'pick');
        expect(fileIo.readTextSync(b)).assertEqual('second');
        await api.request('pickBackground');
        expect(fileIo.accessSync(a)).assertFalse();
        await background(api, 'default');
        expect(fileIo.readTextSync(b)).assertEqual('second');
        services.picked = '';
        await avatar(api, 'pick');
        expect(fileIo.readTextSync(b)).assertEqual('second');
        await avatar(api, 'builtin');
        expect(fileIo.accessSync(b)).assertFalse();
        write(b, 'replacement');
        services.picked = b;
        await avatar(api, 'pick');
        await avatar(api, 'reset');
        expect(fileIo.accessSync(b)).assertFalse();
        expect(fileIo.readTextSync(files + '/keep.jpg')).assertEqual('keep');
      });
    });

    it('配置写入失败保留原文件，拒绝越界和伪装成图片的目录', 0, async () => {
      await withSandbox(async (files, api, services) => {
        const a = files + '/image-' + util.generateRandomUUID(true) + '.jpg';
        const b = files + '/image-' + util.generateRandomUUID(true) + '.jpg';
        const outside = files + '/../image-' + util.generateRandomUUID(true) + '.jpg';
        write(a, 'active');
        write(b, 'unused');
        write(outside, 'external');
        services.picked = a;
        await api.request('pickBackground');
        services.picked = b;
        const temp = files + '/stores/ConfigStore.json.tmp';
        fileIo.mkdirSync(temp);
        write(temp + '/occupied', 'block atomic configuration write');
        await expect(api.request('pickBackground')).assertPromiseIsRejected();
        fileIo.rmdirSync(temp);
        expect(fileIo.readTextSync(a)).assertEqual('active');
        expect(fileIo.accessSync(b)).assertFalse();
        expect(fileIo.readTextSync(files + '/stores/ConfigStore.json').includes(a)).assertTrue();
        services.picked = outside;
        await expect(avatar(api, 'pick')).assertPromiseIsRejected();
        const fake = files + '/image-' + util.generateRandomUUID(true) + '.jpg';
        fileIo.mkdirSync(fake);
        services.picked = fake;
        await expect(avatar(api, 'pick')).assertPromiseIsRejected();
        expect(fileIo.lstatSync(fake).isDirectory()).assertTrue();
        expect(fileIo.readTextSync(outside)).assertEqual('external');
        const reset: Setting = { key: 'resetBackground', value: '' };
        await api.request('setSetting', reset);
        expect(fileIo.accessSync(a)).assertFalse();
      });
    });

    it('从外部路径或未知文件重置时保留文件，下载失败可安全重试', 0, async () => {
      await withSandbox(async (files, api, services) => {
        const outside = files + '/../image-01234567-89ab-4def-8123-456789abcdef.jpg';
        const keep = files + '/profile.jpg';
        await avatar(api, 'reset');
        expect(fileIo.readTextSync(outside)).assertEqual('private fixture');
        services.rejectDownload = true;
        await expect(background(api, services.url)).assertPromiseIsRejected();
        expect(fileIo.readTextSync(files + '/stores/ConfigStore.json').includes(keep)).assertTrue();
        expect(fileIo.listFileSync(files + '/Pictures/background').length).assertEqual(0);
        services.rejectDownload = false;
        await background(api, services.url);
        expect((await selected(api)).join()).assertEqual('7');
        expect(fileIo.readTextSync(keep)).assertEqual('keep');
      }, (files: string) => {
        const outside = files + '/../image-01234567-89ab-4def-8123-456789abcdef.jpg';
        write(outside, 'private fixture');
        write(files + '/profile.jpg', 'keep');
        write(files + '/stores/ConfigStore.json', '{"customAvatar":{"type":"String","value":' +
          JSON.stringify('file:' + outside) + '},"backgroundImage":{"type":"String","value":' +
          JSON.stringify(files + '/profile.jpg') + '}}');
      });
    });

    it('旧图库保持选中且可迁移，旧路径仍作头像时继续保留', 0, async () => {
      const name = '9b4b8bc9e1de76a7bb80a8f65c41c31d66b244c50262774491264360c13178bd-1700000000000.jpg';
      await withSandbox(async (files, api, services) => {
        const dir = files + '/Pictures/background';
        const old = dir + '/' + name;
        expect((await selected(api)).join()).assertEqual('7');
        await background(api, services.url);
        expect((await selected(api)).join()).assertEqual('7');
        expect(services.downloads).assertEqual(0);
        expect(fileIo.readTextSync(old)).assertEqual('legacy bytes');
        await avatar(api, 'reset');
        expect(fileIo.accessSync(old)).assertFalse();
        const remaining = fileIo.listFileSync(dir);
        expect(remaining.length).assertEqual(1);
        expect(fileIo.readTextSync(dir + '/' + remaining[0])).assertEqual('legacy bytes');
      }, (files: string) => {
        const dir = files + '/Pictures/background';
        fileIo.mkdirSync(dir, true);
        const old = dir + '/' + name;
        write(old, 'legacy bytes');
        write(files + '/stores/ConfigStore.json', '{"backgroundImage":{"type":"String","value":' + JSON.stringify(old) +
          '},"customAvatar":{"type":"String","value":' + JSON.stringify('file:' + old) + '}}');
      });
    });

    it('图库切换及签名链接更新复用已下载的文件并正确显示选中态', 0, async () => {
      await withSandbox(async (files, api, services) => {
        await background(api, services.url);
        const dir = files + '/Pictures/background';
        const names = fileIo.listFileSync(dir);
        expect(names.length).assertEqual(1);
        expect(/^[0-9a-f]{64}\.jpg$/.test(names[0])).assertTrue();
        expect((await selected(api)).join()).assertEqual('7');
        await background(api, 'default');
        expect((await selected(api)).join()).assertEqual('default');
        services.url = 'https://fixture.invalid/gallery.jpg?signature=second';
        // 使用界面持有的条目 ID；此次重新加载列表时，服务端已换了签名链接。
        await background(api, '7');
        expect((await selected(api)).join()).assertEqual('7');
        expect(services.downloads).assertEqual(1);
        expect(fileIo.listFileSync(dir).join()).assertEqual(names[0]);
        expect(fileIo.readTextSync(dir + '/' + names[0])).assertEqual('offline image fixture');
      });
    });
  });
}
