import { DisplayItem } from '../model/NativeModels';

// 消息编号为正 Long 的十进制字符串，转成 Number 会合并 2^53 以上相邻的编号。
export function compareFeedbackIds(left: string, right: string): number {
  if (left.length !== right.length) return left.length - right.length;
  return left === right ? 0 : (left < right ? -1 : 1);
}

export function mergeFeedbackMessages(current: DisplayItem[], incoming: DisplayItem[]): DisplayItem[] {
  const byId = new Map<string, DisplayItem>();
  current.forEach((item: DisplayItem) => byId.set(item.id, item));
  incoming.forEach((item: DisplayItem) => {
    const previous = byId.get(item.id);
    // 在途的旧历史或重放的正文不能恢复已经撤回的消息。
    if ((previous?.value === 'RECALL' || previous?.value === 'DELETE') && item.value === 'NORMAL') return;
    byId.set(item.id, item);
  });
  return Array.from(byId.values()).sort((a: DisplayItem, b: DisplayItem) => compareFeedbackIds(a.id, b.id));
}
