@file:OptIn(ExperimentalPathApi::class, ExperimentalUuidApi::class)

package info.cemu.cemu.settings.customdrivers

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import info.cemu.cemu.common.customdrivers.DriverMetadata
import info.cemu.cemu.common.customdrivers.META_FILE_NAME
import info.cemu.cemu.common.customdrivers.SUPPORTED_SCHEMA_VERSION
import info.cemu.cemu.common.customdrivers.getCustomDriversDir
import info.cemu.cemu.common.customdrivers.parseInstalledDrivers
import info.cemu.cemu.common.io.decodeJsonFromFile
import info.cemu.cemu.common.io.unzip
import info.cemu.cemu.nativeinterface.NativeActiveSettings
import info.cemu.cemu.nativeinterface.NativeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class Driver(
    val path: String,
    val metadata: DriverMetadata,
    val selected: Boolean = false,
)

enum class DriverInstallStatus {
    Installed,
    AlreadyInstalled,
    ErrorInstalling,
    ErrorDownloading,
}

sealed interface DownloadableDriversState {
    data object Idle : DownloadableDriversState
    data object Loading : DownloadableDriversState
    data object Error : DownloadableDriversState
    data class Loaded(val drivers: List<DownloadableDriver>) : DownloadableDriversState
}

class CustomDriversViewModel : ViewModel() {
    private val selectedDriverPath = MutableStateFlow(NativeSettings.getCustomDriverPath())
    val isSystemDriverSelected = selectedDriverPath.map { it == null }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false
    )

    private val _installedDrivers = MutableStateFlow<List<Driver>>(emptyList())
    val installedDrivers = _installedDrivers.asStateFlow()

    init {
        viewModelScope.launch {
            val selectedDriver = selectedDriverPath.value

            _installedDrivers.value = parseInstalledDrivers().map {
                Driver(
                    it.path,
                    it.metadata,
                    selected = selectedDriver == it.path,
                )
            }
        }
    }

    private val _isDriverInstallInProgress = MutableStateFlow(false)
    val isDriverInstallInProgress = _isDriverInstallInProgress.asStateFlow()

    fun installDriver(
        context: Context,
        driverZipUri: Uri,
        onInstallFinished: (DriverInstallStatus) -> Unit,
    ) {
        _isDriverInstallInProgress.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (status, _) = installFromStream { context.contentResolver.openInputStream(driverZipUri) }
                onInstallFinished(status)
            } finally {
                _isDriverInstallInProgress.value = false
            }
        }
    }

    // unpacks a driver package into its own folder and adds it to the list. The installed driver comes back with
    // the status when it was installed
    private suspend fun installFromStream(openStream: () -> InputStream?): Pair<DriverInstallStatus, Driver?> =
        withContext(Dispatchers.IO) {
            val tempDir =
                Path(NativeActiveSettings.getUserDataPath()).resolve(Uuid.random().toString())

            try {
                tempDir.createDirectories()

                openStream()?.use {
                    unzip(it, tempDir)
                }

                val metadata =
                    decodeJsonFromFile<DriverMetadata>(tempDir.resolve(META_FILE_NAME).toFile())
                if (metadata == null
                    || metadata.minApi > Build.VERSION.SDK_INT
                    || metadata.schemaVersion != SUPPORTED_SCHEMA_VERSION
                    || !tempDir.resolve(metadata.libraryName).exists()
                ) {
                    tempDir.deleteRecursively()
                    return@withContext DriverInstallStatus.ErrorInstalling to null
                }

                _installedDrivers.value.firstOrNull { it.metadata == metadata }?.let {
                    tempDir.deleteRecursively()
                    return@withContext DriverInstallStatus.AlreadyInstalled to it
                }

                val customDriversDir = getCustomDriversDir()
                customDriversDir.createDirectories()
                val driverPath = tempDir.moveTo(customDriversDir.resolve(tempDir.fileName))

                val driver = Driver(
                    metadata = metadata,
                    path = driverPath.toString(),
                )
                _installedDrivers.value = _installedDrivers.value.toMutableList().apply {
                    add(driver)
                    sortBy { it.metadata.name }
                }

                DriverInstallStatus.Installed to driver
            } catch (exception: Exception) {
                tempDir.deleteRecursively()
                DriverInstallStatus.ErrorInstalling to null
            }
        }

    private val driverDownloader = DriverDownloader()

    private val _downloadableDrivers = MutableStateFlow<DownloadableDriversState>(DownloadableDriversState.Idle)
    val downloadableDrivers = _downloadableDrivers.asStateFlow()

    fun loadDownloadableDrivers() {
        if (_downloadableDrivers.value is DownloadableDriversState.Loading) return
        _downloadableDrivers.value = DownloadableDriversState.Loading
        viewModelScope.launch {
            val drivers = driverDownloader.fetchDrivers()
            _downloadableDrivers.value = when {
                drivers == null -> DownloadableDriversState.Error
                else -> DownloadableDriversState.Loaded(drivers)
            }
        }
    }

    // downloads the driver, installs it and uses it right away. With no driver given, the recommended one is
    // looked up first
    fun downloadAndInstallDriver(
        downloadableDriver: DownloadableDriver?,
        onInstallFinished: (DriverInstallStatus, String?) -> Unit,
    ) {
        if (_isDriverInstallInProgress.value) return
        _isDriverInstallInProgress.value = true
        viewModelScope.launch {
            try {
                val driverToDownload = downloadableDriver
                    ?: driverDownloader.fetchDrivers()?.let { drivers -> drivers.firstOrNull { it.isRecommended } ?: drivers.firstOrNull() }
                if (driverToDownload == null) {
                    onInstallFinished(DriverInstallStatus.ErrorDownloading, null)
                    return@launch
                }
                val bytes = driverDownloader.download(driverToDownload)
                if (bytes == null) {
                    onInstallFinished(DriverInstallStatus.ErrorDownloading, null)
                    return@launch
                }
                val (status, driver) = installFromStream { bytes.inputStream() }
                if (driver != null) {
                    setDriverSelected(_installedDrivers.value.firstOrNull { it.path == driver.path } ?: driver)
                }
                onInstallFinished(status, driver?.metadata?.name)
            } finally {
                _isDriverInstallInProgress.value = false
            }
        }
    }

    fun deleteDriver(driver: Driver) {
        if (!_installedDrivers.value.any { it == driver })
            return

        _installedDrivers.value -= driver
        if (selectedDriverPath.value == driver.path) {
            selectedDriverPath.value = null
            NativeSettings.setCustomDriverPath(null)
        }

        viewModelScope.launch(Dispatchers.IO) {
            Path(driver.path).toFile().deleteRecursively()
        }
    }

    fun setSystemDriverSelected() {
        if (selectedDriverPath.value == null)
            return

        val installedDrivers = _installedDrivers.value.toMutableList()
        val oldSelectedDriverIndex = installedDrivers.indexOfFirst { it.selected }
        if (oldSelectedDriverIndex != -1) {
            installedDrivers[oldSelectedDriverIndex] =
                installedDrivers[oldSelectedDriverIndex].copy(selected = false)
            _installedDrivers.value = installedDrivers
        }

        selectedDriverPath.value = null
        NativeSettings.setCustomDriverPath(null)
    }

    fun setDriverSelected(driver: Driver) {
        if (selectedDriverPath.value == driver.path)
            return

        val installedDrivers = _installedDrivers.value.toMutableList()

        val oldSelectedDriverIndex = installedDrivers.indexOfFirst { it.selected }
        if (oldSelectedDriverIndex != -1)
            installedDrivers[oldSelectedDriverIndex] =
                installedDrivers[oldSelectedDriverIndex].copy(selected = false)

        val newSelectedDriverIndex = installedDrivers.indexOf(driver)
        if (newSelectedDriverIndex == -1)
            return
        installedDrivers[newSelectedDriverIndex] = driver.copy(selected = true)

        _installedDrivers.value = installedDrivers

        NativeSettings.setCustomDriverPath(driver.path)
        selectedDriverPath.value = driver.path
    }
}