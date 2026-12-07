import { url, util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { image } from '@kit.ImageKit';
import { rcp } from '@kit.RemoteCommunicationKit';

interface SplashDownloadRequest { name: string; url: string; }

export async function downloadSplashImage(filesDir: string, payload: string, active: () => boolean): Promise<string> {
  const input = JSON.parse(payload) as SplashDownloadRequest;
  const remote = new url.URL(input.url);
  if (!/^[a-f0-9]{64}\.[a-z0-9]{1,8}$/i.test(input.name) || input.name !== input.name.trim() ||
    (remote.protocol !== 'https:' && remote.protocol !== 'http:') || !remote.hostname || remote.username || remote.password) {
    throw new Error('启动图下载参数无效');
  }
  const dir = filesDir + '/Pictures/splash';
  if (!fileIo.lstatSync(dir).isDirectory()) throw new Error('启动图缓存目录不可用');
  const target = dir + '/' + input.name;
  const temp = target + '.' + util.generateRandomUUID(true) + '.part';
  const session = rcp.createSession({ requestConfiguration: {
    transfer: { autoRedirect: true, timeout: { connectMs: 10000, transferMs: 60000 } }
  } });
  try {
    const response = await session.get(remote.href, { kind: 'file', file: temp });
    if (response.statusCode !== 200) throw new Error('启动图下载失败');
    const file = fileIo.openSync(temp, fileIo.OpenMode.READ_ONLY);
    try {
      const source = image.createImageSource(file.fd);
      try {
        const info = await source.getImageInfo();
        if (!info.size.width || !info.size.height) throw new Error('启动图无效');
      } finally { await source.release(); }
    } finally { fileIo.closeSync(file); }
    if (active()) fileIo.renameSync(temp, target);
    return '';
  } finally {
    session.close();
    if (fileIo.accessSync(temp)) fileIo.unlinkSync(temp);
  }
}
