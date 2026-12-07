import { util } from '@kit.ArkTS';
import { BusinessError, zlib } from '@kit.BasicServicesKit';
import { fileIo } from '@kit.CoreFileKit';

const exportId: RegExp = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

// 崩溃时业务线程可能已无法响应，直接同步留档，完整写入后才对导出器可见。
export function recordArkCrash(filesDir: string, detail: string): void {
  const dir = filesDir + '/diagnostics';
  if (!fileIo.accessSync(dir)) {
    try {
      fileIo.mkdirSync(dir);
    } catch (error) {
      // Kotlin 日志写入器可能刚刚创建了该目录，继续用 lstat 核验实际类型。
      const cause = error as BusinessError;
      if (cause.code !== 13900015) throw new Error(`创建诊断目录失败（${cause.code}）：${cause.message}`);
    }
  }
  if (!fileIo.lstatSync(dir).isDirectory()) throw new Error('诊断目录不可用');
  const path = dir + '/crash-' + util.generateRandomUUID(true) + '.log';
  const temp = path + '.tmp';
  try {
    const file = fileIo.openSync(temp, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.NOFOLLOW);
    try {
      const bytes = new util.TextEncoder().encodeInto(new Date().toISOString() + ' FATAL [ArkTS]\n' + detail + '\n');
      let written = 0;
      while (written < bytes.byteLength) {
        const count = fileIo.writeSync(file.fd, bytes.buffer.slice(written));
        if (count <= 0) throw new Error('写入崩溃记录失败');
        written += count;
      }
      fileIo.fsyncSync(file.fd);
    } finally {
      fileIo.closeSync(file);
    }
    fileIo.renameSync(temp, path);
  } finally {
    if (fileIo.accessSync(temp)) fileIo.unlinkSync(temp);
  }
}

export async function compressDiagnostics(cacheDir: string, id: string): Promise<string> {
  if (id.length !== 36 || !exportId.test(id)) throw new Error('诊断包标识无效');
  const root = cacheDir + '/diagnostic-exports';
  const stage = root + '/' + id;
  const zip = root + '/log-' + id + '.zip';
  if (!fileIo.lstatSync(root).isDirectory() || !fileIo.lstatSync(stage).isDirectory() || fileIo.accessSync(zip)) {
    throw new Error('诊断包路径无效');
  }
  const files = fileIo.listFileSync(stage).map((name: string): string => {
    const path = stage + '/' + name;
    if (!fileIo.lstatSync(path).isFile()) throw new Error('诊断快照包含无效文件');
    return path;
  });
  if (files.length === 0) throw new Error('暂无可导出的诊断日志');
  try {
    await zlib.compressFiles(files, zip, {});
    return zip;
  } catch {
    if (fileIo.accessSync(zip)) fileIo.unlinkSync(zip);
    throw new Error('压缩诊断日志失败，请重试');
  }
}
