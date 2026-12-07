import { common } from '@kit.AbilityKit';
import { preferences } from '@kit.ArkData';
import { BusinessError, deviceInfo } from '@kit.BasicServicesKit';
import { reminderAgentManager } from '@kit.BackgroundTasksKit';
import { notificationManager } from '@kit.NotificationKit';

export interface ScheduleReminder {
  year: number;
  month: number;
  day: number;
  hour: number;
  minute: number;
  title: string;
  content: string;
  type: string;
}

interface PlannedReminder {
  item: ScheduleReminder;
  triggerAt: number;
}

interface OwnedReminder {
  notificationId: number;
  reminderId: number;
  triggerAt: number;
}

export interface ReminderApi {
  notificationsEnabled(): Promise<boolean>;
  list(): Promise<reminderAgentManager.ReminderInfo[]>;
  publish(request: reminderAgentManager.ReminderRequestCalendar): Promise<number>;
  cancel(id: number): Promise<void>;
}

class SystemReminderApi implements ReminderApi {
  notificationsEnabled(): Promise<boolean> { return notificationManager.isNotificationEnabled(); }
  list(): Promise<reminderAgentManager.ReminderInfo[]> { return reminderAgentManager.getAllValidReminders(); }
  publish(request: reminderAgentManager.ReminderRequestCalendar): Promise<number> {
    return reminderAgentManager.publishReminder(request);
  }
  cancel(id: number): Promise<void> { return reminderAgentManager.cancelReminder(id); }
}

const ENABLE_NOTIFICATION = '请在系统设置中允许西瓜课表发送通知，再返回重试';

function reminderError(error: BusinessError): Error {
  switch (error.code) {
    case 201:
      return new Error('此版本未获系统代理提醒权限，请更新应用或向开发者反馈（201）');
    case 1700001:
    case 1600004:
      return new Error(ENABLE_NOTIFICATION + '（' + error.code + '）');
    case 1600013:
      return new Error('请先处理已打开的通知授权弹窗，再返回重试（1600013）');
    case 1700002:
      return new Error('系统未分配代理提醒能力或提醒数量已达上限，请稍后重试或向开发者反馈（1700002）');
    default:
      return error as Error;
  }
}

async function checkSystemResult<T>(result: Promise<T>): Promise<T> {
  try {
    return await result;
  } catch (error) {
    throw reminderError(error as BusinessError);
  }
}

export async function requestReminderPermission(context: common.UIAbilityContext): Promise<boolean> {
  if (!await checkSystemResult(notificationManager.isNotificationEnabled())) {
    await checkSystemResult(notificationManager.requestEnableNotification(context));
  }
  return checkSystemResult(notificationManager.isNotificationEnabled());
}

function readPlan(payload: string): Map<number, PlannedReminder> {
  const items: ScheduleReminder[] = JSON.parse(payload) as ScheduleReminder[];
  if (!Array.isArray(items)) throw new Error('提醒计划格式无效');
  if (items.length > 14) throw new Error('七天内最多设置 14 个课程和考试提醒');
  const plan = new Map<number, PlannedReminder>();
  for (const item of items) {
    if (!item || (item.type !== 'course' && item.type !== 'exam') ||
      typeof item.title !== 'string' || typeof item.content !== 'string' ||
      ![item.year, item.month, item.day, item.hour, item.minute].every((n: number) => Number.isInteger(n))) {
      throw new Error('提醒计划格式无效');
    }
    const civil = new Date(Date.UTC(item.year, item.month - 1, item.day, item.hour, item.minute));
    if (civil.getUTCFullYear() !== item.year || item.year > 9999 || civil.getUTCMonth() + 1 !== item.month ||
      civil.getUTCDate() !== item.day || civil.getUTCHours() !== item.hour || civil.getUTCMinutes() !== item.minute) {
      throw new Error('提醒日期无效');
    }
    const triggerAt = civil.getTime() - 8 * 60 * 60 * 1000;
    if (triggerAt <= Date.now()) continue;
    // 同一北京时间日期的课程与考试各有一个稳定的通知 ID，复用时先撤销已变动的代理提醒。
    const dateKey = item.year * 10000 + item.month * 100 + item.day;
    const notificationId = 0x40000000 + dateKey * 2 + (item.type === 'course' ? 0 : 1);
    if (plan.has(notificationId)) throw new Error('同一天的提醒类型重复');
    plan.set(notificationId, { item, triggerAt });
  }
  return plan;
}

function calendarRequest(entry: PlannedReminder, notificationId: number, bundleName: string):
  reminderAgentManager.ReminderRequestCalendar {
  // 日历 API 接收设备当地时间，将北京时间映射为同一瞬间。
  const date = new Date(entry.triggerAt);
  const request: reminderAgentManager.ReminderRequestCalendar = {
    reminderType: reminderAgentManager.ReminderType.REMINDER_TYPE_CALENDAR,
    dateTime: { year: date.getFullYear(), month: date.getMonth() + 1, day: date.getDate(),
      hour: date.getHours(), minute: date.getMinutes(), second: 0 },
    notificationId,
    title: entry.item.title,
    content: entry.item.content,
    expiredContent: entry.item.content,
    wantAgent: { pkgName: bundleName, abilityName: 'EntryAbility', parameters: { reminderHome: true } },
    tapDismissed: true
  };
  if (deviceInfo.sdkApiVersion >= 26) {
    request.fixedTimeZone = reminderAgentManager.TimeZoneType.FIXED_TIME_ZONE;
  }
  return request;
}

// 应用内所有宿主共用一条队列，防止账号切换与连续修改设置造成交叉写入。
let queue: Promise<void> = Promise.resolve();

export class ReminderService {
  private context: common.Context;
  private storeName: string;
  private api: ReminderApi;

  constructor(context: common.Context, storeName: string = 'xhu_schedule_reminders',
    api: ReminderApi = new SystemReminderApi()) {
    this.context = context;
    this.storeName = storeName;
    this.api = api;
  }

  sync(payload: string): Promise<void> {
    const sync = queue.then(() => this.reconcile(payload));
    queue = sync.catch(() => {});
    return sync;
  }

  private async reconcile(payload: string): Promise<void> {
    const plan = readPlan(payload);
    const store = preferences.getPreferencesSync(this.context, { name: this.storeName });
    let owned = JSON.parse(store.getSync('owned', '[]') as string) as OwnedReminder[];
    if (owned.length === 0 && plan.size === 0) return;
    const save = async (): Promise<void> => {
      store.putSync('owned', JSON.stringify(owned));
      await store.flush();
    };
    // 首次发布必需通知授权，优先提示用户可自行处理的通知开关。
    if (owned.length === 0) await this.checkNotifications();
    const active = await checkSystemResult(this.api.list());
    const current = new Map<number, reminderAgentManager.ReminderInfo>();
    const keep = new Set<number>();
    for (const record of owned) {
      const match = active.find((item: reminderAgentManager.ReminderInfo) =>
        item.reminderReq.notificationId === record.notificationId &&
        (record.reminderId < 0 || record.reminderId === item.reminderId));
      if (!match) continue;
      current.set(record.notificationId, match);
      const wanted = plan.get(record.notificationId);
      if (wanted && wanted.triggerAt === record.triggerAt &&
        wanted.item.title === match.reminderReq.title && wanted.item.content === match.reminderReq.content) {
        keep.add(record.notificationId);
      }
    }
    // 纯撤销无需通知授权；需要新增时在撤旧前检查可判定的限制。
    if (plan.size > keep.size) {
      if (owned.length > 0) await this.checkNotifications();
      const limit = deviceInfo.sdkApiVersion >= 26 ? 64 : 30;
      if (active.length - current.size + plan.size > limit) throw new Error('应用的系统提醒数量已达上限');
    }
    // 先撤销旧计划，再发布新计划。中途失败时，下一次同步从已完成的步骤继续。
    for (const record of owned.slice()) {
      const match = current.get(record.notificationId);
      if (match && keep.has(record.notificationId)) {
        if (record.reminderId < 0) {
          record.reminderId = match.reminderId;
          await save();
        }
        plan.delete(record.notificationId);
        continue;
      }
      if (match) {
        try {
          await this.api.cancel(match.reminderId);
        } catch (error) {
          if ((error as BusinessError).code !== 1700003) throw reminderError(error as BusinessError);
        }
      }
      owned = owned.filter((item: OwnedReminder) => item.notificationId !== record.notificationId);
      await save();
    }
    if (plan.size === 0) return;
    for (const pair of plan.entries()) {
      const notificationId = pair[0];
      const entry = pair[1];
      if (entry.triggerAt <= Date.now()) continue;
      // 在调用系统前保存可找回的通知 ID，覆盖系统已发布、进程未收到回执的间隙。
      const record: OwnedReminder = { notificationId, reminderId: -1, triggerAt: entry.triggerAt };
      owned.push(record);
      await save();
      const request = calendarRequest(entry, notificationId, this.context.applicationInfo.name);
      record.reminderId = await checkSystemResult(this.api.publish(request));
      await save();
    }
  }

  private async checkNotifications(): Promise<void> {
    if (!await checkSystemResult(this.api.notificationsEnabled())) throw new Error(ENABLE_NOTIFICATION);
  }
}
