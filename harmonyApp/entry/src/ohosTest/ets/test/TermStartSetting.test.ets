import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { FeatureKindRequest, FeatureSettingRequest } from '../../../main/ets/components/FeatureContracts';
import { SettingItem, SettingsState } from '../../../main/ets/model/NativeModels';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

class TermStartServices extends OhosServices {
  async requestHttp(payload: string): Promise<string> { throw new Error('Offline fixture'); }
  async setColorMode(value: string): Promise<string> { return ''; }
  async syncReminders(payload: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(payload: string): Promise<string> { return ''; }
}

function writeStore(path: string, data: string): void {
  const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.TRUNC);
  try { fileIo.writeSync(file.fd, data); } finally { fileIo.closeSync(file); }
}

async function save(api: NativeRequests, key: string, value: string): Promise<string> {
  const request: FeatureSettingRequest = { key, value };
  return api.request('setSetting', request);
}

async function currentDate(api: NativeRequests): Promise<string | undefined> {
  const query: FeatureKindRequest = { kind: 'classSettings' };
  const page = JSON.parse(await api.request('settings', query)) as SettingsState;
  return page.items.find((item: SettingItem) => item.key === 'termStartDate')?.value;
}

export default function termStartSettingTest(): void {
  describe('TermStartSetting', () => {
    it('周三和周日自动调整并提示同一周一，选择周一和恢复云端均无提示', 0, async () => {
      const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
      const root = context.cacheDir + '/term-start-' + util.generateRandomUUID(true);
      const files = root + '/files';
      fileIo.mkdirSync(files + '/stores', true);
      writeStore(files + '/stores/CacheStore.json', '{"privacy":{"type":"Boolean","value":true}}');
      writeStore(files + '/stores/ConfigStore.json', '{"termStartDate":{"type":"String","value":"2026-09-07"}}');
      const user = '{"studentId":"fixture","password":"","token":"","info":{"studentNo":"fixture","name":"测试",' +
        '"gender":"UNKNOWN","xhuGrade":2026,"college":"","majorName":"","className":"","majorDirection":""}}';
      writeStore(files + '/stores/UserStore.json', '{"mainUser":{"type":"String","value":"fixture"},' +
        '"loggedUserList":{"type":"StringSet","value":["fixture"]},"user_fixture":{"type":"String","value":' +
        JSON.stringify(user) + '}}');
      const services = new TermStartServices(context);
      const api = new NativeRequests((message: string) => nativeApi.dispatch(message));
      services.setMessageHandler((message: string) => api.receive(message));
      try {
        nativeApi.initializeCore(files, root + '/cache', services.getAppInfo(), services);
        nativeApi.updateNetworkState(false);
        const adjustment = '{"message":"已自动调整为所在周周一：2026年08月31日"}';
        expect(await save(api, 'termStartDate', '2026-09-02')).assertEqual(adjustment);
        expect(await currentDate(api)).assertEqual('2026-08-31');
        expect(await save(api, 'termStartDate', '2026-09-06')).assertEqual(adjustment);
        expect(await currentDate(api)).assertEqual('2026-08-31');
        expect(await save(api, 'termStartDate', '2026-09-14')).assertEqual('null');
        expect(await currentDate(api)).assertEqual('2026-09-14');
        await expect(save(api, 'termStartDate', '2026-09-31')).assertPromiseIsRejected();
        expect(await currentDate(api)).assertEqual('2026-09-14');
        expect(await save(api, 'resetTermStartDate', '')).assertEqual('null');
        expect(await currentDate(api)).assertEqual('2026-09-07');
      } finally {
        nativeApi.disposeCore();
        api.dispose();
        services.dispose();
        fileIo.rmdirSync(root);
      }
    });
  });
}
