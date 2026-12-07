import { util } from '@kit.ArkTS';
import { fileIo } from '@kit.CoreFileKit';
import { image } from '@kit.ImageKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { CropPreview, cropPickedFile } from '../../../main/ets/platform/CropImage';
import { describe, expect, it } from '@ohos/hypium';
import { CropBox, CropSize, CropKind, cropRegion, cropSize, fitPose, frameSize, initialPose, rawRegion } from '../../../main/ets/platform/CropGeometry';

// 生成上红下蓝的真实 JPEG，便于回读验证取景框对应的像素。
async function fixture(path: string, rotated: boolean, width: number = 160, height: number = 96): Promise<void> {
  const size: image.Size = { width: width, height: height };
  const colors = new Uint8Array(width * height * 4);
  for (let i = 0; i < colors.length; i += 4) {
    colors[i + (i < colors.length / 2 ? 0 : 2)] = 255;
    colors[i + 3] = 255;
  }
  const pixels = await image.createPixelMap(colors.buffer, { size: size, srcPixelFormat: image.PixelMapFormat.RGBA_8888,
    pixelFormat: image.PixelMapFormat.RGBA_8888 });
  try {
    const packer = image.createImagePacker();
    try {
      const file = fileIo.openSync(path, fileIo.OpenMode.CREATE | fileIo.OpenMode.READ_WRITE);
      try {
        await packer.packToFile(pixels, file.fd, { format: 'image/jpeg', quality: 95 });
        if (rotated) {
          const source = image.createImageSource(file.fd);
          try { await source.modifyImageProperty(image.PropertyKey.ORIENTATION, '6'); }
          finally { await source.release(); }
        }
      } finally { fileIo.closeSync(file); }
    } finally { await packer.release(); }
  } finally { await pixels.release(); }
}

async function verifyFile(kind: CropKind): Promise<void> {
  const root = abilityDelegatorRegistry.getAbilityDelegator().getAppContext().cacheDir + '/crop-' + util.generateRandomUUID(true);
  fileIo.mkdirSync(root);
  const path = root + '/source.jpg';
  const portrait = kind === CropKind.Background;
  let step = 'fixture';
  try {
    await fixture(path, portrait);
    step = 'crop';
    const output = await cropPickedFile(path, kind, root, async (preview: CropPreview): Promise<CropBox> => {
      step = 'decode selection';
      expect(preview.size.width).assertEqual(portrait ? 96 : 160);
      expect((await preview.pixels.getImageInfo()).size.width).assertEqual(preview.size.width);
      return { x: 8, y: 8, width: portrait ? 27 : 32, height: portrait ? 48 : 32 };
    }, () => true);
    step = 'read output';
    expect(fileIo.statSync(output).size > 0).assertTrue();
    const file = fileIo.openSync(output);
    try {
      const source = image.createImageSource(file.fd);
      try {
        const size = (await source.getImageInfo()).size;
        expect(size.width).assertEqual(portrait ? 27 : 32);
        expect(size.height).assertEqual(portrait ? 48 : 32);
        const pixels = await source.createPixelMap({ desiredPixelFormat: image.PixelMapFormat.RGBA_8888 });
        try {
          const bytes = new Uint8Array(pixels.getPixelBytesNumber());
          await pixels.readPixelsToBuffer(bytes.buffer);
          expect(bytes[portrait ? 2 : 0] > 220).assertTrue();
          expect(bytes[portrait ? 0 : 2] < 30).assertTrue();
        } finally { await pixels.release(); }
      } finally { await source.release(); }
    } finally { fileIo.closeSync(file); }
    step = 'cancel';
    expect(await cropPickedFile(path, kind, root, async () => undefined, () => true)).assertEqual('');
    expect(fileIo.listFileSync(root).length).assertEqual(2);
    expect(fileIo.statSync(output).size > 0).assertTrue();
  } catch (error) {
    throw new Error(step + ': ' + String(error));
  } finally { fileIo.rmdirSync(root); }
}

export default function imageCropTest(): void {
  describe('ImageCrop', () => {
    it('头像裁剪编码回读尺寸与像素，取消保留已有文件', 0, async () => { await verifyFile(CropKind.Avatar); });
    it('背景按 EXIF 正向显示并按取景区域导出，回读尺寸与像素', 0, async () => { await verifyFile(CropKind.Background); });
    it('大图按边缘取景限制输出尺寸，失败和宿主退出不产生文件', 0, async () => {
      const dir = abilityDelegatorRegistry.getAbilityDelegator().getAppContext().cacheDir + '/crop-' + util.generateRandomUUID(true);
      fileIo.mkdirSync(dir);
      const path = dir + '/large.jpg';
      try {
        await fixture(path, false, 2560, 1440);
        const out = await cropPickedFile(path, CropKind.Avatar, dir,
          async (): Promise<CropBox> => ({ x: 1120, y: 0, width: 1440, height: 1440 }), () => true);
        const f = fileIo.openSync(out);
        try {
          const source = image.createImageSource(f.fd);
          try {
            const info = await source.getImageInfo();
            expect(info.size.width).assertEqual(768);
            expect(info.size.height).assertEqual(768);
          } finally { await source.release(); }
        } finally { fileIo.closeSync(f); }
        await expect(cropPickedFile(path, CropKind.Avatar, dir,
          async (): Promise<CropBox> => ({ x: 2400, y: 0, width: 500, height: 500 }), () => true)).assertPromiseIsRejected();
        let active = true;
        expect(await cropPickedFile(path, CropKind.Background, dir, async (): Promise<CropBox> => {
          active = false;
          return { x: 0, y: 0, width: 450, height: 800 };
        }, () => active)).assertEqual('');
        expect(fileIo.listFileSync(dir).length).assertEqual(2);
      } finally { fileIo.rmdirSync(dir); }
    });

    it('横图与竖图居中裁剪，锁定头像与背景比例', 0, () => {
      const square = cropRegion({ width: 800, height: 400 }, { width: 200, height: 200 }, initialPose());
      expect(square.x).assertEqual(200);
      expect(square.width).assertEqual(400);
      const portrait = cropRegion({ width: 360, height: 960 }, { width: 180, height: 320 }, initialPose());
      expect(portrait.y).assertEqual(160);
      expect(portrait.height).assertEqual(640);
      const frame = frameSize({ width: 700, height: 300 }, CropKind.Background);
      expect(frame.width / frame.height).assertEqual(9 / 16);
      expect(cropSize(square, CropKind.Avatar).width).assertEqual(400);
    });

    it('放大平移钳制在原图边界，异常输入有确定结果', 0, () => {
      const photo: CropSize = { width: 400, height: 200 };
      const frame: CropSize = { width: 100, height: 100 };
      const box = cropRegion(photo, frame, { zoom: 2, x: 9999, y: -9999 });
      expect(box.x).assertEqual(0);
      expect(box.y).assertEqual(100);
      expect(box.width).assertEqual(100);
      const pose = fitPose(photo, frame, { zoom: NaN, x: Infinity, y: NaN });
      expect(pose.zoom).assertEqual(1);
      expect(pose.x).assertEqual(0);
      expect(pose.y).assertEqual(0);
      expect(fitPose(photo, frame, { zoom: 100, x: 0, y: 0 }).zoom).assertEqual(8);
      expect(fitPose(photo, frame, { zoom: -1, x: 0, y: 0 }).zoom).assertEqual(1);
      let rejected = false;
      try { cropRegion({ width: 0, height: 10 }, frame, initialPose()); } catch { rejected = true; }
      expect(rejected).assertTrue();
    });

    it('EXIF 旋转与镜像将取景框映射回未旋转像素', 0, () => {
      const size: CropSize = { width: 400, height: 200 };
      const region: CropBox = { x: 10, y: 20, width: 60, height: 90 };
      const rotated = rawRegion(region, size, 6);
      expect(rotated.x).assertEqual(20);
      expect(rotated.y).assertEqual(130);
      expect(rotated.width).assertEqual(90);
      expect(rotated.height).assertEqual(60);
      expect(rawRegion(region, size, 2).x).assertEqual(330);
      expect(rawRegion(region, size, 7).x).assertEqual(290);
      expect(rawRegion(region, size, 8).y).assertEqual(10);
    });
  });
}
