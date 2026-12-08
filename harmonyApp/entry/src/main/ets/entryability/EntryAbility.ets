import { Configuration, ConfigurationConstant, errorManager, UIAbility, Want } from '@kit.AbilityKit';
import { process } from '@kit.ArkTS';
import nativeApi from 'libentry.so';
import { recordArkCrash } from '../platform/DiagnosticFiles';
import { window } from '@kit.ArkUI';
import { pushService } from '../platform/PushService';

export default class EntryAbility extends UIAbility {
  private errorObserver?: number;

  private fatal(detail: string): void {
    try {
      recordArkCrash(this.context.filesDir, detail);
    } finally {
      new process.ProcessManager().exit(1);
    }
  }

  onCreate(want: Want): void {
    pushService.receiveWant(want, this.context);
    this.errorObserver = errorManager.on('error', {
      onUnhandledException: (message: string) => this.fatal(message),
      onException: (error: Error) => this.fatal(error.name + ': ' + error.message + '\n' + (error.stack ?? ''))
    });
    AppStorage.setOrCreate('harmonyDark', this.context.config.colorMode === ConfigurationConstant.ColorMode.COLOR_MODE_DARK);
    this.context.getApplicationContext().setColorMode(ConfigurationConstant.ColorMode.COLOR_MODE_NOT_SET);
  }

  onNewWant(want: Want): void {
    pushService.receiveWant(want, this.context);
    if (want.parameters?.['reminderHome'] === true) {
      AppStorage.setOrCreate('reminderHomeRequest', (AppStorage.get<number>('reminderHomeRequest') ?? 0) + 1);
    }
  }

  onBackground(): void {
    nativeApi?.flushLogs();
  }

  onDestroy(): void {
    nativeApi?.flushLogs();
    if (this.errorObserver !== undefined) {
      errorManager.off('error', this.errorObserver).catch(() => {});
    }
  }

  onConfigurationUpdate(configuration: Configuration): void {
    AppStorage.setOrCreate('harmonyDark', configuration.colorMode === ConfigurationConstant.ColorMode.COLOR_MODE_DARK);
  }

  onWindowStageCreate(windowStage: window.WindowStage): void {
    windowStage.loadContent('pages/Index');
  }
}
