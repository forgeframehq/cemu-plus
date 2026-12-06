package info.cemu.cemu.settings.customdrivers

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import info.cemu.cemu.R
import info.cemu.cemu.common.customdrivers.DriverMetadata
import info.cemu.cemu.common.ui.components.ScreenContentLazy
import info.cemu.cemu.common.ui.localization.tr
import kotlinx.coroutines.launch

@Composable
fun CustomDriversScreen(
    navigateBack: () -> Unit,
    customDriversViewModel: CustomDriversViewModel = viewModel(),
) {
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val installedDrivers by customDriversViewModel.installedDrivers.collectAsState()
    val isSystemDriverSelected by customDriversViewModel.isSystemDriverSelected.collectAsState()
    val isDriverInstallInProgress by customDriversViewModel.isDriverInstallInProgress.collectAsState()
    val context = LocalContext.current

    val downloadableDrivers by customDriversViewModel.downloadableDrivers.collectAsState()
    var showDriverDownloads by remember { mutableStateOf(false) }

    fun showMessage(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val onDownloadFinished: (DriverInstallStatus, String?) -> Unit = { status, name ->
        showMessage(
            when (status) {
                DriverInstallStatus.Installed -> tr("{0} is installed and in use", name ?: tr("The driver"))
                DriverInstallStatus.AlreadyInstalled -> tr("{0} was already installed, it is in use now", name ?: tr("The driver"))
                DriverInstallStatus.ErrorDownloading -> tr("Couldn't download the driver. Check your internet connection and try again")
                DriverInstallStatus.ErrorInstalling -> tr("The downloaded file isn't a driver Cemu can use, try another one")
            }
        )
    }

    val customDriversInstallLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult

            customDriversViewModel.installDriver(context, uri) { installStatus ->
                val message = when (installStatus) {
                    DriverInstallStatus.AlreadyInstalled -> tr("Driver already installed")
                    DriverInstallStatus.ErrorInstalling -> tr("Failed to install driver")
                    DriverInstallStatus.Installed -> tr("Driver installed successfully")
                    DriverInstallStatus.ErrorDownloading -> tr("Failed to download driver")
                }

                coroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message)
                }
            }
        }

    ScreenContentLazy(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        appBarText = tr("Custom drivers"),
        navigateBack = navigateBack,
        actions = {
            IconButton(onClick = { customDriversInstallLauncher.launch(arrayOf("application/zip")) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = null
                )
            }
        },
    ) {
        item {
            DownloadDriverCard(
                onDownloadRecommended = { customDriversViewModel.downloadAndInstallDriver(null, onDownloadFinished) },
                onChooseAnother = {
                    customDriversViewModel.loadDownloadableDrivers()
                    showDriverDownloads = true
                },
            )
        }
        item {
            SystemDriverListItem(
                selected = isSystemDriverSelected,
                onSelect = customDriversViewModel::setSystemDriverSelected
            )
        }
        items(installedDrivers) {
            CustomDriverListItem(
                driver = it,
                onDelete = { customDriversViewModel.deleteDriver(it) },
                onSelect = { customDriversViewModel.setDriverSelected(it) }
            )
        }
    }

    if (showDriverDownloads) {
        DriverDownloadsDialog(
            state = downloadableDrivers,
            onRetry = customDriversViewModel::loadDownloadableDrivers,
            onDriverPicked = {
                showDriverDownloads = false
                customDriversViewModel.downloadAndInstallDriver(it, onDownloadFinished)
            },
            onDismiss = { showDriverDownloads = false },
        )
    }

    if (isDriverInstallInProgress)
        DriverInstallProgressDialog()
}

// Turnip is the open source driver for Adreno GPUs like the one in the Odin 2, it is often faster and runs more
// games correctly than the driver that comes with the device
@Composable
private fun DownloadDriverCard(onDownloadRecommended: () -> Unit, onChooseAnother: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = tr("Download a Turnip driver"), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                text = tr("Turnip is a graphics driver made for Adreno GPUs like the one in the Odin 2. It often runs games faster and with fewer glitches than the driver that came with the device. The recommended one is downloaded, installed and used in one tap. If a game looks wrong, pick System driver again"),
                fontSize = 14.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.Button(onClick = onDownloadRecommended) {
                    Text(tr("Get the recommended driver"))
                }
                OutlinedButton(onClick = onChooseAnother) {
                    Text(tr("Choose another"))
                }
            }
        }
    }
}

@Composable
private fun DriverDownloadsDialog(
    state: DownloadableDriversState,
    onRetry: () -> Unit,
    onDriverPicked: (DownloadableDriver) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Download a driver")) },
        text = {
            when (state) {
                DownloadableDriversState.Idle, DownloadableDriversState.Loading -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(tr("Looking for the newest drivers"))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                DownloadableDriversState.Error -> Text(tr("Couldn't reach GitHub. Check your internet connection and try again"))

                is DownloadableDriversState.Loaded -> {
                    if (state.drivers.isEmpty()) {
                        Text(tr("No drivers were found right now, try again later"))
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.drivers) { driver -> DownloadableDriverItem(driver) { onDriverPicked(driver) } }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (state is DownloadableDriversState.Error) {
                TextButton(onClick = onRetry) { Text(tr("Try again")) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
        },
    )
}

@Composable
private fun DownloadableDriverItem(driver: DownloadableDriver, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = driver.releaseName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (driver.isRecommended) {
                    Text(
                        text = tr("Recommended"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Text(text = driver.fileName, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = listOf(driver.source.displayName, driver.publishedAt, "${driver.sizeBytes / (1024 * 1024)} MB")
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DriverInstallProgressDialog() {
    AlertDialog(
        title = {
            Text(tr("Installing"))
        },
        text = {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(tr("Installing driver in progress"))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )
            }
        },
        onDismissRequest = {},
        confirmButton = {},
        dismissButton = {}
    )
}

@Composable
private fun SystemDriverListItem(selected: Boolean, onSelect: () -> Unit) {
    DriverListItem(
        driverLabel = tr("System driver"),
        selected = selected,
        onSelect = onSelect
    )
}

@Composable
private fun CustomDriverListItem(driver: Driver, onDelete: () -> Unit, onSelect: () -> Unit) {
    var showDriverInfo by remember { mutableStateOf(false) }

    DriverListItem(
        driverLabel = driver.metadata.name,
        selected = driver.selected,
        onSelect = onSelect,
        labelExtraContent = {
            IconButton(onClick = { showDriverInfo = !showDriverInfo }) {
                Icon(
                    modifier = Modifier.rotate(if (showDriverInfo) 180f else 0f),
                    painter = painterResource(R.drawable.ic_arrow_drop_down),
                    contentDescription = null
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = null
                )
            }
        }
    ) {
        if (showDriverInfo) {
            DriverMetadataInfo(driver.metadata)
        }
    }
}

@Composable
private fun DriverListItem(
    driverLabel: String,
    selected: Boolean,
    onSelect: () -> Unit,
    labelExtraContent: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Card(
        modifier = Modifier
            .animateContentSize()
            .fillMaxWidth()
            .padding(8.dp),
        onClick = onSelect
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = onSelect)
            Text(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .basicMarquee(iterations = Int.MAX_VALUE)
                    .weight(1.0f),
                text = driverLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            labelExtraContent()
        }
        content()
    }
}

@Composable
private fun DriverMetadataInfo(metadata: DriverMetadata) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp)
    ) {
        DriverMetadataInfo(tr("Description"), metadata.description)
        DriverMetadataInfo(tr("Author"), metadata.author)
        DriverMetadataInfo(tr("Package version"), metadata.packageVersion)
        DriverMetadataInfo(tr("Vendor"), metadata.vendor)
        DriverMetadataInfo(tr("Driver version"), metadata.driverVersion)
        DriverMetadataInfo(tr("Min api"), metadata.minApi)
    }
}

@Composable
private fun <T> DriverMetadataInfo(label: String, info: T) {
    Text(
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 2.dp),
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium,
        text = label
    )
    Text(
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 2.dp),
        fontSize = 14.sp,
        text = info.toString(),
    )
}
