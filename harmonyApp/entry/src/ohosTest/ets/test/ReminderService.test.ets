import { reminderAgentManager } from '@kit.BackgroundTasksKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { abilityDelegatorRegistry } from '@kit.TestKit';
import { describe, expect, it } from '@ohos/hypium';
import { ReminderApi, ReminderService, ScheduleReminder } from '../../../main/ets/platform/ReminderService';

class MemoryReminderApi implements ReminderApi {
  active: reminderAgentManager.ReminderInfo[] = [];
  nextId: number = 20;
  failAfterPublish: boolean = false;
  enabled: boolean = true;
  listError?: BusinessError;
  publishError?: BusinessError;
  cancelError?: BusinessError;
  operations: string[] = [];
  async notificationsEnabled(): Promise<boolean> { return this.enabled; }
  async list(): Promise<reminderAgentManager.ReminderInfo[]> {
    if (this.listError) return Promise.reject(this.listError);
    return this.active.slice();
  }
  async publish(request: reminderAgentManager.ReminderRequestCalendar): Promise<number> {
    if (this.publishError) return Promise.reject(this.publishError);
    const id = this.nextId++;
    this.operations.push('publish-' + id);
    this.active.push({ reminderId: id, reminderReq: request });
    if (this.failAfterPublish) {
      this.failAfterPublish = false;
      throw new Error('模拟系统已发布但回执丢失');
    }
    return id;
  }
  async cancel(id: number): Promise<void> {
    if (this.cancelError) return Promise.reject(this.cancelError);
    this.operations.push('cancel-' + id);
    this.active = this.active.filter((item: reminderAgentManager.ReminderInfo) => item.reminderId !== id);
  }
}

function example(type: string, date: Date): ScheduleReminder {
  // 线上的计划最多覆盖七天，设备测试使用更远的日期与独立偏好文件。
  const beijing = new Date(date.getTime() + 8 * 60 * 60 * 1000);
  return { type, year: beijing.getUTCFullYear(), month: beijing.getUTCMonth() + 1, day: beijing.getUTCDate(),
    hour: beijing.getUTCHours(), minute: beijing.getUTCMinutes(), title: '课表离线提醒测试', content: '离线测试' };
}

export default function reminderServiceTest(): void {
  describe('ReminderService', () => {
    it('系统授权被拒时给出中文处理方式及原始设备错误码', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const api = new MemoryReminderApi();
      const service = new ReminderService(context, 'test_reminder_denial', api);
      const plan = JSON.stringify([example('course', new Date(Date.now() + 40 * 86400000))]);
      const denied = new Error('Permission denied') as BusinessError;
      denied.code = 201;
      const disabled = new Error('Notification is not enabled') as BusinessError;
      disabled.code = 1700001;
      const checkFailure = async (payload: string, code: string, action: string): Promise<void> => {
        let message = '';
        try { await service.sync(payload); } catch (error) { message = (error as Error).message; }
        expect(message.includes(code) && message.includes(action)).assertTrue();
      };
      try {
        await service.sync('[]');
        api.listError = denied;
        api.enabled = false;
        await checkFailure(plan, '通知', '系统设置');
        api.enabled = true;
        await checkFailure(plan, '201', '反馈');
        api.listError = undefined;
        api.publishError = disabled;
        await checkFailure(plan, '1700001', '系统设置');
        api.publishError = undefined;
        await service.sync(plan);
        api.cancelError = denied;
        await checkFailure('[]', '201', '反馈');
      } finally {
        api.listError = undefined;
        api.publishError = undefined;
        api.cancelError = undefined;
        await service.sync('[]');
      }
    });
    it('拒权与超额保留旧提醒，替换先撤后发，发布失败可重建旧计划', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const api = new MemoryReminderApi();
      const service = new ReminderService(context, 'test_reminder_replace', api);
      const date = new Date(Date.now() + 40 * 86400000);
      const course = example('course', date);
      const oldPlan = JSON.stringify([course]);
      const exam = example('exam', date);
      const newPlan = JSON.stringify([exam]);
      try {
        await service.sync('[]');
        await service.sync(oldPlan);
        api.enabled = false;
        await expect(service.sync(newPlan)).assertPromiseIsRejected();
        expect(api.operations.join(',')).assertEqual('publish-20');
        api.enabled = true;
        const excess: ScheduleReminder[] = [];
        for (let i = 0; i < 15; i++) excess.push(example('exam', new Date(date.getTime() + i * 86400000)));
        await expect(service.sync(JSON.stringify(excess))).assertPromiseIsRejected();
        expect(api.operations.join(',')).assertEqual('publish-20');
        for (let i = 0; i < 63; i++) {
          api.active.push({ reminderId: 100 + i, reminderReq: {
            notificationId: 200 + i, reminderType: reminderAgentManager.ReminderType.REMINDER_TYPE_ALARM
          } });
        }
        await expect(service.sync(JSON.stringify([course, exam]))).assertPromiseIsRejected();
        expect(api.operations.join(',')).assertEqual('publish-20');
        api.active = api.active.filter((item: reminderAgentManager.ReminderInfo) => item.reminderId === 20);
        api.failAfterPublish = true;
        await expect(service.sync(newPlan)).assertPromiseIsRejected();
        expect(api.operations.join(',')).assertEqual('publish-20,cancel-20,publish-21');
        await service.sync(oldPlan);
        expect(api.operations.join(',')).assertEqual('publish-20,cancel-20,publish-21,cancel-21,publish-22');
        expect(api.active.length).assertEqual(1);
        await service.sync(oldPlan);
        expect(api.active[0].reminderId).assertEqual(22);
      } finally {
        await service.sync('[]');
      }
    });
    it('重建后找回发布回执丢失的提醒，只撤销本功能持有的系统 ID', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const api = new MemoryReminderApi();
      const store = 'test_reminder_recovery';
      const service = new ReminderService(context, store, api);
      const now = Date.now();
      const date = new Date(now + 40 * 86400000);
      const course = example('course', date);
      const exam = example('exam', date);
      const payload = JSON.stringify([course, exam]);
      api.active.push({ reminderId: 3, reminderReq: {
        notificationId: 81, reminderType: reminderAgentManager.ReminderType.REMINDER_TYPE_ALARM
      } });
      try {
        await service.sync('[]');
        api.failAfterPublish = true;
        await expect(service.sync(payload)).assertPromiseIsRejected();
        expect(api.active.length).assertEqual(2);
        const recovered = new ReminderService(context, store, api);
        await recovered.sync(payload);
        expect(api.active.length).assertEqual(3);
        expect(api.active[1].reminderId).assertEqual(20);
        const request = api.active[1].reminderReq as reminderAgentManager.ReminderRequestCalendar;
        expect(request.dateTime.hour).assertEqual(date.getHours());
        expect(request.dateTime.day).assertEqual(date.getDate());
        expect(request.dateTime.month).assertEqual(date.getMonth() + 1);
        expect(request.wantAgent?.abilityName).assertEqual('EntryAbility');
        expect(request.wantAgent?.parameters?.['reminderHome']).assertEqual(true);
        await recovered.sync(JSON.stringify([exam]));
        expect(api.active.length).assertEqual(2);
        expect(api.active[1].reminderId).assertEqual(21);
        api.enabled = false;
        await recovered.sync('[]');
        expect(api.active.length).assertEqual(1);
        expect(api.active[0].reminderId).assertEqual(3);
      } finally {
        await service.sync('[]');
      }
    });

  });
  // 设备须已获代理提醒开放能力并允许通知，使用 -s class ReminderSystemIntegration 单独运行。
  const args = abilityDelegatorRegistry.getArguments().parameters;
  if (args['-s class'] !== 'ReminderSystemIntegration' && args['class'] !== 'ReminderSystemIntegration') return;
  describe('ReminderSystemIntegration', () => {
    it('系统日历提醒真实发布、重复同步保留 ID、关闭后从系统消失', 0, async () => {
      const context = (await abilityDelegatorRegistry.getAbilityDelegator().getCurrentTopAbility()).context;
      const store = 'test_reminder_device';
      const service = new ReminderService(context, store);
      const planned = example('course', new Date(Date.now() + 40 * 86400000));
      const payload = JSON.stringify([planned]);
      const matching = async (): Promise<reminderAgentManager.ReminderInfo[]> =>
        (await reminderAgentManager.getAllValidReminders()).filter((item: reminderAgentManager.ReminderInfo) =>
          item.reminderReq.title === planned.title && item.reminderReq.content === planned.content);
      let failed = false;
      try {
        await service.sync('[]');
        await service.sync(payload);
        const first = await matching();
        expect(first.length).assertEqual(1);
        await new ReminderService(context, store).sync(payload);
        expect((await matching())[0].reminderId).assertEqual(first[0].reminderId);
        await service.sync('[]');
        expect((await matching()).length).assertEqual(0);
      } catch (error) {
        failed = true;
        throw error as Error;
      } finally {
        try {
          await service.sync('[]');
          const remaining = (await matching()).length;
          hilog.info(0, 'XhuReminderTest', 'Remaining test reminders after cleanup: %{public}d', remaining);
          expect(remaining).assertEqual(0);
        } catch (error) {
          if (!failed) throw error as Error;
          hilog.error(0, 'XhuReminderTest', 'Reminder cleanup verification failed: %{public}s', (error as Error).message);
        }
      }
    });
  });
}
