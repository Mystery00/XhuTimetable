import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { LaunchSplash, SplashCountdown } from '../../../main/ets/components/DynamicSplash';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

interface ColdStartup { coldStart: boolean; }
interface StartupResult { startupPhase: string; startupError: string; splash?: LaunchSplash; }
interface BadFile { name: string; }

class OfflineSplashServices extends OhosServices {
  async requestHttp(payload: string): Promise<string> { throw new Error('Offline fixture'); }
  async downloadSplash(payload: string): Promise<string> { throw new Error('Offline fixture'); }
  async setColorMode(value: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(payload: string): Promise<string> { return ''; }
  async syncReminders(plan: string): Promise<string> { return ''; }
}

function writeFixture(path: string, data: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.TRUNC | fileIo.OpenMode.WRITE_ONLY);
  try { fileIo.writeSync(file.fd, data); } finally { fileIo.closeSync(file); }
}

export default function dynamicSplashTest(): void {
  describe('DynamicSplash', () => {
    it('图片就绪前不跳转，重复加载回调不重置倒计时', 0, () => {
      const clock = new SplashCountdown();
      expect(clock.remaining(9999)).assertEqual(-1);
      clock.loaded(3, 10000);
      clock.loaded(3, 10800);
      expect(clock.remaining(10001)).assertEqual(3);
      expect(clock.remaining(12000)).assertEqual(1);
      expect(clock.remaining(13000)).assertEqual(0);
      expect(clock.finish()).assertTrue();
      expect(clock.finish()).assertFalse();
    });

    it('跳过和迟到的倒计时只能结束一次', 0, () => {
      const clock = new SplashCountdown();
      expect(clock.finish()).assertTrue();
      clock.loaded(3, 100);
      expect(clock.remaining(4000)).assertEqual(-1);
      expect(clock.finish()).assertFalse();
    });

    it('离线冷启动区分无缓存、有效缓存、解码失败清理和隐藏期限', 0, async () => {
      const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
      const root = context.cacheDir + '/launch-test-' + util.generateRandomUUID(true);
      const files = root + '/files';
      const dir = files + '/Pictures/splash';
      const name = '6a5b3640ce5770b2e816f2b54e9926f8c19b183c64a2cd720c1bceedfc407d65.jpg';
      fileIo.mkdirSync(files + '/stores', true);
      fileIo.mkdirSync(dir, true);
      const manifest = '[{"splashId":7,"imageUrl":"https://fixture.invalid/splash.jpg","backgroundColor":"123456","locationUrl":"https://fixture.invalid/info","showTime":3,"startShowTime":1,"endShowTime":4102444800000}]';
      writeFixture(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true},"splashList":{"type":"String","value":' + JSON.stringify(manifest) + '}}');
      writeFixture(files + '/stores/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":"{\\"studentId\\":\\"fixture\\",\\"password\\":\\"\\",\\"token\\":\\"\\",\\"info\\":{\\"studentNo\\":\\"fixture\\",\\"name\\":\\"测试\\",\\"gender\\":\\"UNKNOWN\\",\\"xhuGrade\\":2026,\\"college\\":\\"\\",\\"majorName\\":\\"\\",\\"className\\":\\"\\",\\"majorDirection\\":\\"\\"}}"}}');
      const services = new OfflineSplashServices(context);
      const requests = new NativeRequests((message: string) => nativeApi.dispatch(message));
      services.setMessageHandler((message: string) => requests.receive(message));
      const cold: ColdStartup = { coldStart: true };
      try {
        nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
        nativeApi.updateNetworkState(false);
        let missing = JSON.parse(await requests.request('bootstrap', cold)) as StartupResult;
        for (let attempt = 0; missing.startupPhase === 'loading' && attempt < 100; attempt++) {
          await new Promise<void>((resolve) => setTimeout(resolve, 30));
          missing = JSON.parse(await requests.request('bootstrap', cold)) as StartupResult;
        }
        expect(missing.startupPhase).assertEqual('ready');
        expect(missing.startupError.length > 0).assertTrue();
        expect(missing.splash === undefined).assertTrue();
        writeFixture(dir + '/' + name, 'fixture image bytes');
        const hit = JSON.parse(await requests.request('bootstrap', cold)) as StartupResult;
        expect(hit.splash?.path).assertEqual(dir + '/' + name);
        expect(hit.splash?.seconds).assertEqual(3);
        expect(hit.splash?.background).assertEqual('#123456');
        expect(hit.splash?.link).assertEqual('https://fixture.invalid/info');
        const refresh = JSON.parse(await requests.request('bootstrap')) as StartupResult;
        expect(refresh.splash === undefined).assertTrue();
        const bad: BadFile = { name: name };
        await requests.request('discardSplash', bad);
        expect(fileIo.accessSync(dir + '/' + name)).assertFalse();
        writeFixture(dir + '/' + name, 'replacement fixture');
        await requests.request('hideSplash');
        const hidden = JSON.parse(await requests.request('bootstrap', cold)) as StartupResult;
        expect(hidden.splash === undefined).assertTrue();
        expect(fileIo.readTextSync(files + '/stores/CacheStore.json').includes('hideSplashBefore')).assertTrue();
      } finally {
        nativeApi.disposeCore();
        services.dispose();
        requests.dispose();
        fileIo.rmdirSync(root);
      }
    });
  });
}
