import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { StartupSnapshot } from '../../../main/ets/model/NativeModels';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

class StartupServices extends OhosServices {
  online: boolean = false;
  initCount: number = 0;

  async requestHttp(payload: string): Promise<string> {
    const url = (JSON.parse(payload) as StartupHttpRequest).url;
    let body: string;
    if (url.includes('/common/client/init')) {
      this.initCount++;
      await new Promise<void>((resolve) => setTimeout(resolve, 150));
      if (!this.online) throw new Error('Offline fixture');
      body = '{"xhuStartTime":{"startDate":"2026-09-14","nowYear":2026,"nowTerm":1},"splash":[],' +
        '"latestVersion":null,"holiday":{"date":"2026-09-14","isOffDay":false,"name":""},' +
        '"tomorrowHoliday":{"date":"2026-09-15","isOffDay":false,"name":""}}';
    } else if (url.includes('/menu/list')) {
      body = '[]';
    } else throw new Error('Offline fixture');
    const encoded = new util.Base64Helper().encodeToStringSync(new util.TextEncoder().encodeInto(body));
    return '{"status":200,"headers":[{"name":"Content-Type","value":"application/json"}],"bodyBase64":"' + encoded + '"}';
  }

  async syncReminders(payload: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(payload: string): Promise<string> { return ''; }
  async setColorMode(mode: string): Promise<string> { return ''; }
}

interface StartupHttpRequest { url: string; }
interface TermDecision { oldDate: string; newDate: string; customDate: string; sync: boolean; }

function writeStore(path: string, content: string): void {
  const fd = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY);
  try { fileIo.writeSync(fd.fd, content); } finally { fileIo.closeSync(fd); }
}

async function phase(api: NativeRequests, expected: string): Promise<StartupSnapshot> {
  for (let attempt = 0; attempt < 120; attempt++) {
    const state = JSON.parse(await api.request('bootstrap')) as StartupSnapshot;
    if (state.startupPhase === expected) return state;
    await new Promise<void>((resolve) => setTimeout(resolve, 30));
  }
  throw new Error('Startup phase timed out: ' + expected);
}

export default function startupRuntimeTest(): void {
  describe('StartupRuntime', () => {
    it('retriesCloudOnceAndWaitsForMatchingTermDecision', 0, async () => {
      const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
      const root = context.cacheDir + '/startup-' + util.generateRandomUUID(true);
      const files = root + '/files';
      fileIo.mkdirSync(files + '/stores', true);
      writeStore(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true}}');
      writeStore(files + '/stores/ConfigStore.json', '{"termStartDate":{"type":"String","value":"2026-09-07"},' +
        '"termStartDate-custom":{"type":"String","value":"2026-09-21"}}');
      const services = new StartupServices(context);
      const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
      services.setMessageHandler((message: string) => api.receive(message));
      try {
        nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
        nativeApi.updateNetworkState(true);
        const failure = await phase(api, 'error');
        expect((failure.startupError ?? '').length > 0).assertTrue();
        const calls = services.initCount;
        services.online = true;
        await Promise.all([api.request('retryStartup'), api.request('retryStartup')]);
        const ready = await phase(api, 'ready');
        expect(services.initCount).assertEqual(calls + 1);
        expect(ready.startupError).assertEqual('');
        expect(ready.termAlert?.customDate).assertEqual('2026-09-21');
        const decision: TermDecision = { oldDate: '2026-09-07', newDate: '2026-09-14', customDate: '2026-09-28', sync: true };
        let stale = false;
        try { await api.request('termStartDecision', decision); } catch { stale = true; }
        expect(stale).assertTrue();
        expect((await phase(api, 'ready')).termAlert !== undefined).assertTrue();
        decision.customDate = '2026-09-21';
        await api.request('termStartDecision', decision);
        expect((await phase(api, 'ready')).termAlert === undefined).assertTrue();
        expect(fileIo.readTextSync(files + '/stores/ConfigStore.json').includes('termStartDate-custom')).assertFalse();
      } finally {
        nativeApi.disposeCore();
        api.dispose();
        services.dispose();
        fileIo.rmdirSync(root);
      }
    });
  });
}
