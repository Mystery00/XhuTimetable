import fs from 'fs';
import path from 'path';
import { hvigor, HvigorNode, HvigorPlugin } from '@ohos/hvigor';
import { hapTasks, OhosHapContext, OhosPluginId } from '@ohos/hvigor-ohos-plugin';

// 与 Android 和 iOS 共用版本目录，按构建模式选择极光应用。
const pushConfig: HvigorPlugin = {
  pluginId: 'pushConfig',
  apply(node: HvigorNode): void {
    node.afterNodeEvaluate(current => {
      const context = current.getContext(OhosPluginId.OHOS_HAP_PLUGIN) as OhosHapContext;
      const catalog = fs.readFileSync(path.resolve(context.getModulePath(), '../../gradle/libs.versions.toml'), 'utf8');
      function value(key: string): string {
        const match = catalog.match(new RegExp(`^${key}\\s*=\\s*"([^"]+)"`, 'm'));
        if (!match) throw new Error(`Missing push configuration: ${key}`);
        return match[1];
      }
      const profile = context.getBuildProfileOpt();
      const mode = hvigor.getParameter().getExtParam('buildMode') ?? 'debug';
      const options = profile.buildOption ?? {};
      const ark = options.arkOptions ?? {};
      ark.buildProfileFields = {
        ...ark.buildProfileFields,
        JPUSH_APP_KEY: value(mode === 'release' ? 'releasePushAppKey' : 'debugPushAppKey'),
        JPUSH_CHANNEL: value('pushChannel')
      };
      options.arkOptions = ark;
      profile.buildOption = options;
      context.setBuildProfileOpt(profile);
    });
  }
};

export default {
  system: hapTasks,
  plugins: [pushConfig]
};
