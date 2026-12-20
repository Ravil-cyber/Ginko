package io.github.hazymorning.ginko.ui.settings

import android.content.ClipData
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.hazymorning.ginko.R
import io.github.hazymorning.ginko.appupdate.UpdateMessages
import io.github.hazymorning.ginko.appupdate.UpdateState
import io.github.hazymorning.ginko.settings.HomeAssistantSettings
import io.github.hazymorning.ginko.ui.common.AppSnackbarHost
import io.github.hazymorning.ginko.ui.common.BackButton
import io.github.hazymorning.ginko.ui.common.FieldShape
import io.github.hazymorning.ginko.ui.common.Group
import io.github.hazymorning.ginko.ui.common.GroupCard
import io.github.hazymorning.ginko.ui.common.GroupItem
import io.github.hazymorning.ginko.ui.common.GroupSwitchItem
import io.github.hazymorning.ginko.ui.common.GroupTitle
import io.github.hazymorning.ginko.ui.common.Loader
import io.github.hazymorning.ginko.ui.common.screenBarColors
import io.github.hazymorning.ginko.ui.common.withoutBottom
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onSignIn: (String) -> Unit,
    onOpenPrivacy: () -> Unit,
    openPlace: Boolean = false,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val blocked by viewModel.liveServiceBlocked.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    UpdateMessages(snackbar)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val background = MaterialTheme.colorScheme.background
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { BackButton(onBack) },
                colors = screenBarColors(background),
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { AppSnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding.withoutBottom())
                .verticalScroll(rememberScrollState())
                .padding(bottom = padding.calculateBottomPadding() + 32.dp),
        ) {
            GroupTitle(stringResource(R.string.settings_section_weather))
            PlaceSection(viewModel, settings.place, openPlace)
            GroupTitle(stringResource(R.string.settings_ha_title))
            HomeAssistantSection(viewModel, settings.homeAssistant, onSignIn)
            GroupTitle(stringResource(R.string.settings_section_updates))
            Group {
                GroupSwitchItem(
                    index = 0,
                    count = 2,
                    headline = stringResource(R.string.settings_live_updates),
                    checked = settings.liveUpdates,
                    onCheckedChange = viewModel::setLiveUpdates,
                    icon = R.drawable.ic_update,
                    supporting = {
                        if (blocked && settings.liveUpdates) {
                            Text(
                                stringResource(R.string.settings_live_updates_blocked),
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        } else {
                            Text(stringResource(R.string.settings_live_updates_text))
                        }
                    },
                )
                BatteryOptimization(index = 1, count = 2)
            }
            GroupTitle(stringResource(R.string.updates_title))
            UpdatesSection(viewModel, settings.lookForUpdates)
            GroupTitle(stringResource(R.string.settings_section_about))
            About(viewModel, snackbar, onOpenPrivacy)
        }
    }
}

@Composable
private fun UpdatesSection(viewModel: SettingsViewModel, lookAtStart: Boolean) {
    val state = viewModel.update.collectAsStateWithLifecycle().value
    val version = stringResource(R.string.app_version)
    val busy = state == UpdateState.Checking || state is UpdateState.Downloading
    Group {
        GroupItem(
            index = 0,
            count = 2,
            headline =
                when (state) {
                    UpdateState.Checking -> stringResource(R.string.updates_looking)
                    is UpdateState.Available -> stringResource(R.string.updates_install)
                    is UpdateState.Downloading -> stringResource(R.string.updates_downloading, state.update.version)
                    else -> stringResource(R.string.updates_look)
                },
            supporting =
                when (state) {
                    UpdateState.Newest -> stringResource(R.string.updates_version_newest, version)

                    is UpdateState.Available -> stringResource(R.string.updates_available, state.version)

                    is UpdateState.Downloading ->
                        stringResource(R.string.updates_downloading_percent, (state.progress * PERCENT).toInt())

                    UpdateState.Failed -> stringResource(R.string.updates_failed)

                    else -> stringResource(R.string.updates_version, version)
                },
            supportingColor = if (state == UpdateState.Failed) MaterialTheme.colorScheme.error else Color.Unspecified,
            icon = R.drawable.ic_download,
            onClick =
                when {
                    busy -> null
                    state is UpdateState.Available -> ({ viewModel.installUpdate(state) })
                    else -> viewModel::checkForUpdate
                },
            trailing = if (busy) ({ Loader(size = 20.dp) }) else null,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        GroupSwitchItem(
            index = 1,
            count = 2,
            headline = stringResource(R.string.updates_at_start),
            checked = lookAtStart,
            onCheckedChange = viewModel::setLookForUpdates,
        )
    }
}

private const val PERCENT = 100

@Composable
private fun About(viewModel: SettingsViewModel, snackbar: SnackbarHostState, onOpenPrivacy: () -> Unit) {
    var licenses by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    Group {
        GroupItem(
            index = 0,
            count = 3,
            headline = stringResource(R.string.privacy_title),
            icon = R.drawable.ic_privacy,
            onClick = onOpenPrivacy,
            trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
        )
        GroupItem(
            index = 1,
            count = 3,
            headline = stringResource(R.string.settings_about_licenses),
            icon = R.drawable.ic_license,
            onClick = { licenses = true },
        )
        GroupItem(
            index = 2,
            count = 3,
            headline = stringResource(R.string.settings_diagnostics),
            supporting = stringResource(R.string.settings_diagnostics_text),
            icon = R.drawable.ic_content_copy,
            onClick = {
                scope.launch {
                    val label = resources.getString(R.string.settings_diagnostics_label)
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, viewModel.diagnosticInfo())))
                    // From Android 13 on, the system confirms a copy itself.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        snackbar.showSnackbar(resources.getString(R.string.settings_diagnostics_copied))
                    }
                }
            },
        )
    }
    if (licenses) {
        AlertDialog(
            onDismissRequest = { licenses = false },
            title = { Text(stringResource(R.string.settings_about_licenses)) },
            text = { Text(stringResource(R.string.settings_about_credits)) },
            confirmButton = {
                TextButton(onClick = { licenses = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

@Composable
private fun BatteryOptimization(index: Int, count: Int) {
    val context = LocalContext.current
    var exempt by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        exempt = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
    GroupItem(
        index = index,
        count = count,
        headline = stringResource(R.string.settings_battery),
        supporting =
            stringResource(
                if (exempt) R.string.settings_battery_exempt else R.string.settings_battery_optimized,
            ),
        supportingColor = if (exempt) Color.Unspecified else MaterialTheme.colorScheme.tertiary,
        icon = R.drawable.ic_energy,
        onClick = { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
        trailing = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
    )
}

@Composable
private fun HomeAssistantSection(
    viewModel: SettingsViewModel,
    stored: HomeAssistantSettings?,
    onSignIn: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<NetworkAction?>(null) }
    val runNow: (NetworkAction) -> Unit = { action ->
        when (action) {
            NetworkAction.DISCOVER -> viewModel.discover()
            NetworkAction.SIGN_IN -> viewModel.prepareSignIn()
            NetworkAction.TEST -> viewModel.test()
            NetworkAction.SAVE -> viewModel.save()
        }
    }
    // Runs either way; a denial shows up as a network error.
    val localNetwork =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            pending?.let(runNow)
            pending = null
        }
    val run: (NetworkAction) -> Unit = { action ->
        scope.launch {
            val ask =
                if (action == NetworkAction.DISCOVER) {
                    viewModel.discoveryNeedsPermission()
                } else {
                    viewModel.needsLocalNetworkPermission()
                }
            if (ask) {
                pending = action
                localNetwork.launch(LOCAL_NETWORK_PERMISSION)
            } else {
                runNow(action)
            }
        }
    }
    LaunchedEffect(viewModel.signInTarget) {
        viewModel.signInTarget?.let { target ->
            viewModel.signInOpened()
            onSignIn(target)
        }
    }
    Group {
        if (stored != null) {
            GroupItem(
                index = 0,
                count = 2,
                headline =
                    if (stored.userName.isNullOrBlank()) {
                        stringResource(R.string.settings_ha_connected, stored.url)
                    } else {
                        stringResource(R.string.settings_ha_connected_as, stored.url, stored.userName)
                    },
                icon = R.drawable.ic_home,
            )
            GroupItem(
                index = 1,
                count = 2,
                headline = stringResource(R.string.settings_ha_sign_out),
                icon = R.drawable.ic_logout,
                onClick = viewModel::signOut,
            )
        } else {
            val servers = viewModel.servers
            val count = servers.size + 3
            GroupItem(
                index = 0,
                count = count,
                headline = stringResource(R.string.settings_ha_not_connected),
                supporting = stringResource(R.string.settings_ha_text),
                icon = R.drawable.ic_home,
            )
            servers.forEachIndexed { index, server ->
                GroupItem(
                    index = index + 1,
                    count = count,
                    headline = server.name,
                    supporting = server.url,
                    icon = R.drawable.ic_dns,
                    onClick = { viewModel.select(server) },
                    trailing =
                        if (viewModel.url.trim() == server.url) {
                            { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                        } else {
                            null
                        },
                )
            }
            DiscoveryItem(viewModel, index = servers.size + 1, count = count) { run(NetworkAction.DISCOVER) }
            GroupCard(index = count - 1, count = count) {
                OutlinedTextField(
                    value = viewModel.url,
                    onValueChange = { viewModel.url = it },
                    label = { Text(stringResource(R.string.settings_ha_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = FieldShape,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { run(NetworkAction.SIGN_IN) }) {
                        Text(stringResource(R.string.settings_ha_sign_in))
                    }
                    TextButton(onClick = { viewModel.tokenEntry = !viewModel.tokenEntry }) {
                        Text(stringResource(R.string.settings_ha_with_token))
                    }
                }
                if (viewModel.tokenEntry) TokenEntry(viewModel, run)
            }
        }
    }
    Status(viewModel.status)
}

@Composable
private fun DiscoveryItem(viewModel: SettingsViewModel, index: Int, count: Int, onDiscover: () -> Unit) {
    when (val state = viewModel.discoveryState) {
        SettingsViewModel.DiscoveryState.Running -> {
            GroupItem(
                index = index,
                count = count,
                headline = stringResource(R.string.settings_ha_searching),
                icon = R.drawable.ic_wifi_find,
                trailing = { Loader(size = 20.dp) },
            )
        }

        SettingsViewModel.DiscoveryState.Idle -> {
            GroupItem(
                index = index,
                count = count,
                headline = stringResource(R.string.settings_ha_search),
                icon = R.drawable.ic_wifi_find,
                onClick = onDiscover,
            )
        }

        SettingsViewModel.DiscoveryState.Done, SettingsViewModel.DiscoveryState.Failed -> {
            val nothing =
                when {
                    viewModel.servers.isNotEmpty() -> null

                    state == SettingsViewModel.DiscoveryState.Failed -> stringResource(
                        R.string.settings_ha_search_failed,
                    )

                    else -> stringResource(R.string.settings_ha_none_found)
                }
            GroupItem(
                index = index,
                count = count,
                headline = stringResource(R.string.settings_ha_search_again),
                supporting = nothing,
                icon = R.drawable.ic_wifi_find,
                onClick = onDiscover,
            )
        }
    }
}

@Composable
private fun Status(status: HomeAssistantStatus) {
    val (text, color) =
        when (status) {
            HomeAssistantStatus.Idle -> return

            HomeAssistantStatus.Working -> {
                stringResource(R.string.settings_ha_testing) to
                    MaterialTheme.colorScheme.onSurfaceVariant
            }

            is HomeAssistantStatus.Done -> status.message to MaterialTheme.colorScheme.primary

            is HomeAssistantStatus.Failed -> status.message to MaterialTheme.colorScheme.error
        }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
    )
}

@Composable
private fun TokenEntry(viewModel: SettingsViewModel, run: (NetworkAction) -> Unit) {
    OutlinedSecureTextField(
        state = viewModel.token,
        label = { Text(stringResource(R.string.settings_ha_token)) },
        supportingText = {
            if (viewModel.storedTokenUnreadable) Text(stringResource(R.string.settings_ha_token_unreadable))
        },
        shape = FieldShape,
        modifier = Modifier.fillMaxWidth(),
    )
    if (viewModel.insecure) {
        Text(
            stringResource(R.string.settings_ha_insecure),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { run(NetworkAction.TEST) }) { Text(stringResource(R.string.settings_ha_test)) }
        Button(onClick = { run(NetworkAction.SAVE) }) { Text(stringResource(R.string.settings_ha_save)) }
    }
}

private enum class NetworkAction { DISCOVER, SIGN_IN, TEST, SAVE }

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
