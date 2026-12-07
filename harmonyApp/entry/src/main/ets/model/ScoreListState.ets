import { DisplayItem } from './NativeModels';

export class ScoreListState {
  readonly sortMode: string;
  readonly expandAll: boolean;
  private readonly toggledIds: Set<string>;

  constructor(sortMode: string = 'DEFAULT', expandAll: boolean = true, toggledIds: Set<string> = new Set<string>()) {
    this.sortMode = sortMode;
    this.expandAll = expandAll;
    this.toggledIds = toggledIds;
  }

  nextSort(): ScoreListState {
    const mode = this.sortMode === 'DEFAULT' ? 'SCORE_DESC' : (this.sortMode === 'SCORE_DESC' ? 'SCORE_ASC' : 'DEFAULT');
    return new ScoreListState(mode, this.expandAll, this.toggledIds);
  }

  sortedIndexes(items: DisplayItem[]): number[] {
    const indexes = items.map((_item: DisplayItem, index: number): number => index);
    if (this.sortMode === 'DEFAULT') return indexes;
    return indexes.sort((a: number, b: number): number => {
      const scoreA = Number(items[a].value);
      const scoreB = Number(items[b].value);
      const validA = Number.isFinite(scoreA);
      const validB = Number.isFinite(scoreB);
      if (validA !== validB) return validA ? -1 : 1;
      if (validA && scoreA !== scoreB) return this.sortMode === 'SCORE_DESC' ? scoreB - scoreA : scoreA - scoreB;
      return a - b;
    });
  }

  isExpanded(id: string): boolean {
    return this.expandAll !== this.toggledIds.has(id);
  }

  toggleRow(id: string): ScoreListState {
    const toggled = new Set<string>(this.toggledIds);
    if (toggled.has(id)) toggled.delete(id);
    else toggled.add(id);
    return new ScoreListState(this.sortMode, this.expandAll, toggled);
  }

  toggleAll(): ScoreListState {
    return new ScoreListState(this.sortMode, !this.expandAll);
  }

  // 原始序号仅在一次查询结果内有效。
  newBatch(): ScoreListState {
    return new ScoreListState(this.sortMode, this.expandAll);
  }
}
