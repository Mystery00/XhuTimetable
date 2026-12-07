import { CropPreview } from '../platform/CropImage';
import { CropBox, CropKind, CropPose, CropSize, cropRegion, fitPose, frameSize, imageScale, initialPose } from '../platform/CropGeometry';

@Component
export struct ImageCropOverlay {
  model?: CropPreview;
  topInset: number = 0;
  bottomInset: number = 0;
  onDone: (box?: CropBox) => void = () => {};
  @State private areaWidth: number = 1;
  @State private areaHeight: number = 1;
  @State private pose: CropPose = initialPose();
  private pan?: CropPose;
  private pinch?: CropPose;
  private focusX: number = 0;
  private focusY: number = 0;

  private frame(): CropSize {
    return frameSize({ width: this.areaWidth, height: this.areaHeight }, this.model!.kind);
  }
  private photoScale(): number { return imageScale(this.model!.size, this.frame(), this.pose.zoom); }
  private widthOfPhoto(): number { return this.model!.size.width * this.photoScale(); }
  private heightOfPhoto(): number { return this.model!.size.height * this.photoScale(); }

  @Builder
  private cropGuides() {
    Column() {
      Column() {}.width('100%').layoutWeight(1).backgroundColor('#99000000')
      Row() {
        Column() {}.height('100%').layoutWeight(1).backgroundColor('#99000000')
        Stack({ alignContent: Alignment.TopStart }) {
          ForEach(['33.333%', '66.667%'], (position: string) => {
            Column() {}.width(1).height('100%').position({ x: position, y: 0 }).backgroundColor('#99FFFFFF')
            Row() {}.width('100%').height(1).position({ x: 0, y: position }).backgroundColor('#99FFFFFF')
          })
        }.width(this.frame().width).height('100%').border({ width: 1.5, color: Color.White })
        Column() {}.height('100%').layoutWeight(1).backgroundColor('#99000000')
      }.width('100%').height(this.frame().height)
      Column() {}.width('100%').layoutWeight(1).backgroundColor('#99000000')
    }.width('100%').height('100%').hitTestBehavior(HitTestMode.None)
  }

  @Builder
  private canvas() {
    Stack({ alignContent: Alignment.TopStart }) {
      Image(this.model!.pixels).objectFit(ImageFit.Fill)
        .width(this.widthOfPhoto()).height(this.heightOfPhoto())
        .position({ x: (this.areaWidth - this.widthOfPhoto()) / 2 + this.pose.x,
          y: (this.areaHeight - this.heightOfPhoto()) / 2 + this.pose.y })
      this.cropGuides()
    }.layoutWeight(1).width('100%').clip(true).backgroundColor(Color.Black)
    .onAreaChange((_before: Area, after: Area) => {
      this.areaWidth = Math.max(1, Number(after.width));
      this.areaHeight = Math.max(1, Number(after.height));
      this.pose = fitPose(this.model!.size, this.frame(), this.pose);
    })
    .gesture(GestureGroup(GestureMode.Parallel,
      PanGesture({ fingers: 1 }).onActionStart(() => { if (!this.pinch) this.pan = this.pose; })
        .onActionUpdate((e: GestureEvent) => {
          if (this.pan && !this.pinch) this.pose = fitPose(this.model!.size, this.frame(),
            { zoom: this.pan.zoom, x: this.pan.x + e.offsetX, y: this.pan.y + e.offsetY });
        }).onActionEnd(() => { this.pan = undefined; }).onActionCancel(() => { this.pan = undefined; }),
      PinchGesture({ fingers: 2 }).onActionStart((e: GestureEvent) => {
        this.pinch = this.pose;
        this.pan = undefined;
        this.focusX = e.pinchCenterX - this.areaWidth / 2;
        this.focusY = e.pinchCenterY - this.areaHeight / 2;
      }).onActionUpdate((e: GestureEvent) => {
        if (!this.pinch) return;
        const zoom = Math.max(1, Math.min(8, this.pinch.zoom * e.scale));
        this.pose = fitPose(this.model!.size, this.frame(), { zoom: zoom,
          x: e.pinchCenterX - this.areaWidth / 2 + (this.pinch.x - this.focusX) * zoom / this.pinch.zoom,
          y: e.pinchCenterY - this.areaHeight / 2 + (this.pinch.y - this.focusY) * zoom / this.pinch.zoom });
      }).onActionEnd(() => { this.pinch = undefined; }).onActionCancel(() => { this.pinch = undefined; })
    ))
  }

  build() {
    Column() {
      Row() {
        Button('取消').fontColor($r('app.color.text_primary')).backgroundColor(Color.Transparent)
          .onClick(() => this.onDone())
        Text(this.model?.kind === CropKind.Avatar ? '裁剪头像' : '裁剪背景')
          .fontSize(18).fontWeight(FontWeight.Medium).fontColor($r('app.color.text_primary'))
        Button('确认').backgroundColor($r('app.color.primary')).fontColor($r('app.color.on_primary'))
          .enabled(this.areaWidth > 1 && this.areaHeight > 1)
          .onClick(() => this.onDone(cropRegion(this.model!.size, this.frame(), this.pose)))
      }.width('100%').height(56).padding({ left: 8, right: 12 }).justifyContent(FlexAlign.SpaceBetween)
      if (this.model) { this.canvas() }
    }.width('100%').height('100%').padding({ top: this.topInset, bottom: this.bottomInset })
      .backgroundColor($r('app.color.surface')).onClick(() => {})
  }
}
