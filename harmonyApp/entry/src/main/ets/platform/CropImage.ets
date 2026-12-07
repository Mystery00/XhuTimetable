import { LengthMetricsUnit } from '@kit.ArkUI';
import { image } from '@kit.ImageKit';
import { fileIo } from '@kit.CoreFileKit';
import { deviceInfo } from '@kit.BasicServicesKit';
import { util } from '@kit.ArkTS';
import { CropBox, CropKind, CropSize, cropSize, orientedSize, rawRegion } from './CropGeometry';

export interface CropPreview {
  pixels: image.PixelMap;
  size: CropSize;
  kind: CropKind;
}

export type CropEditor = (preview: CropPreview) => Promise<CropBox | undefined>;

async function orientationOf(source: image.ImageSource): Promise<number> {
  try {
    const value = (await source.getImageProperty(image.PropertyKey.ORIENTATION)).trim().toLowerCase();
    const names = ['top-left', 'top-right', 'bottom-right', 'bottom-left', 'left-top', 'right-top', 'right-bottom', 'left-bottom'];
    if (/^[1-8]$/.test(value)) return Number(value);
    return Math.max(1, names.indexOf(value) + 1);
  } catch { return 1; }
}

async function orient(pixels: image.PixelMap, value: number): Promise<void> {
  if (value === 3) await pixels.rotate(180);
  if (value >= 5) await pixels.rotate(value === 8 ? 270 : 90);
  if (value === 2 || value === 5) await pixels.flip(true, false);
  if (value === 4 || value === 7) await pixels.flip(false, true);
}

function bounded(size: CropSize, edge: number): image.Size {
  const scale = Math.min(1, edge / Math.max(size.width, size.height));
  return { width: Math.max(1, Math.round(size.width * scale)), height: Math.max(1, Math.round(size.height * scale)) };
}

async function decodeCrop(source: image.ImageSource, size: CropSize, box: CropBox,
  output: CropSize): Promise<image.PixelMap> {
  const region: image.Region = { x: box.x, y: box.y, size: { width: box.width, height: box.height } };
  if (deviceInfo.sdkApiVersion >= 18) {
    try {
      return await source.createPixelMap({ editable: true, desiredRegion: region,
        desiredSize: { width: output.width, height: output.height }, cropAndScaleStrategy: image.CropAndScaleStrategy.CROP_FIRST });
    } catch {
      // 部分解码器拒绝组合裁剪与缩放，继续使用可编辑像素图。
    }
  }
  // 小图直接使用原始像素。大图优先只解码选区，超过内存预算时按等比采样的边界裁剪。
  if (Math.max(size.width, size.height) > 2048 && box.width * box.height <= 2048 * 2048) {
    let regionPixels: image.PixelMap | undefined;
    try {
      regionPixels = await source.createPixelMap({ editable: true, desiredRegion: region });
    } catch {}
    if (regionPixels) {
      try {
        if (box.width !== output.width || box.height !== output.height) {
          await regionPixels.scale(output.width / box.width, output.height / box.height);
        }
        return regionPixels;
      } catch (error) { await regionPixels.release(); throw error as Error; }
    }
  }
  const decoded = bounded(size, 2048);
  const pixels = await source.createPixelMap({ editable: true, desiredSize: decoded });
  try {
    // 保留采样坐标的小数部分，避免大图放大后因提前取整而偏离取景框。
    const surface = new OffscreenCanvas(output.width, output.height, LengthMetricsUnit.PX);
    const ctx = surface.getContext('2d');
    ctx.drawImage(pixels, box.x * decoded.width / size.width, box.y * decoded.height / size.height,
      box.width * decoded.width / size.width, box.height * decoded.height / size.height, 0, 0, output.width, output.height);
    return ctx.getPixelMap(0, 0, output.width, output.height);
  } finally { await pixels.release(); }
}

async function saveCrop(pixels: image.PixelMap, dir: string, active: () => boolean): Promise<string> {
  const path = dir + '/image-' + util.generateRandomUUID(true) + '.jpg';
  const packer = image.createImagePacker();
  try {
    const file = await fileIo.open(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.WRITE_ONLY | fileIo.OpenMode.NOFOLLOW);
    try {
      try {
        await packer.packToFile(pixels, file.fd, { format: 'image/jpeg', quality: 90 });
        if (!active() || (await fileIo.stat(file.fd)).size === 0) throw new Error('图片保存未完成');
      } finally { await fileIo.close(file); }
    } catch (error) { await fileIo.unlink(path); throw error as Error; }
    return path;
  } finally { await packer.release(); }
}

export async function cropPickedFile(uri: string, kind: CropKind, dir: string, edit: CropEditor,
  active: () => boolean): Promise<string> {
  const file = await fileIo.open(uri, fileIo.OpenMode.READ_ONLY);
  try {
    const stat = await fileIo.stat(file.fd);
    if (!stat.isFile() || stat.size <= 0) throw new Error('请选择可读取的图片');
    if (stat.size > 20 * 1024 * 1024) throw new Error('图片大小不能超过 20 MB');
    const source = image.createImageSource(file.fd);
    try {
      const info = await source.getImageInfo();
      const raw: CropSize = { width: info.size.width, height: info.size.height };
      const orientation = await orientationOf(source);
      const size = orientedSize(raw, orientation);
      const preview = await source.createPixelMap({ editable: true, desiredSize: bounded(raw, 1280) });
      let box: CropBox | undefined;
      try {
        await orient(preview, orientation);
        if (!active()) return '';
        box = await edit({ pixels: preview, size: size, kind: kind });
      } finally { await preview.release(); }
      if (!box || !active()) return '';
      if (![box.x, box.y, box.width, box.height].every((n: number) => Number.isInteger(n)) ||
        box.x < 0 || box.y < 0 || box.width <= 0 || box.height <= 0 ||
        box.x + box.width > size.width || box.y + box.height > size.height) throw new Error('裁剪范围无效');
      const output = orientedSize(cropSize(box, kind), orientation);
      const pixels = await decodeCrop(source, raw, rawRegion(box, raw, orientation), output);
      try {
        await orient(pixels, orientation);
        if (!active()) return '';
        return await saveCrop(pixels, dir, active);
      } finally { await pixels.release(); }
    } finally { await source.release(); }
  } finally { await fileIo.close(file); }
}
