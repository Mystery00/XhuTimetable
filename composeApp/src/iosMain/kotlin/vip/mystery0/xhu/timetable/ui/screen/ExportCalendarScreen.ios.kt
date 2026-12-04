package vip.mystery0.xhu.timetable.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel
import vip.mystery0.xhu.timetable.base.HandleErrorMessage
import vip.mystery0.xhu.timetable.base.appName
import vip.mystery0.xhu.timetable.ui.component.StateScreen
import vip.mystery0.xhu.timetable.ui.component.dialog.XhuConfirmDialog
import vip.mystery0.xhu.timetable.ui.component.dialog.XhuSingleSelectDialog
import vip.mystery0.xhu.timetable.ui.component.dialog.rememberXhuDialogState
import vip.mystery0.xhu.timetable.ui.navigation.LocalNavController
import vip.mystery0.xhu.timetable.ui.theme.XhuColor
import vip.mystery0.xhu.timetable.ui.theme.XhuIcons
import vip.mystery0.xhu.timetable.viewmodel.IosCalendarAccountUi
import vip.mystery0.xhu.timetable.viewmodel.IosCalendarPermission
import vip.mystery0.xhu.timetable.viewmodel.IosExportCalendarViewModel
import xhutimetable.composeapp.generated.resources.Res
import xhutimetable.composeapp.generated.resources.state_no_data
import xhutimetable.composeapp.generated.resources.state_no_permission

@OptIn(ExperimentalMaterial3Api::class)
@Composable
actual fun ExportCalendarScreen() {
    val viewModel = koinViewModel<IosExportCalendarViewModel>()
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val permission by viewModel.permission.collectAsState()
    val listState by viewModel.listState.collectAsState()
    val actionState by viewModel.actionState.collectAsState()

    val openBottomSheet = rememberSaveable { mutableStateOf(false) }
    val deleteConfirmState = rememberXhuDialogState()
    var pendingDeleteAccount by remember { mutableStateOf<IosCalendarAccountUi?>(null) }

    LaunchedEffect(Unit) {
        viewModel.init()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionAndLoad()
    }

    LaunchedEffect(actionState.successMessage) {
        if (actionState.successMessage.isNotBlank()) {
            showToast(actionState.successMessage)
            viewModel.clearActionMessages()
        }
    }

    HandleErrorMessage(errorMessage = actionState.errorMessage) {
        viewModel.clearActionMessages()
    }

    HandleErrorMessage(errorMessage = listState.errorMessage) {
        viewModel.clearListError()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = "日历导出管理",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                painter = XhuIcons.back,
                                contentDescription = "返回",
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    },
                )
            },
        ) { paddingValues ->
            val pullToRefreshState = rememberPullToRefreshState()
            val layoutDirection = LocalLayoutDirection.current
            val bottomPadding = paddingValues.calculateBottomPadding()

            Box(
                modifier = Modifier
                    .padding(
                        top = paddingValues.calculateTopPadding(),
                        start = paddingValues.calculateStartPadding(layoutDirection),
                        end = paddingValues.calculateEndPadding(layoutDirection),
                    )
                    .fillMaxSize(),
            ) {
                if (permission == IosCalendarPermission.GRANTED) {
                    PullToRefreshBox(
                        state = pullToRefreshState,
                        isRefreshing = listState.loading,
                        onRefresh = { viewModel.loadCalendarList() },
                        indicator = {
                            PullToRefreshDefaults.LoadingIndicator(
                                state = pullToRefreshState,
                                isRefreshing = listState.loading,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        },
                    ) {
                        val list = listState.list
                        if (list.isEmpty() && !listState.loading) {
                            StateScreen(
                                modifier = Modifier.padding(bottom = bottomPadding),
                                title = "暂无已导出的日历账户",
                                subtitle = "点击右下角 + 按钮将本学期课程导出至系统日历",
                                imageRes = painterResource(Res.drawable.state_no_data),
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 10.dp,
                                    bottom = 88.dp + bottomPadding,
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(list, key = { it.calendarId }) { item ->
                                    IosCalendarAccountCard(
                                        item = item,
                                        onDeleteClick = {
                                            pendingDeleteAccount = item
                                            deleteConfirmState.show()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    FloatingActionButton(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 20.dp, bottom = 20.dp + bottomPadding),
                        onClick = {
                            if (!listState.loading && !actionState.loading) {
                                openBottomSheet.value = true
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "导出新日历",
                        )
                    }

                    IosExportCalendarBottomSheet(
                        viewModel = viewModel,
                        openBottomSheet = openBottomSheet,
                        scope = scope,
                    )
                } else {
                    val isDenied = permission == IosCalendarPermission.DENIED
                    StateScreen(
                        modifier = Modifier.padding(bottom = bottomPadding),
                        title = "需要日历完全访问权限",
                        subtitle = if (isDenied) {
                            "请在系统设置中将${appName()}的日历权限设为“完全访问”，以导出并管理课表日历。"
                        } else {
                            "将课程导出到系统日历功能需要向${appName()}授予日历完全访问权限。"
                        },
                        buttonText = if (isDenied) "前往系统设置" else "前往授权",
                        imageRes = painterResource(Res.drawable.state_no_permission),
                        onButtonClick = { viewModel.requestPermissionOrOpenSettings() },
                    )
                }
            }
        }

        // 使用页面内浮层展示导出进度，避免 iOS 短时 Modal Dialog 关闭卡顿
        if (actionState.loading) {
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier.padding(horizontal = 36.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(44.dp))
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = actionState.loadingText.ifBlank { "正在处理…" },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }

    pendingDeleteAccount?.let { account ->
        val titleText = if (account.studentId.isNotBlank()) {
            "${account.studentName} (${account.studentId})"
        } else {
            account.displayName
        }
        XhuConfirmDialog(
            state = deleteConfirmState,
            title = "删除导出日历",
            message = "确认删除「$titleText」在系统日历中的 ${account.eventCount} 个课程日程吗？",
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            confirmText = "确认删除",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteCalendar(account.calendarId)
                pendingDeleteAccount = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IosExportCalendarBottomSheet(
    viewModel: IosExportCalendarViewModel,
    openBottomSheet: MutableState<Boolean>,
    scope: CoroutineScope,
) {
    val userSelect by viewModel.userSelect.select.collectAsState()
    val actionState by viewModel.actionState.collectAsState()

    val userDialogState = rememberXhuDialogState()
    val reminderDialogState = rememberXhuDialogState()
    val overwriteConfirmState = rememberXhuDialogState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var includeCustomCourse by remember { mutableStateOf(false) }
    var includeCustomThing by remember { mutableStateOf(false) }
    val reminder = remember { mutableStateListOf<Int>() }
    var existingCalendarTitle by remember { mutableStateOf<String?>(null) }
    var checkingExisting by remember { mutableStateOf(false) }

    XhuSingleSelectDialog(
        state = userDialogState,
        title = "选择要导出的账号",
        options = userSelect,
        selectedIndex = userSelect.indexOfFirst { it.selected },
        itemLabel = { "${it.userName} (${it.studentId})" },
        onSelect = { _, item -> viewModel.selectUser(item.studentId) },
    )

    val reminderOptions = listOf(5, 10, 15, 20, 30)
    XhuSingleSelectDialog(
        state = reminderDialogState,
        title = "添加课前提醒时间",
        options = reminderOptions,
        selectedIndex = -1,
        itemLabel = { "开始前 $it 分钟提醒" },
        onSelect = { _, minutes ->
            if (!reminder.contains(minutes)) {
                reminder.add(minutes)
                reminder.sort()
            }
        },
    )

    existingCalendarTitle?.let { conflictTitle ->
        XhuConfirmDialog(
            state = overwriteConfirmState,
            title = "已存在同名日历",
            message = "系统日历中已存在「$conflictTitle」，继续导出将会删除旧日历及其日程并重新创建，是否继续？",
            icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null) },
            confirmText = "覆盖导出",
            isDestructive = true,
            onDismiss = { existingCalendarTitle = null },
            onConfirm = {
                existingCalendarTitle = null
                openBottomSheet.value = false
                viewModel.exportCalendar(
                    includeCustomCourse = includeCustomCourse,
                    includeCustomThing = includeCustomThing,
                    reminderList = reminder.toList(),
                )
            },
        )
    }

    fun dismissSheet() {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) {
                openBottomSheet.value = false
            }
        }
    }

    if (!openBottomSheet.value) return

    ModalBottomSheet(
        onDismissRequest = { openBottomSheet.value = false },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { dismissSheet() }) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭")
                }
                Text(
                    text = "导出到系统日历",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = !actionState.loading && !checkingExisting,
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        if (checkingExisting || actionState.loading) return@Button
                        scope.launch {
                            checkingExisting = true
                            val conflictTitle = try {
                                viewModel.findExistingCalendarTitle()
                            } finally {
                                checkingExisting = false
                            }
                            if (!conflictTitle.isNullOrBlank()) {
                                existingCalendarTitle = conflictTitle
                                overwriteConfirmState.show()
                            } else {
                                openBottomSheet.value = false
                                viewModel.exportCalendar(
                                    includeCustomCourse = includeCustomCourse,
                                    includeCustomThing = includeCustomThing,
                                    reminderList = reminder.toList(),
                                )
                            }
                        }
                    },
                ) {
                    Text("开始导出")
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val selected = userSelect.firstOrNull { it.selected }
                    FilterSelectorRow(
                        icon = Icons.Rounded.Person,
                        label = "导出账号",
                        value = selected?.let { "${it.userName} (${it.studentId})" } ?: "请选择账号",
                        highlighted = selected != null,
                        onClick = { userDialogState.show() },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "包含自定义课程",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = includeCustomCourse,
                            onCheckedChange = { includeCustomCourse = it },
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "包含自定义事项",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = includeCustomThing,
                            onCheckedChange = { includeCustomThing = it },
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "课前日程提醒",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { reminderDialogState.show() }) {
                            Text("添加提醒")
                        }
                    }
                    if (reminder.isEmpty()) {
                        Text(
                            text = "未设置提醒（点击右上角添加）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    } else {
                        reminder.forEach { minutes ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "开始前 $minutes 分钟提醒",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { reminder.remove(minutes) },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "移除提醒",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IosCalendarAccountCard(
    item: IosCalendarAccountUi,
    onDeleteClick: () -> Unit,
) {
    val primaryTitle = if (item.studentName.isNotBlank() && item.studentId.isNotBlank()) {
        "${item.studentName} (${item.studentId})"
    } else {
        item.displayName
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = XhuColor.cardBackground),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                modifier = Modifier.size(36.dp),
                color = item.color,
            ) {}
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = primaryTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "共导出 ${item.eventCount} 个日程事项",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalIconButton(
                onClick = onDeleteClick,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除日历",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
