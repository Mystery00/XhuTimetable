import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { zlib } from '@kit.BasicServicesKit';
import { fileIo } from '@kit.CoreFileKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import nativeApi from 'libentry.so';
import { compressDiagnostics, recordArkCrash } from '../../../main/ets/platform/DiagnosticFiles';
import { NativeRequests } from '../../../main/ets/platform/NativeClient';
import { OhosServices } from '../../../main/ets/platform/OhosServices';

interface PrivacyDecision { accepted: boolean; }

// 使用独立沙盒测试真实业务桥接；拦截外部分享和网络，保留实际磁盘与系统压缩调用。
class DiagnosticTestServices extends OhosServices {
  archive: string = '';
  private cache: string;
  constructor(context: common.UIAbilityContext, cache: string) { super(context); this.cache = cache; }
  async packDiagnostics(id: string): Promise<string> { return compressDiagnostics(this.cache, id); }
  async shareFiles(pathsJson: string): Promise<string> {
    const paths = JSON.parse(pathsJson) as string[];
    expect(paths.length).assertEqual(1);
    this.archive = paths[0];
    return '';
  }
  async requestHttp(requestJson: string): Promise<string> { throw new Error('Offline test'); }
  async setColorMode(value: string): Promise<string> { return ''; }
  async syncWidgetSnapshot(snapshotJson: string): Promise<string> { return ''; }
}

export default function diagnosticExportTest(): void {
  describe('DiagnosticExport', () => {
    it('拒绝越界压缩标识', 0, async () => {
      await expect(compressDiagnostics('/unused', '../runtime.log')).assertPromiseIsRejected();
    });

    it('空快照返回明确提示且不生成压缩包', 0, async () => {
      const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext();
      const root = context.cacheDir + '/empty-diagnostic-test-' + util.generateRandomUUID(true);
      const id = util.generateRandomUUID(true);
      const stage = root + '/diagnostic-exports/' + id;
      fileIo.mkdirSync(stage, true);
      try {
        let message = '';
        try { await compressDiagnostics(root, id); } catch (error) { message = (error as Error).message; }
        expect(message).assertEqual('暂无可导出的诊断日志');
        expect(fileIo.listFileSync(root + '/diagnostic-exports').length).assertEqual(1);
      } finally {
        fileIo.rmdirSync(root);
      }
    });

    it('后台刷盘并导出真实运行日志和上次崩溃，解压可回读', 0, async () => {
      const context = abilityDelegatorRegistry.getAbilityDelegator().getAppContext() as common.UIAbilityContext;
      const root = context.cacheDir + '/diagnostic-test-' + util.generateRandomUUID(true);
      const files = root + '/files';
      const cache = root + '/cache';
      const output = root + '/unpacked';
      fileIo.mkdirSync(files, true);
      const services = new DiagnosticTestServices(context, cache);
      const requests = new NativeRequests((message: string) => nativeApi.dispatch(message));
      services.setMessageHandler((message: string) => requests.receive(message));
      try {
        recordArkCrash(files, 'FixtureError: simulated crash\n    at fixtureStackFrame');
        const ignored = fileIo.openSync(files + '/diagnostics/private.log', fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY);
        try { fileIo.writeSync(ignored.fd, 'Exclude this fixture'); } finally { fileIo.closeSync(ignored); }
        const nested = 'crash-' + util.generateRandomUUID(true) + '.log';
        fileIo.mkdirSync(files + '/diagnostics/' + nested);
        const active = files + '/diagnostics/runtime.log';
        const maxBytes = 10 * 1024 * 1024;
        const previous = fileIo.openSync(active, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY);
        try { fileIo.truncateSync(previous.fd, maxBytes); } finally { fileIo.closeSync(previous); }
        const exportDir = cache + '/diagnostic-exports';
        fileIo.mkdirSync(exportDir, true);
        const oldZip = exportDir + '/log-' + util.generateRandomUUID(true) + '.zip';
        fileIo.closeSync(fileIo.openSync(oldZip, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY));
        fileIo.utimes(oldZip, Date.now() - 3 * 86400000);
        nativeApi.initializeCore(files, cache, services.getAppInfo(), services);
        nativeApi.flushLogs();
        for (let attempt = 0; attempt < 30; attempt++) {
          if (fileIo.accessSync(active)) {
            const size = fileIo.statSync(active).size;
            if (size > 0 && size < maxBytes) break;
          }
          await new Promise<void>((resolve) => setTimeout(resolve, 50));
        }
        expect(fileIo.statSync(active).size < maxBytes).assertTrue();
        expect(fileIo.accessSync(oldZip)).assertFalse();
        expect(fileIo.readTextSync(active).includes('Harmony application initialized')).assertTrue();
        const privacy: PrivacyDecision = { accepted: true };
        await requests.request('privacy', privacy);
        await requests.request('reportLog');
        expect(services.archive.startsWith(cache + '/diagnostic-exports/log-')).assertTrue();
        fileIo.mkdirSync(output, true);
        await zlib.decompressFile(services.archive, output, {});
        const names = fileIo.listFileSync(output);
        expect(names.includes('private.log')).assertFalse();
        expect(names.includes(nested)).assertFalse();
        const rotated = names.find((name: string) => name.startsWith('runtime-'))!;
        expect(fileIo.statSync(output + '/' + rotated).size).assertEqual(maxBytes);
        expect(fileIo.readTextSync(output + '/runtime.log').includes('Harmony application initialized')).assertTrue();
        const crash = names.find((name: string) => name.startsWith('crash-'))!;
        const report = fileIo.readTextSync(output + '/' + crash);
        expect(report.includes('Z FATAL [ArkTS]')).assertTrue();
        expect(report.includes('FixtureError: simulated crash\n    at fixtureStackFrame')).assertTrue();
        expect(fileIo.listFileSync(cache + '/diagnostic-exports').length).assertEqual(1);
      } finally {
        nativeApi.disposeCore();
        requests.dispose();
        services.dispose();
        fileIo.rmdirSync(root);
      }
    });
  });
}
