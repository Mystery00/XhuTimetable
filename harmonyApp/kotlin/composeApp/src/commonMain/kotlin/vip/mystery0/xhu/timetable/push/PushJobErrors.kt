package vip.mystery0.xhu.timetable.push

internal const val START_AUTO_SCORE_ERROR = "开启结果未确认，请刷新成绩提醒状态"
internal const val TEST_PUSH_ERROR = "测试推送请求未确认，请稍后重试"

// 服务端或 SDK 异常可能回显请求内容，仅向界面传递已知的业务提示。
private val pushJobMessages = setOf(
    "已有进行中的任务，请先取消后再开启",
    "请先登录账号",
    "请先阅读并同意隐私政策",
    "请先启用开发者模式",
    "主账号已变更，请重新操作",
    "隐私授权已变更，请重新操作",
    "尚未获取推送注册 ID，请稍后重试",
    "通知权限未开启，请在系统设置中允许西瓜课表发送通知后重试",
)

internal fun pushJobErrorMessage(error: Exception, fallback: String): String =
    when (val message = error.message) {
        "推送服务初始化失败，请稍后重试" -> "尚未获取推送注册 ID，请稍后重试"
        in pushJobMessages -> message ?: fallback
        else -> fallback
    }
