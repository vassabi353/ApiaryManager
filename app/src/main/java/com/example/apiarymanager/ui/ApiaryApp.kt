package com.example.apiarymanager.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.sp
import com.example.apiarymanager.R
import com.example.apiarymanager.ui.theme.ApiaryManagerTheme
import kotlinx.coroutines.launch

private enum class Section(val label: String, @param:DrawableRes val icon: Int) {
    Apiaries("Пасеки", R.drawable.ic_apiaries),
    Inspection("Осмотр", R.drawable.ic_inspection),
    Calendar("Календарь", R.drawable.ic_calendar),
    Statistics("Статистика", R.drawable.ic_statistics),
}

/**
 * Хранит выбранную вкладку и путь от пасеки до осмотра при пересоздании Activity.
 * У вложенной формы осмотра и формы на отдельной вкладке независимые черновики.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ApiaryApp() {
    var section by rememberSaveable { mutableStateOf(Section.Apiaries) }
    var apiaryId by rememberSaveable { mutableStateOf<String?>(null) }
    var hiveId by rememberSaveable { mutableStateOf<String?>(null) }
    var inspectionFromHive by rememberSaveable { mutableStateOf(false) }
    val apiary = demoApiaries.find { it.id == apiaryId }
    val hive = demoHives.find { it.id == hiveId }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val screenState = rememberSaveableStateHolder()

    val isNested = section == Section.Apiaries && apiary != null
    val title = when {
        inspectionFromHive || section == Section.Inspection -> "Новый осмотр"
        section == Section.Apiaries && hive != null -> hive.name
        isNested -> "Ульи пасеки"
        else -> section.label
    }

    fun goBack() {
        when {
            inspectionFromHive -> inspectionFromHive = false
            section != Section.Apiaries -> section = Section.Apiaries
            hiveId != null -> hiveId = null
            else -> apiaryId = null
        }
    }

    fun completeInspection() {
        if (inspectionFromHive) inspectionFromHive = false else section = Section.Apiaries
        scope.launch { snackbar.showSnackbar("Форма осмотра заполнена") }
    }

    BackHandler(enabled = isNested || section != Section.Apiaries, onBack = ::goBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 2) },
                navigationIcon = {
                    if (isNested) {
                        IconButton(onClick = ::goBack) {
                            Icon(painterResource(R.drawable.ic_back), contentDescription = "Назад")
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (!isNested) {
                NavigationBar {
                    Section.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = section == destination,
                            onClick = { section = destination },
                            icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                            label = {
                                Text(
                                    destination.label,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 12.sp),
                                )
                            },
                            alwaysShowLabel = true,
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            when (section) {
                Section.Apiaries -> when {
                    inspectionFromHive && hive != null -> InspectionScreen(hive.id, ::completeInspection)
                    hive != null -> screenState.SaveableStateProvider("hive/${hive.id}") {
                        HiveScreen(hive, onInspect = { inspectionFromHive = true })
                    }
                    apiary != null -> screenState.SaveableStateProvider("apiary/${apiary.id}") {
                        HivesScreen(apiary, onOpenHive = { hiveId = it })
                    }
                    else -> screenState.SaveableStateProvider("apiaries") {
                        ApiariesScreen(onOpenApiary = { apiaryId = it })
                    }
                }
                Section.Inspection -> screenState.SaveableStateProvider("inspection") {
                    InspectionScreen(onComplete = ::completeInspection)
                }
                Section.Calendar -> screenState.SaveableStateProvider("calendar") {
                    CalendarScreen()
                }
                Section.Statistics -> screenState.SaveableStateProvider("statistics") {
                    StatisticsScreen()
                }
            }
        }
    }
}

@Preview(showBackground = true, locale = "ru")
@Composable
private fun ApiaryAppPreview() {
    ApiaryManagerTheme { ApiaryApp() }
}
