import { DisplayItem } from '../model/NativeModels';
import { courseAccent, emptyDisplayItem, withOpacity } from './AppComponents';
import { HomeAccountBadge, HomeIcon, HomeSourceBadge, HomeStatusBadge, homeCourseStatus } from './HomeWidgets';

// 21vp 的标记栏与首页背景轴线共用中心点，卡片高度由内容决定。
export const CLASSIC_MARKER_WIDTH: number = 21;

@Component
export struct ClassicTodayRail {
  @Prop alpha: number = 1;

  build() {
    Stack() {
      // 半个 vp 的淡色边缘让轴线在反色壁纸上仍然可辨。
      Column().width(2).height('100%').backgroundColor(withOpacity($r('app.color.surface'), 0.22))
      Column().width(1).height('100%').backgroundColor(withOpacity($r('app.color.text_primary'), 0.28 + 0.16 * this.alpha))
    }.width(CLASSIC_MARKER_WIDTH).height('100%').hitTestBehavior(HitTestMode.None).accessibilityLevel('no')
  }
}

@Component
export struct ClassicTodayCard {
  @Prop marker: ResourceColor = $r('app.color.primary');
  @Prop alpha: number = 1;
  @BuilderParam content: () => void;

  build() {
    Row() {
      Stack() { Circle().width(9).height(9).fill(this.marker) }.width(CLASSIC_MARKER_WIDTH).accessibilityLevel('no')
      Column() { this.content() }.layoutWeight(1).borderRadius(12).clip(true)
        .backgroundColor(withOpacity($r('app.color.card'), this.alpha))
    }.width('100%').padding({ right: 8 })
  }
}

@Component
export struct ClassicTodayCourse {
  @Prop item: DisplayItem = emptyDisplayItem();
  @Prop alpha: number = 1;
  @Prop multiAccount: boolean = false;
  @Prop showStatus: boolean = true;
  @StorageProp('harmonyDark') private dark: boolean = false;
  onSelect: () => void = () => {};

  private accent(): ResourceColor {
    return courseAccent(this.item.color || $r('app.color.primary'), this.dark);
  }

  build() {
    ClassicTodayCard({ marker: this.accent(), alpha: this.alpha }) {
      Flex({ direction: FlexDirection.Row, alignItems: ItemAlign.Stretch }) {
        Column({ space: 2 }) {
          HomeIcon({ name: 'watermelon', iconSize: 16, tint: this.accent() })
          Text(this.item.startTime ?? '').maxLines(1).fontSize(12).fontColor($r('app.color.text_primary'))
          Text(this.item.endTime ?? '').maxLines(1).fontSize(12).fontColor($r('app.color.text_primary'))
        }.width(44).flexShrink(0).justifyContent(FlexAlign.Center)
        Column().width(4).flexShrink(0).borderRadius(4).backgroundColor(this.accent()).margin({ left: 8, right: 8 })
        Column({ space: 3 }) {
          if (this.multiAccount && this.item.badge) {
            Row() { HomeAccountBadge({ text: this.item.badge }) }.width('100%').justifyContent(FlexAlign.End)
          }
          Row({ space: 6 }) {
            Text(this.item.title).fontSize(16).lineHeight(20).fontWeight(FontWeight.Bold)
              .fontColor($r('app.color.text_primary')).layoutWeight(1)
            Text(this.item.time).maxLines(1).flexShrink(0).fontSize(14).lineHeight(18).fontColor($r('app.color.text_primary'))
          }.width('100%')
          if (this.item.subtitle) { Text(this.item.subtitle).fontSize(12).fontColor($r('app.color.text_primary')) }
          if (this.item.location) { Text(this.item.location).fontSize(12).fontColor($r('app.color.text_primary')) }
          if (this.item.sourceTag || (this.showStatus && this.item.status)) {
            Row() {
              if (this.item.sourceTag) { HomeSourceBadge({ text: this.item.sourceTag }) }
              Blank()
              if (this.showStatus && this.item.status) {
                HomeStatusBadge({ status: this.item.status,
                  label: homeCourseStatus(this.item.status) === '开课中' ? '上课中' : '' })
              }
            }.width('100%')
          }
        }.flexGrow(1).flexBasis(0).alignItems(HorizontalAlign.Start)
      }.width('100%').padding({ left: 10, right: 10, top: 8, bottom: 8 }).onClick(this.onSelect)
    }
  }
}

@Component
export struct ClassicTodayThing {
  @Prop item: DisplayItem = emptyDisplayItem();
  @Prop alpha: number = 1;
  @Prop multiAccount: boolean = false;
  @StorageProp('harmonyDark') private dark: boolean = false;
  @State private expanded: boolean = false;

  private accent(): ResourceColor {
    return courseAccent(this.item.color || $r('app.color.primary'), this.dark);
  }

  build() {
    ClassicTodayCard({ marker: this.accent(), alpha: this.alpha }) {
      Column() {
        if (this.multiAccount && this.item.badge) {
          Row() { HomeAccountBadge({ text: this.item.badge }) }.width('100%').justifyContent(FlexAlign.End)
            .padding({ top: 6, right: 8 })
        }
        Row({ space: 8 }) {
          HomeIcon({ name: 'watermelon', iconSize: 16, tint: this.accent() })
          Column({ space: 2 }) {
            Text(this.item.title).fontSize(16).lineHeight(20).fontWeight(FontWeight.Bold).fontColor(this.accent())
            Text(this.item.time).fontSize(12).fontColor($r('app.color.text_primary'))
            if (this.item.location) { Text(this.item.location).fontSize(12).fontColor($r('app.color.text_primary')) }
            if (this.item.subtitle) {
              Text(this.item.subtitle).fontSize(12).fontColor($r('app.color.text_secondary'))
                .maxLines(this.expanded ? 2147483647 : 2).textOverflow({ overflow: TextOverflow.Ellipsis })
            }
          }.layoutWeight(1).alignItems(HorizontalAlign.Start)
          if (this.item.value !== '' && Number.isFinite(Number(this.item.value))) {
            Column() {
              if (Number(this.item.value) <= 0) {
                Text('就在\n今天').fontSize(18).lineHeight(22).fontWeight(FontWeight.Bold).fontColor(this.accent())
              } else {
                Text('还剩').fontSize(11).fontColor($r('app.color.text_secondary'))
                Text(Number(this.item.value) > 730 ? (Number(this.item.value) / 365).toFixed(1) : this.item.value)
                  .fontSize(24).lineHeight(28).fontWeight(FontWeight.Bold).fontColor(this.accent())
                Text(Number(this.item.value) > 730 ? '年' : '天').fontSize(11).fontColor($r('app.color.text_secondary'))
              }
            }
          }
        }.width('100%').padding(8)
      }.width('100%').onClick(() => { if (this.item.subtitle) this.expanded = !this.expanded; })
    }
  }
}
