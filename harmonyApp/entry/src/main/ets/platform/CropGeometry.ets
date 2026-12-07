export enum CropKind { Avatar = 'avatar', Background = 'background' }

export interface CropSize { width: number; height: number; }
export interface CropBox extends CropSize { x: number; y: number; }
// x、y 是图片中心相对于取景框中心的偏移，单位与取景框相同。
export interface CropPose { zoom: number; x: number; y: number; }

function requireSize(size: CropSize): void {
  if (!Number.isFinite(size.width) || !Number.isFinite(size.height) || size.width <= 0 || size.height <= 0) {
    throw new Error('图片或取景框尺寸无效');
  }
}

function clamp(n: number, low: number, high: number): number {
  return Math.max(low, Math.min(n, high));
}

export function initialPose(): CropPose { return { zoom: 1, x: 0, y: 0 }; }

export function frameSize(area: CropSize, kind: CropKind): CropSize {
  requireSize(area);
  const ratio = kind === CropKind.Avatar ? 1 : 9 / 16;
  const width = Math.min(Math.max(1, area.width - 32), Math.max(1, area.height - 32) * ratio);
  return { width: width, height: width / ratio };
}

export function imageScale(photo: CropSize, frame: CropSize, zoom: number): number {
  requireSize(photo);
  requireSize(frame);
  return Math.max(frame.width / photo.width, frame.height / photo.height) * zoom;
}

export function fitPose(photo: CropSize, frame: CropSize, pose: CropPose): CropPose {
  const zoom = clamp(Number.isFinite(pose.zoom) ? pose.zoom : 1, 1, 8);
  const scale = imageScale(photo, frame, zoom);
  const maxX = Math.max(0, (photo.width * scale - frame.width) / 2);
  const maxY = Math.max(0, (photo.height * scale - frame.height) / 2);
  return { zoom: zoom, x: clamp(Number.isFinite(pose.x) ? pose.x : 0, -maxX, maxX),
    y: clamp(Number.isFinite(pose.y) ? pose.y : 0, -maxY, maxY) };
}

export function cropRegion(photo: CropSize, frame: CropSize, pose: CropPose): CropBox {
  const p = fitPose(photo, frame, pose);
  const scale = imageScale(photo, frame, p.zoom);
  const width = clamp(Math.round(frame.width / scale), 1, photo.width);
  const height = clamp(Math.round(frame.height / scale), 1, photo.height);
  return { x: clamp(Math.round((photo.width - width) / 2 - p.x / scale), 0, photo.width - width),
    y: clamp(Math.round((photo.height - height) / 2 - p.y / scale), 0, photo.height - height),
    width: width, height: height };
}

export function orientedSize(size: CropSize, orientation: number): CropSize {
  return orientation >= 5 && orientation <= 8 ? { width: size.height, height: size.width } : size;
}

// 将正向显示坐标系中的半开矩形反变换到文件的原始像素坐标系。
export function rawRegion(box: CropBox, raw: CropSize, orientation: number): CropBox {
  const swap = orientation >= 5 && orientation <= 8;
  const x = swap ? box.y : box.x;
  const y = swap ? box.x : box.y;
  const width = swap ? box.height : box.width;
  const height = swap ? box.width : box.height;
  return { x: [2, 3, 7, 8].includes(orientation) ? raw.width - x - width : x,
    y: [3, 4, 6, 7].includes(orientation) ? raw.height - y - height : y, width: width, height: height };
}

export function cropSize(box: CropSize, kind: CropKind): CropSize {
  requireSize(box);
  if (kind === CropKind.Avatar) {
    const edge = Math.max(1, Math.floor(Math.min(768, box.width, box.height)));
    return { width: edge, height: edge };
  }
  const unit = Math.max(1, Math.floor(Math.min(120, box.width / 9, box.height / 16)));
  return { width: unit * 9, height: unit * 16 };
}
