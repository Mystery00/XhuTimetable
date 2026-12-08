import reminderServiceTest from './ReminderService.test';
import reminderSettingsTest from './ReminderSettings.test';
import feedbackMessagesTest from './FeedbackMessages.test';
import schoolCalendarCacheTest from './SchoolCalendarCache.test';
import imageLifecycleTest from './ImageLifecycle.test';
import imageCropTest from './ImageCrop.test';
import dynamicSplashTest from './DynamicSplash.test';
import diagnosticExportTest from './DiagnosticExport.test';
import loginEncryptionTest from './LoginEncryption.test';
import ohosServicesTest from './OhosServices.test';
import weekCardTest from './WeekCard.test';
import widgetCardStateTest from './WidgetCardState.test';
import scoreListStateTest from './ScoreListState.test';
import calendarExportTest from './CalendarExport.test';
import termStartSettingTest from './TermStartSetting.test';
import startupFlowTest from './StartupFlow.test';
import startupRuntimeTest from './StartupRuntime.test';
import developerSettingsTest from './DeveloperSettings.test';

export default function testsuite(): void {
  loginEncryptionTest();
  ohosServicesTest();
  weekCardTest();
  widgetCardStateTest();
  scoreListStateTest();
  calendarExportTest();
  diagnosticExportTest();
  dynamicSplashTest();
  imageCropTest();
  imageLifecycleTest();
  schoolCalendarCacheTest();
  feedbackMessagesTest();
  reminderSettingsTest();
  reminderServiceTest();
  termStartSettingTest();
  startupFlowTest();
  startupRuntimeTest();
  developerSettingsTest();
}
