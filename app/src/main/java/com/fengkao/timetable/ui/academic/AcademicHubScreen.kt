package com.fengkao.timetable.ui.academic

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.EventSeat
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as composeViewModel
import com.fengkao.timetable.ui.MainViewModel
import com.fengkao.timetable.ui.navigation.PageStack
import com.fengkao.timetable.ui.profile.SettingsItem
import com.fengkao.timetable.ui.profile.SettingsPage
import com.fengkao.timetable.ui.profile.SettingsSection
import com.fengkao.timetable.ui.profile.SettingsTheme
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.xuexitong.XuexitongStudySections
import com.fengkao.timetable.ui.xuexitong.XuexitongViewModel
import com.fengkao.timetable.ui.xuexitong.XuexitongWorkListPage

/** 「学习」页的子页面。与 ProfilePage 分开，标题与入口都属于这个页签。 */
private enum class HubPage(val title: String) {
    HOME("学习"), WORK_LIST("学习通未完成集合"), EMPTY_ROOMS("空闲教室"), SCORES("成绩查询"), EXAMS("考试安排"),
    MESSAGES("调课通知"), COURSE_SELECT("选课与抢课");

    companion object {
        /** 外部（我的 / 桌面组件）传进来的目标键 → 子页面 */
        fun ofKey(key: String?): HubPage? = entries.firstOrNull { it.name == key }?.takeIf { it != HOME }
    }
}

@Composable
fun AcademicHubScreen(
    main: MainViewModel,
    xuexitongModel: XuexitongViewModel,
    onOpenAccount: () -> Unit = {},
) {
    val academic: AcademicViewModel = composeViewModel()
    val mainState by main.state.collectAsStateWithLifecycle()
    val xuexitongState by xuexitongModel.state.collectAsStateWithLifecycle()
    var stack by rememberSaveable { mutableStateOf(listOf(HubPage.HOME.name)) }
    fun go(page: HubPage) { if (stack.lastOrNull() != page.name) stack = stack + page.name }
    fun back() { stack = if (stack.size > 1) stack.dropLast(1) else listOf(HubPage.HOME.name) }

    // 从「我的」或其它入口跳过来：直接落到指定子页
    LaunchedEffect(mainState.academicTarget) {
        val target = HubPage.ofKey(mainState.academicTarget) ?: return@LaunchedEffect
        main.consumeAcademicTarget()
        stack = listOf(HubPage.HOME.name, target.name)
    }
    // 桌面组件/通知点击打开学习通通知中心时，确保先回到「学习」主页以便展开抽屉
    LaunchedEffect(mainState.openNoticesRequested) {
        if (mainState.openNoticesRequested && stack.size > 1) {
            stack = listOf(HubPage.HOME.name)
        }
    }

    SettingsTheme {
        PageStack(stack, ::back) { key ->
            val page = HubPage.entries.firstOrNull { it.name == key } ?: HubPage.HOME
            // key：切换子页时重建，避免继承上一页的滚动位置（标题被顶出屏幕）
            androidx.compose.runtime.key(page.name) {
            if (page == HubPage.WORK_LIST) {
                XuexitongWorkListPage(model = xuexitongModel, onBack = ::back)
            } else {
            SettingsPage(
                title = page.title,
                onBack = if (page == HubPage.HOME) null else ::back,
                actions = {
                    if (page == HubPage.HOME && xuexitongState.loggedIn && !xuexitongState.sessionExpired) {
                        IconButton(onClick = { xuexitongModel.refresh() }, enabled = !xuexitongState.busy) {
                            if (xuexitongState.busy) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = BrandGreen)
                            } else {
                                Icon(Icons.Outlined.Refresh, "刷新学习通", tint = InkGray)
                            }
                        }
                    }
                },
            ) {
                when (page) {
                    HubPage.HOME -> XuexitongStudySections(
                        main = main,
                        model = xuexitongModel,
                        onOpenAccount = onOpenAccount,
                        onOpenWorkList = { go(HubPage.WORK_LIST) },
                        academicSection = {
                            SettingsSection("教务查询与选课") {
                                SettingsItem("空闲教室", Icons.Outlined.MeetingRoom, "按周次、节次与教学楼查自习教室", divider = true) { go(HubPage.EMPTY_ROOMS) }
                                SettingsItem("成绩查询", Icons.Outlined.Assessment, "各学期成绩、绩点统计与成绩单导出", divider = true) { go(HubPage.SCORES) }
                                SettingsItem("考试安排", Icons.Outlined.Quiz, "考试时间、座位号与手动新增考试", divider = true) { go(HubPage.EXAMS) }
                                SettingsItem("选课与抢课", Icons.Outlined.EventSeat, "可选课程、退课与守护式自动抢课队列", divider = true) { go(HubPage.COURSE_SELECT) }
                                SettingsItem("调课通知", Icons.Outlined.Campaign, "调课、改课等教务通知") { go(HubPage.MESSAGES) }
                            }
                        },
                    )
                    HubPage.EMPTY_ROOMS -> EmptyRoomsPage(academic, academic.currentTerm, mainState.settings)
                    HubPage.SCORES -> ScoresPage(academic, academic.currentTerm, mainState.settings)
                    HubPage.EXAMS -> ExamsPage(academic, academic.currentTerm, mainState.settings)
                    HubPage.MESSAGES -> MessagesPage(academic)
                    HubPage.COURSE_SELECT -> CourseSelectionScreen(academic.currentTerm, mainState.settings)
                    HubPage.WORK_LIST -> Unit
                }
            }
            }
            }
        }
    }
}

