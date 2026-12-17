package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppThemeConfig
import com.example.data.CameraFolderScanner
import com.example.data.CollectionFolderSorter
import com.example.data.ConnectedTreeRoot
import com.example.data.DuplicateGroup
import com.example.data.DuplicatePhotoDetector
import com.example.data.EmulatorSamplePhotoGenerator
import com.example.data.ExportedGooglePhotoRecord
import com.example.data.GalleryPreferences
import com.example.data.GalleryPreferencesRepository
import com.example.data.GalleryViewMode
import com.example.data.GooglePhotosBridge
import com.example.data.GooglePhotosExportAnalysis
import com.example.data.GooglePhotosExportCandidate
import com.example.data.GooglePhotosSyncSummary
import com.example.data.ImportDuplicateAnalysis
import com.example.data.ImportDuplicatePolicy
import com.example.data.IndexedMediaTraits
import com.example.data.MainDestination
import com.example.data.MediaFilter
import com.example.data.MediaStorageAccess
import com.example.data.PendingTrashConsent
import com.example.data.PendingVaultConsent
import com.example.data.PhotoExifDetails
import com.example.data.PhotoItem
import com.example.data.PhotoSource
import com.example.data.PrivateVaultItem
import com.example.data.PrivateVaultManager
import com.example.data.RecycleBinManager
import com.example.data.RootAccessStatus
import com.example.data.RootFileEntry
import com.example.data.RootFileManager
import com.example.data.RootOperationResult
import com.example.data.RootStatusInfo
import com.example.data.ScanProgress
import com.example.data.ScannedFolder
import com.example.data.SmartSearchEngine
import com.example.data.SmartSearchFacetSummary
import com.example.data.SmartSearchPreset
import com.example.data.SortOrder
import com.example.data.SyncStorageRetention
import com.example.data.ThemeMode
import com.example.data.TrashedMediaItem
import com.example.data.VaultPinCrypto
import com.example.editor.OfflinePhotoEditorEngine
import com.example.editor.PhotoEditRecipe
import com.example.logging.AppLogCategory
import com.example.logging.AppLogger
import com.example.logging.LoggerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GalleryUiState(
    val destination: MainDestination = MainDestination.GALLERY,
    val viewMode: GalleryViewMode = GalleryViewMode.GRID_STANDARD,
    val gridColumns: Int = 0,
    val sortOrder: SortOrder = SortOrder.DATE_TAKEN_NEWEST,
    val includeSubfolders: Boolean = true,
    val smartQualityFilter: Boolean = true,
    val darkTheme: Boolean = false,
    val themeConfig: AppThemeConfig = AppThemeConfig(),
    val keepHigherQualityOnGooglePhotos: Boolean = true,
    val skipDuplicatesOnGooglePhotos: Boolean = true,
    val autoSyncGooglePhotosCheck: Boolean = true,
    val syncStorageRetention: SyncStorageRetention = SyncStorageRetention.KEEP_BOTH,
    val loggerConfig: LoggerConfig = LoggerConfig(),
    val allPhotos: List<PhotoItem> = emptyList(),
    val visiblePhotos: List<PhotoItem> = emptyList(),
    val scannedFolders: List<ScannedFolder> = emptyList(),
    val hasCustomCollectionsOrder: Boolean = false,
    val connectedRoots: List<ConnectedTreeRoot> = emptyList(),
    val filteredLowQualityCount: Int = 0,
    val selectedFolderPath: String? = null,
    val mediaFilter: MediaFilter = MediaFilter.ALL,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedPhotoIds: Set<String> = emptySet(),
    val pendingMediaStoreDeleteUris: List<Uri> = emptyList(),
    val scanProgress: ScanProgress = ScanProgress(),
    val statusBannerMessage: String? = null,
    val isGooglePhotosInstalled: Boolean = false,
    val trashedItems: List<TrashedMediaItem> = emptyList(),
    val isTrashActionRunning: Boolean = false,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val isScanningDuplicates: Boolean = false,
    val hasScannedDuplicates: Boolean = false,
    val isCleaningDuplicates: Boolean = false,
    val pendingExportAnalysis: GooglePhotosExportAnalysis? = null,
    val isAnalyzingExport: Boolean = false,
    val pendingImportAnalysis: ImportDuplicateAnalysis? = null,
    val isAnalyzingImport: Boolean = false,
    val googlePhotosSyncSummary: GooglePhotosSyncSummary = GooglePhotosSyncSummary(),
    val mediaStorageAccess: MediaStorageAccess = MediaStorageAccess.NONE,
    val smartSearchPreset: SmartSearchPreset = SmartSearchPreset.ALL,
    val smartSearchCamera: String? = null,
    val smartSearchLocation: String? = null,
    val smartSearchFacets: SmartSearchFacetSummary = SmartSearchFacetSummary(),
    val vaultItems: List<PrivateVaultItem> = emptyList(),
    val isVaultUnlocked: Boolean = false,
    val isVaultActionRunning: Boolean = false,
    val hasCustomVaultPin: Boolean = false,
    val isGeneratingSamplePhotos: Boolean = false,
    val rootFileManagerEnabled: Boolean = false,
    val rootStatus: RootStatusInfo = RootStatusInfo()
) {
    val isRootActive: Boolean
        get() = rootFileManagerEnabled && rootStatus.isGranted

    val hasActiveSmartSearch: Boolean
        get() = searchQuery.isNotBlank() ||
            smartSearchPreset != SmartSearchPreset.ALL ||
            !smartSearchCamera.isNullOrBlank() ||
            !smartSearchLocation.isNullOrBlank()

    val vaultCount: Int
        get() = vaultItems.size
    val hasPhoneStorageConnected: Boolean
        get() = mediaStorageAccess == MediaStorageAccess.FULL ||
            connectedRoots.any {
                it.displayPath == CameraFolderScanner.PHONE_STORAGE_DISPLAY_NAME && it.isPermissionValid
            }

    val hasDefaultCameraConnected: Boolean
        get() = mediaStorageAccess != MediaStorageAccess.NONE ||
            connectedRoots.any {
                (it.isDefaultCamera || it.displayPath == CameraFolderScanner.PHONE_STORAGE_DISPLAY_NAME) &&
                    it.isPermissionValid
            }

    val cameraSubfoldersCount: Int
        get() = scannedFolders.count { it.isSubfolderOfCamera }

    val totalSizeBytes: Long
        get() = allPhotos.sumOf { it.sizeBytes }

    val videoCount: Int
        get() = allPhotos.count { it.isVideo }

    val photoOnlyCount: Int
        get() = allPhotos.count { !it.isVideo }

    val googlePhotosCount: Int
        get() = allPhotos.count { it.source == PhotoSource.GOOGLE_PHOTOS }

    val selectedPhotos: List<PhotoItem>
        get() = visiblePhotos.filter { it.id in selectedPhotoIds }

    val trashedCount: Int
        get() = trashedItems.size

    val trashedSizeBytes: Long
        get() = trashedItems.sumOf { it.sizeBytes }

    val duplicateExtraCount: Int
        get() = duplicateGroups.sumOf { (it.items.size - 1).coerceAtLeast(0) }

    val duplicateReclaimableBytes: Long
        get() = duplicateGroups.sumOf { it.reclaimableBytes }
}

private data class InternalState(
    val destination: MainDestination = MainDestination.GALLERY,
    val allPhotos: List<PhotoItem> = emptyList(),
    val scannedFolders: List<ScannedFolder> = emptyList(),
    val connectedRoots: List<ConnectedTreeRoot> = emptyList(),
    val filteredLowQualityCount: Int = 0,
    val selectedFolderPath: String? = null,
    val mediaFilter: MediaFilter = MediaFilter.ALL,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedPhotoIds: Set<String> = emptySet(),
    val pendingMediaStoreDeleteUris: List<Uri> = emptyList(),
    val pendingMediaStoreTrashConsents: List<PendingTrashConsent> = emptyList(),
    val pendingMediaStoreVaultConsents: List<PendingVaultConsent> = emptyList(),
    val scanProgress: ScanProgress = ScanProgress(),
    val statusBannerMessage: String? = null,
    val isGooglePhotosInstalled: Boolean = false,
    val trashedItems: List<TrashedMediaItem> = emptyList(),
    val isTrashActionRunning: Boolean = false,
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val isScanningDuplicates: Boolean = false,
    val hasScannedDuplicates: Boolean = false,
    val isCleaningDuplicates: Boolean = false,
    val dismissedDuplicateGroupIds: Set<String> = emptySet(),
    val pendingExportAnalysis: GooglePhotosExportAnalysis? = null,
    val isAnalyzingExport: Boolean = false,
    val pendingImportAnalysis: ImportDuplicateAnalysis? = null,
    val isAnalyzingImport: Boolean = false,
    val googlePhotosSyncSummary: GooglePhotosSyncSummary = GooglePhotosSyncSummary(),
    val mediaStorageAccess: MediaStorageAccess = MediaStorageAccess.NONE,
    val smartSearchPreset: SmartSearchPreset = SmartSearchPreset.ALL,
    val smartSearchCamera: String? = null,
    val smartSearchLocation: String? = null,
    val indexedTraits: Map<String, IndexedMediaTraits> = emptyMap(),
    val isIndexingSmartSearch: Boolean = false,
    val vaultItems: List<PrivateVaultItem> = emptyList(),
    val isVaultUnlocked: Boolean = false,
    val isVaultActionRunning: Boolean = false,
    val isGeneratingSamplePhotos: Boolean = false,
    val rootStatus: RootStatusInfo = RootStatusInfo()
)

class GalleryViewModel(
    application: Application,
    private val preferencesRepository: GalleryPreferencesRepository,
    private val scanner: CameraFolderScanner,
    private val recycleBinManager: RecycleBinManager = RecycleBinManager(application),
    private val duplicateDetector: DuplicatePhotoDetector = DuplicatePhotoDetector(application),
    private val privateVaultManager: PrivateVaultManager = PrivateVaultManager(application),
    private val smartSearchEngine: SmartSearchEngine = SmartSearchEngine(application),
    private val rootFileManager: RootFileManager = RootFileManager(application)
) : AndroidViewModel(application) {

    private val internalState = MutableStateFlow(InternalState())
    private var latestPreferences = GalleryPreferences()
    private var scanJob: Job? = null
    private var timestampJob: Job? = null
    private var smartIndexJob: Job? = null
    private var duplicateScanJob: Job? = null
    private var syncJob: Job? = null
    private var sampleSeedJob: Job? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val debouncedMediaRescan = Runnable { triggerRescan() }

    private val mediaObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            mainHandler.removeCallbacks(debouncedMediaRescan)
            mainHandler.postDelayed(debouncedMediaRescan, 450L)
        }
    }

    val uiState: StateFlow<GalleryUiState> = combine(
        preferencesRepository.preferencesFlow,
        internalState
    ) { prefs, state ->
        val filtered = filterAndSortPhotos(
            photos = state.allPhotos,
            selectedFolder = state.selectedFolderPath,
            mediaFilter = state.mediaFilter,
            searchQuery = state.searchQuery,
            smartPreset = state.smartSearchPreset,
            smartCamera = state.smartSearchCamera,
            smartLocation = state.smartSearchLocation,
            traitsBySig = state.indexedTraits,
            sortOrder = prefs.sortOrder
        )
        val facets = smartSearchEngine.buildFacetSummary(
            photos = state.allPhotos,
            traitsBySig = state.indexedTraits,
            isIndexing = state.isIndexingSmartSearch
        )
        val visibleIds = filtered.mapTo(HashSet()) { it.id }
        val activeSelectedIds = state.selectedPhotoIds.filterTo(HashSet()) { it in visibleIds }

        val orderedFolders = CollectionFolderSorter.applyCustomOrder(
            folders = state.scannedFolders,
            customOrder = prefs.collectionsCustomOrder
        )

        GalleryUiState(
            destination = state.destination,
            viewMode = prefs.viewMode,
            gridColumns = prefs.gridColumns,
            sortOrder = prefs.sortOrder,
            includeSubfolders = prefs.includeSubfolders,
            smartQualityFilter = prefs.smartQualityFilter,
            darkTheme = prefs.darkTheme,
            themeConfig = prefs.themeConfig,
            keepHigherQualityOnGooglePhotos = prefs.keepHigherQualityOnGooglePhotos,
            skipDuplicatesOnGooglePhotos = prefs.skipDuplicatesOnGooglePhotos,
            autoSyncGooglePhotosCheck = prefs.autoSyncGooglePhotosCheck,
            syncStorageRetention = prefs.syncStorageRetention,
            loggerConfig = prefs.loggerConfig,
            allPhotos = state.allPhotos,
            visiblePhotos = filtered,
            scannedFolders = orderedFolders,
            hasCustomCollectionsOrder = prefs.collectionsCustomOrder.isNotEmpty(),
            connectedRoots = state.connectedRoots,
            filteredLowQualityCount = state.filteredLowQualityCount,
            selectedFolderPath = state.selectedFolderPath,
            mediaFilter = state.mediaFilter,
            searchQuery = state.searchQuery,
            isSearchActive = state.isSearchActive,
            isSelectionMode = state.isSelectionMode,
            selectedPhotoIds = activeSelectedIds,
            pendingMediaStoreDeleteUris = state.pendingMediaStoreDeleteUris,
            scanProgress = state.scanProgress,
            statusBannerMessage = state.statusBannerMessage,
            isGooglePhotosInstalled = state.isGooglePhotosInstalled,
            trashedItems = state.trashedItems,
            isTrashActionRunning = state.isTrashActionRunning,
            duplicateGroups = state.duplicateGroups,
            isScanningDuplicates = state.isScanningDuplicates,
            hasScannedDuplicates = state.hasScannedDuplicates,
            isCleaningDuplicates = state.isCleaningDuplicates,
            pendingExportAnalysis = state.pendingExportAnalysis,
            isAnalyzingExport = state.isAnalyzingExport,
            pendingImportAnalysis = state.pendingImportAnalysis,
            isAnalyzingImport = state.isAnalyzingImport,
            googlePhotosSyncSummary = state.googlePhotosSyncSummary.copy(
                lastSyncMillis = maxOf(
                    state.googlePhotosSyncSummary.lastSyncMillis,
                    prefs.lastGooglePhotosSyncMillis
                )
            ),
            mediaStorageAccess = state.mediaStorageAccess,
            smartSearchPreset = state.smartSearchPreset,
            smartSearchCamera = state.smartSearchCamera,
            smartSearchLocation = state.smartSearchLocation,
            smartSearchFacets = facets,
            vaultItems = state.vaultItems,
            isVaultUnlocked = state.isVaultUnlocked,
            isVaultActionRunning = state.isVaultActionRunning,
            hasCustomVaultPin = prefs.hasCustomVaultPin,
            isGeneratingSamplePhotos = state.isGeneratingSamplePhotos,
            rootFileManagerEnabled = prefs.rootFileManagerEnabled,
            rootStatus = state.rootStatus
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = GalleryUiState()
    )

    init {
        refreshStoragePermissionState()
        refreshGooglePhotosAvailability()
        refreshRecycleBin()
        refreshPrivateVault()
        internalState.update {
            it.copy(indexedTraits = smartSearchEngine.getCachedTraitsSnapshot())
        }

        runCatching {
            application.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            )
            application.contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                mediaObserver
            )
        }

        viewModelScope.launch {
            preferencesRepository.setLoggerEnabled(false)
            preferencesRepository.preferencesFlow
                .distinctUntilChanged { old, new -> old.loggerConfig == new.loggerConfig }
                .collect { prefs ->
                    AppLogger.updateConfig(prefs.loggerConfig)
                }
        }

        viewModelScope.launch {
            var hasStartedInitialScan = false
            preferencesRepository.preferencesFlow
                .collect { prefs ->
                    val shouldRescan = !hasStartedInitialScan ||
                        latestPreferences.includeSubfolders != prefs.includeSubfolders ||
                        latestPreferences.smartQualityFilter != prefs.smartQualityFilter ||
                        latestPreferences.connectedTreeUris != prefs.connectedTreeUris ||
                        latestPreferences.importedPhotoUris != prefs.importedPhotoUris ||
                        latestPreferences.googlePhotosUris != prefs.googlePhotosUris

                    val syncPrefsChanged = latestPreferences.exportedGooglePhotosRecords != prefs.exportedGooglePhotosRecords
                    latestPreferences = prefs
                    hasStartedInitialScan = true

                    if (prefs.rootFileManagerEnabled && internalState.value.rootStatus.status == RootAccessStatus.UNCHECKED) {
                        checkRootAccess(showBanner = false)
                    }

                    if (shouldRescan) {
                        triggerRescan(prefs)
                    } else if (syncPrefsChanged && internalState.value.allPhotos.isNotEmpty()) {
                        refreshGooglePhotosSyncSummary(internalState.value.allPhotos, prefs, recordSyncTime = false)
                    }
                }
        }
    }

    fun refreshGooglePhotosAvailability() {
        val installed = GooglePhotosBridge.isGooglePhotosInstalled(getApplication())
        internalState.update { state ->
            if (state.isGooglePhotosInstalled == installed) state else state.copy(isGooglePhotosInstalled = installed)
        }
    }

    fun refreshStoragePermissionState(rescanIfChanged: Boolean = false) {
        val access = CameraFolderScanner.getMediaStorageAccess(getApplication())
        val previous = internalState.value.mediaStorageAccess
        if (access != previous) {
            internalState.update { it.copy(mediaStorageAccess = access) }
            if (rescanIfChanged) {
                triggerRescan()
            }
        }
    }

    fun onStoragePermissionsResult() {
        val access = CameraFolderScanner.getMediaStorageAccess(getApplication())
        AppLogger.i(AppLogCategory.SCANNER, "GalleryVM", "Zaktualizowano dostęp do pamięci: $access")
        val banner = when (access) {
            MediaStorageAccess.FULL -> "Przyznano uprawnienie do pamięci telefonu — skanowanie zdjęć i filmów"
            MediaStorageAccess.PARTIAL -> "Przyznano ograniczony dostęp do zdjęć — skanowanie wybranych multimediów"
            MediaStorageAccess.NONE -> "Odmowa uprawnień do pamięci — nadaj dostęp w Ustawieniach lub zaimportuj zdjęcia"
        }
        internalState.update {
            it.copy(
                mediaStorageAccess = access,
                statusBannerMessage = banner
            )
        }
        if (access != MediaStorageAccess.NONE) {
            triggerRescan()
        }
    }

    fun onAppResumed() {
        refreshGooglePhotosAvailability()
        refreshRecycleBin()
        val previousAccess = internalState.value.mediaStorageAccess
        val currentAccess = CameraFolderScanner.getMediaStorageAccess(getApplication())
        if (currentAccess != previousAccess) {
            internalState.update { it.copy(mediaStorageAccess = currentAccess) }
            triggerRescan()
        } else if (internalState.value.scanProgress.lastScanTimestampMillis > 0L && !internalState.value.scanProgress.isScanning) {
            triggerRescan()
        }
    }

    fun refreshRecycleBin() {
        viewModelScope.launch {
            val items = recycleBinManager.loadTrashedItems(purgeExpired = true)
            internalState.update { it.copy(trashedItems = items) }
        }
    }

    fun refreshPrivateVault() {
        viewModelScope.launch {
            val items = privateVaultManager.loadVaultItems()
            internalState.update { it.copy(vaultItems = items) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        mainHandler.removeCallbacks(debouncedMediaRescan)
        runCatching {
            getApplication<Application>().contentResolver.unregisterContentObserver(mediaObserver)
        }
    }

    fun selectDestination(destination: MainDestination) {
        AppLogger.d(AppLogCategory.NAVIGATION, "GalleryVM", "Przełączono zakładkę na ${destination.name}")
        internalState.update {
            it.copy(
                destination = destination,
                isSelectionMode = if (destination != MainDestination.GALLERY) false else it.isSelectionMode,
                selectedPhotoIds = if (destination != MainDestination.GALLERY) emptySet() else it.selectedPhotoIds
            )
        }
    }

    fun setViewMode(mode: GalleryViewMode) {
        viewModelScope.launch {
            preferencesRepository.setViewMode(mode)
        }
    }

    fun setGridColumns(columns: Int) {
        val clamped = columns.coerceIn(0, 16)
        if (latestPreferences.gridColumns == clamped) return
        AppLogger.d(AppLogCategory.UI, "GalleryVM", "Zmieniono powiększenie siatki na $clamped kol.")
        viewModelScope.launch {
            preferencesRepository.setGridColumns(clamped)
        }
    }

    fun setSortOrder(order: SortOrder) {
        AppLogger.i(AppLogCategory.UI, "GalleryVM", "Zmieniono kolejność sortowania na ${order.name}")
        viewModelScope.launch {
            preferencesRepository.setSortOrder(order)
            if (order.usesOriginalTimestamp) {
                hydrateOriginalTimestamps(internalState.value.allPhotos)
            }
        }
    }

    fun toggleIncludeSubfolders(include: Boolean) {
        AppLogger.i(AppLogCategory.SCANNER, "GalleryVM", "Uwzględnianie podfolderów: $include")
        viewModelScope.launch {
            preferencesRepository.setIncludeSubfolders(include)
        }
    }

    fun toggleSmartQualityFilter(enabled: Boolean) {
        AppLogger.i(AppLogCategory.SCANNER, "GalleryVM", "Inteligentny filtr jakości: $enabled")
        viewModelScope.launch {
            preferencesRepository.setSmartQualityFilter(enabled)
        }
    }

    fun setRootFileManagerEnabled(enabled: Boolean) {
        AppLogger.i(AppLogCategory.MEDIA, "GalleryVM", "Tryb menedżera plików root: $enabled")
        viewModelScope.launch {
            preferencesRepository.setRootFileManagerEnabled(enabled)
        }
        if (enabled) {
            checkRootAccess(showBanner = true)
        } else {
            internalState.update {
                it.copy(
                    rootStatus = RootStatusInfo(
                        status = RootAccessStatus.UNCHECKED,
                        detailMessage = "Tryb roota jest wyłączony. Włącz go, aby wykonywać operacje na plikach z uprawnieniami administratora."
                    ),
                    statusBannerMessage = "Wyłączono menedżer plików root"
                )
            }
        }
    }

    fun checkRootAccess(showBanner: Boolean = true) {
        viewModelScope.launch {
            internalState.update {
                it.copy(
                    rootStatus = it.rootStatus.copy(
                        status = RootAccessStatus.CHECKING,
                        detailMessage = "Wysyłanie żądania dostępu administratora (su)…"
                    )
                )
            }
            val result = rootFileManager.checkRootAccess()
            internalState.update { state ->
                state.copy(
                    rootStatus = result,
                    statusBannerMessage = if (showBanner) {
                        when (result.status) {
                            RootAccessStatus.GRANTED -> "Przyznano dostęp root (uid=0)"
                            RootAccessStatus.DENIED -> "Menedżer roota odrzucił żądanie dostępu"
                            RootAccessStatus.UNAVAILABLE -> "Nie wykryto pliku binarnego su na tym urządzeniu"
                            else -> null
                        }
                    } else {
                        state.statusBannerMessage
                    }
                )
            }
        }
    }

    private fun shouldUseRootOperations(): Boolean =
        latestPreferences.rootFileManagerEnabled && internalState.value.rootStatus.isGranted

    suspend fun listRootDirectory(path: String): Result<List<RootFileEntry>> {
        val useRoot = internalState.value.rootStatus.isGranted
        return rootFileManager.listDirectory(path, useRoot = useRoot)
    }

    suspend fun createRootDirectory(parentPath: String, name: String): RootOperationResult {
        val res = rootFileManager.createDirectory(parentPath, name)
        if (res.success && isStorageMediaPath(parentPath)) triggerRescan()
        return res
    }

    suspend fun renameRootEntry(sourcePath: String, newName: String): RootOperationResult {
        val res = rootFileManager.renameEntry(sourcePath, newName)
        if (res.success && isStorageMediaPath(sourcePath)) triggerRescan()
        return res
    }

    suspend fun copyRootEntry(sourcePath: String, destinationDir: String): RootOperationResult {
        val res = rootFileManager.copyEntry(sourcePath, destinationDir)
        if (res.success && isStorageMediaPath(destinationDir)) triggerRescan()
        return res
    }

    suspend fun moveRootEntry(sourcePath: String, destinationDir: String): RootOperationResult {
        val res = rootFileManager.moveEntry(sourcePath, destinationDir)
        if (res.success && (isStorageMediaPath(sourcePath) || isStorageMediaPath(destinationDir))) {
            triggerRescan()
        }
        return res
    }

    suspend fun deleteRootEntry(targetPath: String): RootOperationResult {
        val res = rootFileManager.deleteEntry(targetPath)
        if (res.success && isStorageMediaPath(targetPath)) triggerRescan()
        return res
    }

    suspend fun chmodRootEntry(targetPath: String, octalMode: String): RootOperationResult {
        return rootFileManager.chmodEntry(targetPath, octalMode)
    }

    suspend fun readRootEntryDetails(targetPath: String): RootOperationResult {
        return rootFileManager.readEntryDetails(targetPath)
    }

    private fun isStorageMediaPath(path: String): Boolean {
        return path.startsWith("/storage/") || path.startsWith("/sdcard")
    }
    fun toggleDarkTheme() {
        val nextMode = if (uiState.value.themeConfig.themeMode == ThemeMode.DARK) {
            ThemeMode.LIGHT
        } else {
            ThemeMode.DARK
        }
        setThemeMode(nextMode)
    }

    fun setThemeMode(mode: ThemeMode) {
        val updated = latestPreferences.themeConfig.copy(themeMode = mode)
        updateThemeConfig(updated)
    }

    fun updateThemeConfig(config: AppThemeConfig) {
        AppLogger.d(
            AppLogCategory.UI,
            "GalleryVM",
            "Zaktualizowano motyw: mode=${config.themeMode}, preset=${config.palettePreset}, corners=${config.cornerStyle}, font=${config.fontScale}"
        )
        viewModelScope.launch {
            preferencesRepository.setThemeConfig(config)
        }
    }

    fun resetThemeConfig() {
        updateThemeConfig(AppThemeConfig())
    }

    fun setKeepHigherQualityOnGooglePhotos(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setKeepHigherQualityOnGooglePhotos(enabled)
        }
    }

    fun setSkipDuplicatesOnGooglePhotos(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSkipDuplicatesOnGooglePhotos(enabled)
        }
    }

    fun setAutoSyncGooglePhotosCheck(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutoSyncGooglePhotosCheck(enabled)
        }
    }

    fun setSyncStorageRetention(retention: SyncStorageRetention) {
        viewModelScope.launch {
            preferencesRepository.setSyncStorageRetention(retention)
        }
    }

    fun updateLoggerConfig(config: LoggerConfig) {
        AppLogger.updateConfig(config)
        viewModelScope.launch {
            preferencesRepository.setLoggerConfig(config)
        }
    }

    fun clearAppLogs() {
        AppLogger.clearLogs()
    }

    fun emitDiagnosticTestLog() {
        val state = uiState.value
        AppLogger.i(
            AppLogCategory.APP,
            "Diagnostics",
            "Zapisano testowy log: multimedia=${state.allPhotos.size} (zdjęcia: ${state.photoOnlyCount}, filmy: ${state.videoCount}), kosz=${state.trashedCount}, grupyDuplikatów=${state.duplicateGroups.size}"
        )
    }

    fun selectFolder(folderPath: String?, switchToGallery: Boolean = false) {
        AppLogger.d(
            AppLogCategory.NAVIGATION,
            "GalleryVM",
            "Wybrano filtr folderu (zakres=${if (folderPath == null) "ALL" else "SINGLE"}, switchToGallery=$switchToGallery)"
        )
        internalState.update { state ->
            state.copy(
                selectedFolderPath = folderPath,
                destination = if (switchToGallery) MainDestination.GALLERY else state.destination,
                isSelectionMode = false,
                selectedPhotoIds = emptySet()
            )
        }
    }

    fun openFolderAndSelectAll(folderPath: String) {
        val folderPhotoIds = internalState.value.allPhotos
            .asSequence()
            .filter { it.folderPath == folderPath }
            .map { it.id }
            .toCollection(LinkedHashSet())
        AppLogger.d(
            AppLogCategory.NAVIGATION,
            "GalleryVM",
            "Otwarto folder z zaznaczonymi elementami: ${folderPhotoIds.size}"
        )
        internalState.update { state ->
            state.copy(
                selectedFolderPath = folderPath,
                destination = MainDestination.GALLERY,
                isSelectionMode = folderPhotoIds.isNotEmpty(),
                selectedPhotoIds = folderPhotoIds
            )
        }
    }

    fun reorderCollectionFolders(orderedPaths: List<String>) {
        val cleaned = orderedPaths
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (cleaned.isEmpty()) return
        val seen = cleaned.toHashSet()
        val remaining = internalState.value.scannedFolders
            .map { it.path }
            .filter { it !in seen }
        val fullOrder = cleaned + remaining
        AppLogger.d(
            AppLogCategory.UI,
            "GalleryVM",
            "Zapisano własną kolejność kolekcji (foldery: ${fullOrder.size})"
        )
        viewModelScope.launch {
            preferencesRepository.setCollectionsCustomOrder(fullOrder)
        }
    }

    fun resetCollectionsOrder() {
        AppLogger.d(AppLogCategory.UI, "GalleryVM", "Przywrócono domyślną kolejność kolekcji")
        viewModelScope.launch {
            preferencesRepository.clearCollectionsCustomOrder()
            internalState.update {
                it.copy(statusBannerMessage = "Przywrócono domyślną kolejność kolekcji")
            }
        }
    }

    fun setMediaFilter(filter: MediaFilter) {
        internalState.update { state ->
            state.copy(
                mediaFilter = filter,
                isSelectionMode = false,
                selectedPhotoIds = emptySet()
            )
        }
    }

    fun setSearchActive(active: Boolean) {
        internalState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery
            )
        }
    }

    fun updateSearchQuery(query: String) {
        internalState.update { it.copy(searchQuery = query) }
    }

    fun setSmartSearchPreset(preset: SmartSearchPreset) {
        internalState.update {
            it.copy(
                smartSearchPreset = preset,
                destination = MainDestination.GALLERY
            )
        }
    }

    fun setSmartSearchCamera(camera: String?) {
        internalState.update {
            it.copy(
                smartSearchCamera = camera,
                destination = MainDestination.GALLERY
            )
        }
    }

    fun setSmartSearchLocation(location: String?) {
        internalState.update {
            it.copy(
                smartSearchLocation = location,
                destination = MainDestination.GALLERY
            )
        }
    }

    fun clearSmartSearch() {
        internalState.update {
            it.copy(
                isSearchActive = false,
                searchQuery = "",
                smartSearchPreset = SmartSearchPreset.ALL,
                smartSearchCamera = null,
                smartSearchLocation = null
            )
        }
    }

    fun enterSelectionMode(initialPhotoId: String? = null) {
        internalState.update { state ->
            state.copy(
                isSelectionMode = true,
                selectedPhotoIds = if (initialPhotoId != null) {
                    state.selectedPhotoIds + initialPhotoId
                } else {
                    state.selectedPhotoIds
                }
            )
        }
    }

    fun togglePhotoSelection(photoId: String) {
        internalState.update { state ->
            val updated = if (photoId in state.selectedPhotoIds) {
                state.selectedPhotoIds - photoId
            } else {
                state.selectedPhotoIds + photoId
            }
            state.copy(
                isSelectionMode = updated.isNotEmpty() || state.isSelectionMode,
                selectedPhotoIds = updated
            )
        }
    }

    fun toggleSelectAllVisible() {
        val visibleIds = uiState.value.visiblePhotos.mapTo(LinkedHashSet()) { it.id }
        internalState.update { state ->
            val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in state.selectedPhotoIds }
            state.copy(
                isSelectionMode = true,
                selectedPhotoIds = if (allSelected) emptySet() else visibleIds
            )
        }
    }

    fun clearSelection() {
        internalState.update {
            it.copy(
                isSelectionMode = false,
                selectedPhotoIds = emptySet()
            )
        }
    }

    fun deletePhotos(photos: List<PhotoItem>, permanently: Boolean = false) {
        if (photos.isEmpty()) return
        if (permanently) {
            deletePhotosPermanentlyInternal(photos)
            return
        }

        viewModelScope.launch {
            internalState.update { it.copy(isTrashActionRunning = true) }
            val outcome = recycleBinManager.moveToRecycleBin(photos)

            if (outcome.removedImportedUris.isNotEmpty()) {
                preferencesRepository.removeImportedPhotoUris(outcome.removedImportedUris)
            }
            if (outcome.removedGooglePhotosUris.isNotEmpty()) {
                preferencesRepository.removeGooglePhotosUris(outcome.removedGooglePhotosUris)
            }

            if (outcome.movedOriginalIds.isNotEmpty()) {
                val updatedTrash = recycleBinManager.loadTrashedItems(purgeExpired = false)
                removeDeletedFromInMemoryState(outcome.movedOriginalIds, updatedTrash)
                triggerRescan()
            }

            internalState.update { it.copy(isTrashActionRunning = false) }

            if (outcome.pendingConsentItems.isNotEmpty()) {
                internalState.update {
                    it.copy(
                        pendingMediaStoreTrashConsents = outcome.pendingConsentItems,
                        pendingMediaStoreDeleteUris = outcome.requiresMediaStoreConsentUris
                    )
                }
            } else {
                val movedCount = outcome.movedOriginalIds.size
                val message = when {
                    movedCount > 0 && outcome.failedCount > 0 ->
                        "Przeniesiono do Kosza: $movedCount; niepowodzenia: ${outcome.failedCount}"
                    movedCount > 0 ->
                        "Przeniesiono do Kosza: $movedCount"
                    outcome.failedCount > 0 ->
                        "Nie udało się przenieść elementów do Kosza. Sprawdź uprawnienia zapisu folderu w Skanerze."
                    else -> null
                }
                if (message != null) {
                    internalState.update { it.copy(statusBannerMessage = message) }
                }
            }
        }
    }

    private fun deletePhotosPermanentlyInternal(photos: List<PhotoItem>) {
        viewModelScope.launch {
            val useRoot = shouldUseRootOperations()
            val rootDeletedIds = mutableSetOf<String>()
            val remainingForStandard = mutableListOf<PhotoItem>()

            if (useRoot) {
                for (photo in photos) {
                    if (photo.source == PhotoSource.MEDIA_STORE_CAMERA && rootFileManager.deletePhotoAsRoot(photo)) {
                        rootDeletedIds.add(photo.id)
                    } else {
                        remainingForStandard.add(photo)
                    }
                }
            } else {
                remainingForStandard.addAll(photos)
            }

            val outcome = if (remainingForStandard.isNotEmpty()) {
                scanner.deletePhotos(remainingForStandard)
            } else {
                CameraFolderScanner.DeleteOutcome(
                    deletedIds = emptySet(),
                    removedImportedUris = emptySet(),
                    removedGooglePhotosUris = emptySet(),
                    failedCount = 0,
                    requiresMediaStoreConsentUris = emptyList()
                )
            }

            if (outcome.removedImportedUris.isNotEmpty()) {
                preferencesRepository.removeImportedPhotoUris(outcome.removedImportedUris)
            }
            if (outcome.removedGooglePhotosUris.isNotEmpty()) {
                preferencesRepository.removeGooglePhotosUris(outcome.removedGooglePhotosUris)
            }

            val allDeletedIds = rootDeletedIds + outcome.deletedIds
            if (allDeletedIds.isNotEmpty()) {
                removeDeletedFromInMemoryState(allDeletedIds, internalState.value.trashedItems)
                triggerRescan()
            }

            if (outcome.requiresMediaStoreConsentUris.isNotEmpty()) {
                internalState.update {
                    it.copy(
                        pendingMediaStoreTrashConsents = emptyList(),
                        pendingMediaStoreDeleteUris = outcome.requiresMediaStoreConsentUris
                    )
                }
            } else {
                val deletedCount = allDeletedIds.size
                val rootSuffix = if (rootDeletedIds.isNotEmpty()) " (root)" else ""
                val message = when {
                    deletedCount > 0 && outcome.failedCount > 0 ->
                        "Trwale usunięto: $deletedCount$rootSuffix; niepowodzenia: ${outcome.failedCount}"
                    deletedCount > 0 ->
                        "Trwale usunięto: $deletedCount$rootSuffix"
                    outcome.failedCount > 0 ->
                        "Nie można usunąć. Połącz ponownie folder z uprawnieniem zapisu w Skanerze."
                    else -> null
                }
                if (message != null) {
                    internalState.update { it.copy(statusBannerMessage = message) }
                }
            }
        }
    }

    private fun removeDeletedFromInMemoryState(
        removedIds: Set<String>,
        updatedTrash: List<TrashedMediaItem>
    ) {
        internalState.update { state ->
            val remaining = state.allPhotos.filterNot { it.id in removedIds }
            val remainingSelected = state.selectedPhotoIds - removedIds

            val updatedDupGroups = state.duplicateGroups.mapNotNull { group ->
                val remainingCandidates = group.items.filterNot { it.photo.id in removedIds }
                if (remainingCandidates.size <= 1) null else group.copy(
                    items = remainingCandidates,
                    reclaimableBytes = remainingCandidates.drop(1).sumOf { it.photo.sizeBytes }
                )
            }

            var lowerPhone = 0
            var lowerGoogle = 0
            var reclaimable = 0L
            for (group in updatedDupGroups) {
                reclaimable += group.reclaimableBytes
                for (candidate in group.items) {
                    if (candidate.photo.id != group.recommendedKeepId) {
                        if (candidate.photo.source == PhotoSource.GOOGLE_PHOTOS) lowerGoogle++ else lowerPhone++
                    }
                }
            }

            val remainingBackedUpIds = state.googlePhotosSyncSummary.backedUpLocalPhotoIds.filterNot { it in removedIds }
            val remainingMatchedGpIds = state.googlePhotosSyncSummary.matchedGooglePhotoIds.filterNot { it in removedIds }
            val remainingAllGpIds = state.googlePhotosSyncSummary.allGooglePhotoIds.filterNot { it in removedIds }
            val remainingById = remaining.associateBy { it.id }

            val updatedFolders = rebuildScannedFolders(state.scannedFolders, remaining)
            val validSelectedFolder = state.selectedFolderPath?.takeIf { selected ->
                updatedFolders.any { it.path == selected }
            }

            state.copy(
                allPhotos = remaining,
                scannedFolders = updatedFolders,
                selectedFolderPath = validSelectedFolder,
                selectedPhotoIds = remainingSelected,
                isSelectionMode = remainingSelected.isNotEmpty(),
                trashedItems = updatedTrash,
                duplicateGroups = updatedDupGroups,
                googlePhotosSyncSummary = state.googlePhotosSyncSummary.copy(
                    syncedLibraryCount = remainingAllGpIds.size,
                    duplicateGroupCount = updatedDupGroups.size,
                    lowerQualityDuplicateCount = lowerPhone + lowerGoogle,
                    lowerQualityPhoneCount = lowerPhone,
                    lowerQualityGooglePhotosCount = lowerGoogle,
                    reclaimableDuplicateBytes = reclaimable,
                    backedUpLocalPhotoIds = remainingBackedUpIds,
                    backedUpLocalReclaimableBytes = remainingBackedUpIds.sumOf { remainingById[it]?.sizeBytes ?: 0L },
                    matchedGooglePhotoIds = remainingMatchedGpIds,
                    matchedGooglePhotosReclaimableBytes = remainingMatchedGpIds.sumOf { remainingById[it]?.sizeBytes ?: 0L },
                    allGooglePhotoIds = remainingAllGpIds
                )
            )
        }
    }

    fun onMediaStoreDeleteConsentResult(approved: Boolean) {
        val pendingVault = internalState.value.pendingMediaStoreVaultConsents
        if (pendingVault.isNotEmpty()) {
            viewModelScope.launch {
                if (approved) {
                    val updatedVault = privateVaultManager.commitPendingConsentItems(pendingVault)
                    val movedIds = pendingVault.mapTo(HashSet()) { it.originalPhoto.id }
                    internalState.update { state ->
                        val remaining = state.allPhotos.filterNot { it.id in movedIds }
                        val remainingSelected = state.selectedPhotoIds - movedIds
                        val updatedFolders = rebuildScannedFolders(state.scannedFolders, remaining)
                        val validSelectedFolder = state.selectedFolderPath?.takeIf { selected ->
                            updatedFolders.any { it.path == selected }
                        }
                        state.copy(
                            allPhotos = remaining,
                            scannedFolders = updatedFolders,
                            selectedFolderPath = validSelectedFolder,
                            selectedPhotoIds = remainingSelected,
                            isSelectionMode = remainingSelected.isNotEmpty(),
                            vaultItems = updatedVault,
                            pendingMediaStoreDeleteUris = emptyList(),
                            pendingMediaStoreVaultConsents = emptyList(),
                            statusBannerMessage = "Przeniesiono do folderu zablokowanego: ${movedIds.size}"
                        )
                    }
                    triggerRescan()
                } else {
                    privateVaultManager.discardPendingConsentItems(pendingVault)
                    internalState.update {
                        it.copy(
                            pendingMediaStoreDeleteUris = emptyList(),
                            pendingMediaStoreVaultConsents = emptyList()
                        )
                    }
                }
            }
            return
        }

        val pendingTrash = internalState.value.pendingMediaStoreTrashConsents
        val pendingUrisCount = internalState.value.pendingMediaStoreDeleteUris.size

        viewModelScope.launch {
            if (pendingTrash.isNotEmpty()) {
                if (approved) {
                    val updatedTrash = recycleBinManager.commitPendingConsentItems(pendingTrash)
                    val movedIds = pendingTrash.mapTo(HashSet()) { it.originalPhoto.id }
                    removeDeletedFromInMemoryState(movedIds, updatedTrash)
                    internalState.update {
                        it.copy(
                            pendingMediaStoreDeleteUris = emptyList(),
                            pendingMediaStoreTrashConsents = emptyList(),
                            isSelectionMode = false,
                            selectedPhotoIds = emptySet(),
                            statusBannerMessage = "Przeniesiono do Kosza: ${movedIds.size}"
                        )
                    }
                    triggerRescan()
                } else {
                    recycleBinManager.discardPendingConsentItems(pendingTrash)
                    internalState.update {
                        it.copy(
                            pendingMediaStoreDeleteUris = emptyList(),
                            pendingMediaStoreTrashConsents = emptyList()
                        )
                    }
                }
            } else {
                internalState.update {
                    it.copy(
                        pendingMediaStoreDeleteUris = emptyList(),
                        isSelectionMode = if (approved) false else it.isSelectionMode,
                        selectedPhotoIds = if (approved) emptySet() else it.selectedPhotoIds,
                        statusBannerMessage = if (approved && pendingUrisCount > 0) {
                            "Usunięto elementy: $pendingUrisCount"
                        } else {
                            it.statusBannerMessage
                        }
                    )
                }
                if (approved) {
                    triggerRescan()
                }
            }
        }
    }

    // --- Operacje na folderze zablokowanym / prywatnym ---

    fun unlockPrivateVaultSession() {
        internalState.update { it.copy(isVaultUnlocked = true) }
    }

    fun lockPrivateVault() {
        internalState.update { state ->
            if (!state.isVaultUnlocked) state else state.copy(isVaultUnlocked = false)
        }
    }

    fun verifyAndUnlockVaultPin(pin: String): Boolean {
        val prefs = latestPreferences
        val valid = VaultPinCrypto.verifyPin(pin, prefs.vaultPinSalt, prefs.vaultPinHash)
        if (valid) {
            internalState.update { it.copy(isVaultUnlocked = true) }
        }
        return valid
    }

    fun saveVaultPin(pin: String) {
        viewModelScope.launch {
            preferencesRepository.setVaultPin(pin)
            internalState.update {
                it.copy(
                    isVaultUnlocked = true,
                    statusBannerMessage = "Zaktualizowano PIN folderu zablokowanego"
                )
            }
        }
    }

    fun removeCustomVaultPin() {
        viewModelScope.launch {
            preferencesRepository.clearVaultPin()
            internalState.update {
                it.copy(statusBannerMessage = "Usunięto własny PIN folderu zablokowanego")
            }
        }
    }

    fun moveToPrivateVault(photos: List<PhotoItem>) {
        if (photos.isEmpty()) return
        viewModelScope.launch {
            internalState.update { it.copy(isVaultActionRunning = true) }
            val outcome = privateVaultManager.moveToVault(photos)

            if (outcome.removedImportedUris.isNotEmpty()) {
                preferencesRepository.removeImportedPhotoUris(outcome.removedImportedUris)
            }
            if (outcome.removedGooglePhotosUris.isNotEmpty()) {
                preferencesRepository.removeGooglePhotosUris(outcome.removedGooglePhotosUris)
            }

            if (outcome.movedOriginalIds.isNotEmpty()) {
                val updatedVault = privateVaultManager.loadVaultItems()
                removeDeletedFromInMemoryState(outcome.movedOriginalIds, internalState.value.trashedItems)
                internalState.update { it.copy(vaultItems = updatedVault) }
                triggerRescan()
            }

            internalState.update { it.copy(isVaultActionRunning = false) }

            if (outcome.pendingConsentItems.isNotEmpty()) {
                internalState.update {
                    it.copy(
                        pendingMediaStoreVaultConsents = outcome.pendingConsentItems,
                        pendingMediaStoreDeleteUris = outcome.requiresMediaStoreConsentUris
                    )
                }
            } else {
                val movedCount = outcome.movedOriginalIds.size
                val message = when {
                    movedCount > 0 && outcome.failedCount > 0 ->
                        "Przeniesiono do folderu zablokowanego: $movedCount; niepowodzenia: ${outcome.failedCount}"
                    movedCount > 0 ->
                        "Przeniesiono do folderu zablokowanego: $movedCount"
                    outcome.failedCount > 0 ->
                        "Nie udało się przenieść elementów do folderu zablokowanego"
                    else -> null
                }
                if (message != null) {
                    internalState.update { it.copy(statusBannerMessage = message) }
                }
            }
        }
    }

    fun importPickerUrisToVault(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            internalState.update { it.copy(isVaultActionRunning = true) }
            val added = privateVaultManager.importPickerUrisDirectly(uris)
            val updated = privateVaultManager.loadVaultItems()
            internalState.update {
                it.copy(
                    vaultItems = updated,
                    isVaultActionRunning = false,
                    statusBannerMessage = if (added.isNotEmpty()) {
                        "Dodano do folderu zablokowanego: ${added.size}"
                    } else {
                        "Nie udało się zaimportować wybranych multimediów do folderu zablokowanego"
                    }
                )
            }
        }
    }

    fun restoreFromVault(items: List<PrivateVaultItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            internalState.update { it.copy(isVaultActionRunning = true) }
            val outcome = privateVaultManager.unlockAndRestoreItems(items)
            if (outcome.restoredImportedUris.isNotEmpty()) {
                preferencesRepository.addImportedPhotoUris(outcome.restoredImportedUris)
            }
            if (outcome.restoredGooglePhotosUris.isNotEmpty()) {
                preferencesRepository.addGooglePhotosUris(outcome.restoredGooglePhotosUris)
            }
            internalState.update {
                it.copy(
                    vaultItems = outcome.remainingVaultItems,
                    isVaultActionRunning = false,
                    statusBannerMessage = when {
                        outcome.restoredCount > 0 ->
                            "Przeniesiono z powrotem do galerii: ${outcome.restoredCount}"
                        else -> "Nie udało się przywrócić wybranych elementów"
                    }
                )
            }
            if (outcome.restoredCount > 0) {
                triggerRescan()
            }
        }
    }

    fun deleteForeverFromVault(items: List<PrivateVaultItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            internalState.update { it.copy(isVaultActionRunning = true) }
            val remaining = privateVaultManager.deleteForever(items)
            internalState.update {
                it.copy(
                    vaultItems = remaining,
                    isVaultActionRunning = false,
                    statusBannerMessage = "Trwale usunięto prywatne elementy: ${items.size}"
                )
            }
        }
    }

    fun restoreFromRecycleBin(items: List<TrashedMediaItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            internalState.update { it.copy(isTrashActionRunning = true) }
            val outcome = recycleBinManager.restoreItems(items)
            if (outcome.restoredImportedUris.isNotEmpty()) {
                preferencesRepository.addImportedPhotoUris(outcome.restoredImportedUris)
            }
            if (outcome.restoredGooglePhotosUris.isNotEmpty()) {
                preferencesRepository.addGooglePhotosUris(outcome.restoredGooglePhotosUris)
            }
            internalState.update {
                it.copy(
                    trashedItems = outcome.remainingTrashedItems,
                    isTrashActionRunning = false,
                    statusBannerMessage = when {
                        outcome.restoredCount > 0 && outcome.failedCount > 0 ->
                            "Przywrócono: ${outcome.restoredCount}; nie udało się przywrócić: ${outcome.failedCount}"
                        outcome.restoredCount > 0 ->
                            "Przywrócono z Kosza: ${outcome.restoredCount}"
                        else -> "Nie udało się przywrócić wybranych elementów"
                    }
                )
            }
            if (outcome.restoredCount > 0) {
                triggerRescan()
            }
        }
    }

    fun deleteForeverFromRecycleBin(items: List<TrashedMediaItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            internalState.update { it.copy(isTrashActionRunning = true) }
            val remaining = recycleBinManager.deletePermanently(items)
            internalState.update {
                it.copy(
                    trashedItems = remaining,
                    isTrashActionRunning = false,
                    statusBannerMessage = "Trwale usunięto elementy: ${items.size}"
                )
            }
        }
    }

    fun emptyRecycleBin() {
        if (internalState.value.trashedItems.isEmpty()) return
        viewModelScope.launch {
            internalState.update { it.copy(isTrashActionRunning = true) }
            val remaining = recycleBinManager.emptyRecycleBin()
            internalState.update {
                it.copy(
                    trashedItems = remaining,
                    isTrashActionRunning = false,
                    statusBannerMessage = "Opróżniono Kosz"
                )
            }
        }
    }
    // --- Sprawdzanie duplikatów zdjęć w aplikacji ---

    fun scanForDuplicates() {
        val photos = internalState.value.allPhotos
        duplicateScanJob?.cancel()
        duplicateScanJob = viewModelScope.launch {
            internalState.update {
                it.copy(
                    isScanningDuplicates = true,
                    dismissedDuplicateGroupIds = emptySet()
                )
            }
            val groups = duplicateDetector.scanLibraryDuplicates(photos)
            var lowerPhone = 0
            var lowerGoogle = 0
            var reclaimable = 0L
            for (group in groups) {
                reclaimable += group.reclaimableBytes
                for (candidate in group.items) {
                    if (candidate.photo.id != group.recommendedKeepId) {
                        if (candidate.photo.source == PhotoSource.GOOGLE_PHOTOS) lowerGoogle++ else lowerPhone++
                    }
                }
            }
            internalState.update {
                it.copy(
                    duplicateGroups = groups,
                    isScanningDuplicates = false,
                    hasScannedDuplicates = true,
                    googlePhotosSyncSummary = it.googlePhotosSyncSummary.copy(
                        duplicateGroupCount = groups.size,
                        lowerQualityDuplicateCount = lowerPhone + lowerGoogle,
                        lowerQualityPhoneCount = lowerPhone,
                        lowerQualityGooglePhotosCount = lowerGoogle,
                        reclaimableDuplicateBytes = reclaimable
                    )
                )
            }
        }
    }

    fun cleanDuplicateGroup(
        groupId: String,
        keepPhotoIds: Set<String>,
        permanently: Boolean = false
    ) {
        val group = internalState.value.duplicateGroups.firstOrNull { it.groupId == groupId } ?: return
        val toDelete = group.items
            .map { it.photo }
            .filterNot { it.id in keepPhotoIds }
        if (toDelete.isEmpty()) return

        deletePhotos(toDelete, permanently = permanently)
    }

    fun dismissDuplicateGroup(groupId: String) {
        internalState.update { state ->
            val updatedGroups = state.duplicateGroups.filterNot { it.groupId == groupId }
            var lowerPhone = 0
            var lowerGoogle = 0
            var reclaimable = 0L
            for (group in updatedGroups) {
                reclaimable += group.reclaimableBytes
                for (candidate in group.items) {
                    if (candidate.photo.id != group.recommendedKeepId) {
                        if (candidate.photo.source == PhotoSource.GOOGLE_PHOTOS) lowerGoogle++ else lowerPhone++
                    }
                }
            }
            state.copy(
                dismissedDuplicateGroupIds = state.dismissedDuplicateGroupIds + groupId,
                duplicateGroups = updatedGroups,
                googlePhotosSyncSummary = state.googlePhotosSyncSummary.copy(
                    duplicateGroupCount = updatedGroups.size,
                    lowerQualityDuplicateCount = lowerPhone + lowerGoogle,
                    lowerQualityPhoneCount = lowerPhone,
                    lowerQualityGooglePhotosCount = lowerGoogle,
                    reclaimableDuplicateBytes = reclaimable
                ),
                statusBannerMessage = "Zachowano wszystkie kopie w tej grupie duplikatów"
            )
        }
    }

    fun cleanAllLowerQualityDuplicates(permanently: Boolean = false) {
        val groups = internalState.value.duplicateGroups
        if (groups.isEmpty()) return
        val toDelete = groups.flatMap { group ->
            group.items
                .filterNot { it.photo.id == group.recommendedKeepId }
                .map { it.photo }
        }.distinctBy { it.id }

        if (toDelete.isEmpty()) return
        internalState.update { it.copy(isCleaningDuplicates = true) }
        deletePhotos(toDelete, permanently = permanently)
        internalState.update { it.copy(isCleaningDuplicates = false) }
    }

    fun applySyncStorageRetention(
        retention: SyncStorageRetention,
        permanently: Boolean = false,
        includeUnmatchedGooglePhotos: Boolean = false
    ) {
        viewModelScope.launch {
            preferencesRepository.setSyncStorageRetention(retention)
            val summary = internalState.value.googlePhotosSyncSummary
            val allPhotosById = internalState.value.allPhotos.associateBy { it.id }

            when (retention) {
                SyncStorageRetention.KEEP_BOTH -> {
                    internalState.update {
                        it.copy(statusBannerMessage = "Zachowywanie zsynchronizowanych zdjęć w pamięci telefonu i w Zdjęciach Google")
                    }
                }

                SyncStorageRetention.KEEP_ON_PHONE_ONLY -> {
                    val targetIds = if (includeUnmatchedGooglePhotos) {
                        summary.allGooglePhotoIds
                    } else {
                        summary.matchedGooglePhotoIds
                    }
                    val targets = targetIds.mapNotNull { allPhotosById[it] }
                    if (targets.isEmpty()) {
                        internalState.update {
                            it.copy(
                                statusBannerMessage = if (summary.syncedLibraryCount > 0) {
                                    "Zachowano zasadę pamięci telefonu • unikalne elementy w Zdjęciach Google bez zmian: ${summary.syncedLibraryCount}"
                                } else {
                                    "Zachowano zasadę pamięci telefonu • brak zduplikowanych kopii w Zdjęciach Google do usunięcia"
                                }
                            )
                        }
                    } else {
                        deletePhotos(targets, permanently = permanently)
                    }
                }

                SyncStorageRetention.KEEP_ON_GOOGLE_PHOTOS_ONLY -> {
                    val targets = summary.backedUpLocalPhotoIds.mapNotNull { allPhotosById[it] }
                    if (targets.isEmpty()) {
                        internalState.update {
                            it.copy(
                                statusBannerMessage = if (summary.pendingUploadCount > 0) {
                                    "Brak plików z kopią zapasową do usunięcia (oczekuje na eksport: ${summary.pendingUploadCount})"
                                } else {
                                    "Zachowano zasadę Zdjęć Google • brak lokalnych plików z kopią zapasową do usunięcia"
                                }
                            )
                        }
                    } else {
                        deletePhotos(targets, permanently = permanently)
                    }
                }
            }
        }
    }

    // --- Eksport do Zdjęć Google, wykrywanie duplikatów przy imporcie i synchronizacja dwukierunkowa ---

    fun syncWithGooglePhotos() {
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            val photos = internalState.value.allPhotos
            val localCount = photos.count { it.source != PhotoSource.GOOGLE_PHOTOS }
            val totalSteps = (photos.size + localCount).coerceAtLeast(1)
            val nextSeq = internalState.value.googlePhotosSyncSummary.syncCompletedSeq + 1

            internalState.update {
                it.copy(
                    dismissedDuplicateGroupIds = emptySet(),
                    googlePhotosSyncSummary = it.googlePhotosSyncSummary.copy(
                        isSyncing = true,
                        syncProcessedCount = 0,
                        syncTotalCount = totalSteps,
                        syncPhaseLabel = "Porównywanie zdjęć i sprawdzanie duplikatów…"
                    ),
                    isScanningDuplicates = true
                )
            }
            refreshGooglePhotosAvailability()
            val prefs = latestPreferences
            val now = System.currentTimeMillis()
            preferencesRepository.setLastGooglePhotosSyncMillis(now)

            val groups = duplicateDetector.scanLibraryDuplicates(photos) { processed, _ ->
                internalState.update { state ->
                    state.copy(
                        googlePhotosSyncSummary = state.googlePhotosSyncSummary.copy(
                            isSyncing = true,
                            syncProcessedCount = processed.coerceAtMost(photos.size),
                            syncTotalCount = totalSteps,
                            syncPhaseLabel = "Porównywanie zdjęć i sprawdzanie duplikatów…"
                        )
                    )
                }
            }

            val summary = duplicateDetector.computeSyncSummary(
                allLibraryPhotos = photos,
                exportedRecords = prefs.exportedGooglePhotosRecords,
                lastSyncMillis = now,
                duplicateGroups = groups
            ) { processed, _ ->
                internalState.update { state ->
                    state.copy(
                        googlePhotosSyncSummary = state.googlePhotosSyncSummary.copy(
                            isSyncing = true,
                            syncProcessedCount = (photos.size + processed).coerceAtMost(totalSteps),
                            syncTotalCount = totalSteps,
                            syncPhaseLabel = "Sprawdzanie kopii zapasowej i jakości w Zdjęciach Google…"
                        )
                    )
                }
            }.copy(
                syncProcessedCount = totalSteps,
                syncTotalCount = totalSteps,
                syncPhaseLabel = "Synchronizacja zakończona",
                syncCompletedSeq = nextSeq
            )

            val banner = buildString {
                append("Sprawdzono synchronizację: nowe: ${summary.pendingUploadCount}, wyższa jakość: ${summary.upgradesAvailableCount}")
                if (groups.isNotEmpty()) {
                    append(" • grupy duplikatów: ${groups.size}")
                }
            }
            internalState.update {
                it.copy(
                    duplicateGroups = groups,
                    hasScannedDuplicates = true,
                    isScanningDuplicates = false,
                    googlePhotosSyncSummary = summary,
                    statusBannerMessage = banner
                )
            }
            AppLogger.i(
                AppLogCategory.GOOGLE_PHOTOS,
                "GalleryVM",
                "Zakończono synchronizację ze Zdjęciami Google: synced=${summary.syncedLibraryCount}, backedUp=${summary.backedUpLocalCount}, pending=${summary.pendingUploadCount}, upgrades=${summary.upgradesAvailableCount}, lowerQualityDupes=${summary.lowerQualityDuplicateCount}"
            )
        }
    }

    private fun refreshGooglePhotosSyncSummary(
        photos: List<PhotoItem>,
        prefs: GalleryPreferences,
        recordSyncTime: Boolean
    ) {
        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            val timestamp = if (recordSyncTime) System.currentTimeMillis() else prefs.lastGooglePhotosSyncMillis
            val existingSeq = internalState.value.googlePhotosSyncSummary.syncCompletedSeq
            val summary = duplicateDetector.computeSyncSummary(
                allLibraryPhotos = photos,
                exportedRecords = prefs.exportedGooglePhotosRecords,
                lastSyncMillis = timestamp,
                duplicateGroups = internalState.value.duplicateGroups
            ).copy(syncCompletedSeq = existingSeq)
            internalState.update { it.copy(googlePhotosSyncSummary = summary) }
        }
    }

    fun requestGooglePhotosExport(photos: List<PhotoItem>) {
        if (photos.isEmpty()) return
        viewModelScope.launch {
            internalState.update { it.copy(isAnalyzingExport = true) }
            val analysis = duplicateDetector.analyzeGooglePhotosExport(
                candidates = photos,
                allLibraryPhotos = internalState.value.allPhotos,
                exportedRecords = latestPreferences.exportedGooglePhotosRecords
            )
            internalState.update {
                it.copy(
                    isAnalyzingExport = false,
                    pendingExportAnalysis = analysis
                )
            }
        }
    }

    fun requestBackupPendingToGooglePhotos() {
        val localPhotos = internalState.value.allPhotos.filter { it.source != PhotoSource.GOOGLE_PHOTOS }
        if (localPhotos.isEmpty()) {
            internalState.update {
                it.copy(statusBannerMessage = "Brak lokalnych zdjęć na urządzeniu do wyeksportowania do Zdjęć Google")
            }
            return
        }
        requestGooglePhotosExport(localPhotos)
    }

    fun dismissExportAnalysis() {
        internalState.update { it.copy(pendingExportAnalysis = null) }
    }

    fun confirmGooglePhotosExport(
        candidatesToExport: List<GooglePhotosExportCandidate>,
        lowerQualityLocalToTrash: List<PhotoItem>
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            internalState.update { it.copy(pendingExportAnalysis = null) }

            if (lowerQualityLocalToTrash.isNotEmpty()) {
                deletePhotos(lowerQualityLocalToTrash, permanently = false)
            }

            if (candidatesToExport.isEmpty()) {
                if (lowerQualityLocalToTrash.isNotEmpty()) {
                    internalState.update {
                        it.copy(
                            statusBannerMessage = "Zachowano kopie wyższej jakości w Zdjęciach Google i przeniesiono do Kosza kopie lokalne niższej jakości: ${lowerQualityLocalToTrash.size}"
                        )
                    }
                }
                return@launch
            }

            val exportedCount = GooglePhotosBridge.exportPhotosToGooglePhotos(
                context = app,
                photos = candidatesToExport.map { it.photo }
            )
            if (exportedCount > 0) {
                val now = System.currentTimeMillis()
                val records = candidatesToExport.take(exportedCount).mapNotNull { item ->
                    val fp = item.localFingerprint
                    if (fp.sha256.isBlank()) null
                    else ExportedGooglePhotoRecord(
                        sha256 = fp.sha256,
                        dHash = fp.dHash,
                        width = fp.width,
                        height = fp.height,
                        sizeBytes = fp.sizeBytes,
                        displayName = item.photo.displayName,
                        mediaType = item.photo.mediaType,
                        exportedAtMillis = now
                    )
                }
                if (records.isNotEmpty()) {
                    preferencesRepository.addExportedGooglePhotoRecords(records)
                    preferencesRepository.setLastGooglePhotosSyncMillis(now)
                }
                val message = if (exportedCount < candidatesToExport.size) {
                    "Wysłano $exportedCount z ${candidatesToExport.size} elementów do Zdjęć Google (dotknij Eksportuj ponownie dla pozostałych: ${candidatesToExport.size - exportedCount})"
                } else {
                    "Wysłano elementy do Zdjęć Google: $exportedCount"
                }
                internalState.update {
                    it.copy(
                        isSelectionMode = false,
                        selectedPhotoIds = emptySet(),
                        statusBannerMessage = message
                    )
                }
            } else {
                internalState.update {
                    it.copy(statusBannerMessage = "Zdjęcia Google są niedostępne do odebrania eksportowanych multimediów")
                }
            }
        }
    }

    fun dismissImportAnalysis() {
        val analysis = internalState.value.pendingImportAnalysis ?: return
        internalState.update { it.copy(pendingImportAnalysis = null) }
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            analysis.candidates.forEach { candidate ->
                if (candidate.persistedOrStagedUriString != candidate.originalUri.toString()) {
                    GooglePhotosBridge.deleteMaterializedFileIfOwned(app, candidate.persistedOrStagedUriString)
                }
            }
        }
    }

    fun confirmImportWithPolicy(
        policy: ImportDuplicatePolicy,
        moveSupersededLocalToTrash: Boolean,
        selectedIncomingUris: Set<String>? = null,
        permanentlyDeleteLowerQuality: Boolean = false
    ) {
        val analysis = internalState.value.pendingImportAnalysis ?: return
        val app = getApplication<Application>()

        viewModelScope.launch {
            internalState.update { it.copy(pendingImportAnalysis = null) }

            val accepted = mutableListOf<String>()
            val rejected = mutableListOf<String>()
            val localToDelete = mutableListOf<PhotoItem>()

            for (item in analysis.candidates) {
                val isSelected = selectedIncomingUris == null ||
                    item.persistedOrStagedUriString in selectedIncomingUris
                val keep = isSelected && when (policy) {
                    ImportDuplicatePolicy.IMPORT_ALL -> true
                    ImportDuplicatePolicy.SKIP_DUPLICATES -> !item.isDuplicate
                    ImportDuplicatePolicy.KEEP_HIGHER_QUALITY ->
                        !item.isDuplicate || item.incomingIsHigherQuality
                }
                if (keep) {
                    accepted.add(item.persistedOrStagedUriString)
                    if (policy == ImportDuplicatePolicy.KEEP_HIGHER_QUALITY &&
                        moveSupersededLocalToTrash &&
                        item.incomingIsHigherQuality &&
                        item.matchedExistingPhoto != null
                    ) {
                        localToDelete.add(item.matchedExistingPhoto)
                    }
                } else {
                    if (item.persistedOrStagedUriString != item.originalUri.toString()) {
                        rejected.add(item.persistedOrStagedUriString)
                    }
                }
            }

            if (rejected.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    rejected.forEach { GooglePhotosBridge.deleteMaterializedFileIfOwned(app, it) }
                }
            }

            if (localToDelete.isNotEmpty()) {
                deletePhotos(
                    localToDelete.distinctBy { it.id },
                    permanently = permanentlyDeleteLowerQuality
                )
            }

            if (accepted.isNotEmpty()) {
                if (analysis.fromGooglePhotos) {
                    preferencesRepository.addGooglePhotosUris(accepted)
                } else {
                    val cloudUris = mutableListOf<String>()
                    val regularUris = mutableListOf<String>()
                    analysis.candidates.filter { it.persistedOrStagedUriString in accepted }.forEach {
                        if (GooglePhotosBridge.isGooglePhotosCloudUri(it.originalUri)) {
                            cloudUris.add(it.persistedOrStagedUriString)
                        } else {
                            regularUris.add(it.persistedOrStagedUriString)
                        }
                    }
                    if (cloudUris.isNotEmpty()) preferencesRepository.addGooglePhotosUris(cloudUris)
                    if (regularUris.isNotEmpty()) preferencesRepository.addImportedPhotoUris(regularUris)
                }
                val skippedCount = analysis.candidates.size - accepted.size
                val msg = buildString {
                    append("Zaimportowano elementy: ${accepted.size}")
                    if (skippedCount > 0) append(" • pominięto duplikaty/niezaznaczone: $skippedCount")
                    if (localToDelete.isNotEmpty()) {
                        append(
                            if (permanentlyDeleteLowerQuality) {
                                " • usunięto kopie niższej jakości: ${localToDelete.size}"
                            } else {
                                " • przeniesiono do Kosza kopie niższej jakości: ${localToDelete.size}"
                            }
                        )
                    }
                }
                internalState.update { it.copy(statusBannerMessage = msg) }
            } else {
                internalState.update {
                    it.copy(statusBannerMessage = "Nie zaimportowano żadnych elementów (pominięte/niezaznaczone: ${analysis.candidates.size})")
                }
            }
        }
    }

    fun showBannerMessage(message: String) {
        internalState.update { it.copy(statusBannerMessage = message) }
    }

    fun dismissBanner() {
        internalState.update { it.copy(statusBannerMessage = null) }
    }

    fun onTreeFolderGranted(treeUri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val grantedReadWrite = runCatching {
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            true
        }.getOrDefault(false)

        if (!grantedReadWrite) {
            runCatching {
                resolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        val decoded = CameraFolderScanner.decodeTreePath(treeUri)
        val banner = if (decoded == CameraFolderScanner.PHONE_STORAGE_DISPLAY_NAME) {
            "Skanowanie pamięci telefonu z inteligentnym filtrem jakości"
        } else {
            "Połączono folder $decoded do skanowania"
        }
        AppLogger.i(AppLogCategory.SCANNER, "GalleryVM", "Przyznano dostęp do drzewa folderów")
        viewModelScope.launch {
            preferencesRepository.addConnectedTreeUri(treeUri.toString())
            internalState.update {
                it.copy(statusBannerMessage = banner)
            }
        }
    }

    fun disconnectTreeFolder(uriString: String) {
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            resolver.releasePersistableUriPermission(
                Uri.parse(uriString),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        viewModelScope.launch {
            preferencesRepository.removeConnectedTreeUri(uriString)
            internalState.update {
                it.copy(
                    selectedFolderPath = null,
                    isSelectionMode = false,
                    selectedPhotoIds = emptySet(),
                    statusBannerMessage = "Odłączono źródło folderu"
                )
            }
        }
    }

    fun onPhotosImported(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            internalState.update { it.copy(isAnalyzingImport = true) }

            val pairs = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val persisted = if (GooglePhotosBridge.isGooglePhotosCloudUri(uri)) {
                        GooglePhotosBridge.persistOrMaterializeUri(app, uri)
                    } else {
                        val persistedDirectly = runCatching {
                            app.contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                            true
                        }.getOrDefault(false)
                        if (persistedDirectly) {
                            uri.toString()
                        } else {
                            GooglePhotosBridge.persistOrMaterializeUri(app, uri)
                        }
                    }
                    persisted?.let { uri to it }
                }
            }

            if (pairs.isEmpty()) {
                internalState.update { it.copy(isAnalyzingImport = false) }
                return@launch
            }

            val existing = internalState.value.allPhotos
            if (existing.isNotEmpty()) {
                val analysis = duplicateDetector.analyzeIncomingImports(
                    persistedPairs = pairs,
                    existingPhotos = existing,
                    fromGooglePhotos = false,
                    openFirstInViewer = false
                )
                if (analysis.duplicateCount > 0) {
                    internalState.update {
                        it.copy(isAnalyzingImport = false, pendingImportAnalysis = analysis)
                    }
                    return@launch
                }
            }

            val cloudPersisted = mutableListOf<String>()
            val regularPersisted = mutableListOf<String>()
            pairs.forEach { (origUri, persistedStr) ->
                if (GooglePhotosBridge.isGooglePhotosCloudUri(origUri)) {
                    cloudPersisted.add(persistedStr)
                } else {
                    regularPersisted.add(persistedStr)
                }
            }

            if (cloudPersisted.isNotEmpty()) {
                preferencesRepository.addGooglePhotosUris(cloudPersisted)
            }
            if (regularPersisted.isNotEmpty()) {
                preferencesRepository.addImportedPhotoUris(regularPersisted)
            }

            val totalImported = cloudPersisted.size + regularPersisted.size
            internalState.update {
                it.copy(
                    isAnalyzingImport = false,
                    statusBannerMessage = if (cloudPersisted.isNotEmpty() && regularPersisted.isEmpty()) {
                        "Dodano elementy ze Zdjęć Google: $totalImported"
                    } else {
                        "Zaimportowano elementy: $totalImported"
                    }
                )
            }
        }
    }

    fun importFromGooglePhotos(uris: List<Uri>, openFirstInViewer: Boolean = false) {
        if (uris.isEmpty()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            internalState.update { it.copy(isAnalyzingImport = true) }

            val pairs = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    GooglePhotosBridge.persistOrMaterializeUri(app, uri)?.let { uri to it }
                }.distinctBy { it.second }
            }

            if (pairs.isEmpty()) {
                AppLogger.w(
                    AppLogCategory.GOOGLE_PHOTOS,
                    "GalleryVM",
                    "Nie udało się zaimportować elementów ze Zdjęć Google: ${uris.size}"
                )
                internalState.update {
                    it.copy(
                        isAnalyzingImport = false,
                        statusBannerMessage = "Nie udało się uzyskać dostępu do wybranych multimediów ze Zdjęć Google"
                    )
                }
                return@launch
            }

            // Podczas interaktywnego importu (nie pojedynczego zewnętrznego ACTION_VIEW) sprawdź duplikaty i jakość
            val existing = internalState.value.allPhotos
            if (!openFirstInViewer && existing.isNotEmpty()) {
                val analysis = duplicateDetector.analyzeIncomingImports(
                    persistedPairs = pairs,
                    existingPhotos = existing,
                    fromGooglePhotos = true,
                    openFirstInViewer = false
                )
                if (analysis.duplicateCount > 0) {
                    internalState.update {
                        it.copy(isAnalyzingImport = false, pendingImportAnalysis = analysis)
                    }
                    return@launch
                }
            }

            val persisted = pairs.map { it.second }
            AppLogger.i(
                AppLogCategory.GOOGLE_PHOTOS,
                "GalleryVM",
                "Zaimportowano elementy (${persisted.size}) do kolekcji Zdjęć Google (openViewer=$openFirstInViewer)"
            )

            val firstId = persisted.first()
            val alreadyInMemory = existing.any { it.id == firstId }

            val existingPrefs = latestPreferences.googlePhotosUris
            preferencesRepository.addGooglePhotosUris(persisted)

            internalState.update {
                it.copy(
                    isAnalyzingImport = false,
                    statusBannerMessage = "Zaimportowano elementy ze Zdjęć Google: ${persisted.size}"
                )
            }

            if (persisted.all { it in existingPrefs } && !alreadyInMemory) {
                triggerRescan()
            }
        }
    }

    fun handleIncomingExternalIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_SEND &&
            action != Intent.ACTION_SEND_MULTIPLE
        ) {
            return
        }

        val uris = GooglePhotosBridge.extractUrisFromIntent(intent)
        if (uris.isEmpty()) return

        AppLogger.i(
            AppLogCategory.GOOGLE_PHOTOS,
            "GalleryVM",
            "Obsługa przychodzącej intencji ($action), liczba URI: ${uris.size}"
        )
        importFromGooglePhotos(
            uris = uris,
            openFirstInViewer = false
        )
    }

    fun openPhotoInGooglePhotos(photo: PhotoItem) {
        val opened = GooglePhotosBridge.openInGooglePhotos(getApplication(), photo)
        if (!opened) {
            internalState.update {
                it.copy(statusBannerMessage = "Zdjęcia Google są niedostępne do otwarcia tego elementu")
            }
        }
    }

    fun openGooglePhotosApp() {
        val opened = GooglePhotosBridge.openGooglePhotosApp(getApplication())
        if (!opened) {
            internalState.update {
                it.copy(statusBannerMessage = "Aplikacja Zdjęcia Google nie jest zainstalowana na tym urządzeniu")
            }
        }
    }

    suspend fun loadPhotoDetails(photo: PhotoItem): PhotoExifDetails {
        return scanner.readExifDetails(photo)
    }

    fun saveEditedPhoto(
        sourcePhoto: PhotoItem,
        recipe: PhotoEditRecipe,
        onFinished: (Uri?) -> Unit
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val savedUri = runCatching {
                val rendered = try {
                    renderForExport(app, sourcePhoto.uri, recipe, OfflinePhotoEditorEngine.EXPORT_MAX_EDGE_PX)
                } catch (oom: OutOfMemoryError) {
                    AppLogger.w(
                        AppLogCategory.PHOTO_EDITOR,
                        "GalleryVM",
                        "Brak pamięci przy eksporcie wysokiej rozdzielczości; ponawianie w 2560 px",
                        oom
                    )
                    renderForExport(app, sourcePhoto.uri, recipe, 2560)
                } ?: return@runCatching null

                try {
                    scanner.saveEditedPhoto(
                        bitmap = rendered,
                        sourceDisplayName = sourcePhoto.displayName,
                        suffix = "EDIT"
                    )
                } finally {
                    if (!rendered.isRecycled) {
                        rendered.recycle()
                    }
                }
            }.onFailure { err ->
                AppLogger.e(
                    AppLogCategory.PHOTO_EDITOR,
                    "GalleryVM",
                    "Nie udało się wyeksportować edytowanego zdjęcia",
                    err
                )
            }.getOrNull()

            if (savedUri != null) {
                AppLogger.i(
                    AppLogCategory.PHOTO_EDITOR,
                    "GalleryVM",
                    "Zapisano edytowaną kopię zdjęcia"
                )
                if (internalState.value.mediaStorageAccess == MediaStorageAccess.NONE) {
                    preferencesRepository.addImportedPhotoUris(listOf(savedUri.toString()))
                }
                internalState.update {
                    it.copy(statusBannerMessage = "Zapisano edytowaną kopię w folderze Aparat")
                }
                triggerRescan()
            } else {
                internalState.update {
                    it.copy(statusBannerMessage = "Nie udało się zapisać edytowanego zdjęcia")
                }
            }
            onFinished(savedUri)
        }
    }

    private suspend fun renderForExport(
        app: Application,
        uri: Uri,
        recipe: PhotoEditRecipe,
        maxEdgePx: Int
    ): android.graphics.Bitmap? {
        val baseBitmap = OfflinePhotoEditorEngine.decodeBaseBitmap(
            context = app,
            uri = uri,
            maxEdgePx = maxEdgePx
        ) ?: return null
        return try {
            OfflinePhotoEditorEngine.renderBitmap(
                baseBitmap = baseBitmap,
                recipe = recipe,
                applyCropRect = true,
                includeStrokes = true
            )
        } finally {
            if (!baseBitmap.isRecycled) {
                baseBitmap.recycle()
            }
        }
    }

    fun copyPhotoToFolder(
        photo: PhotoItem,
        destinationFolderPath: String,
        onCompleted: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val normalizedLabel = CameraFolderScanner
                .normalizeDestinationRelativePath(destinationFolderPath, photo.isVideo)
                .trimEnd('/')
            val rootCopiedPath = if (shouldUseRootOperations() && photo.source == PhotoSource.MEDIA_STORE_CAMERA) {
                rootFileManager.copyPhotoAsRoot(photo, destinationFolderPath)
            } else {
                null
            }
            val copiedUri = if (rootCopiedPath == null) {
                scanner.copyPhotoToFolder(photo, destinationFolderPath)
            } else {
                null
            }
            if (rootCopiedPath != null || copiedUri != null) {
                val modeTag = if (rootCopiedPath != null) " (root)" else ""
                AppLogger.i(
                    AppLogCategory.MEDIA,
                    "GalleryVM",
                    "Skopiowano 1 element do folderu docelowego$modeTag"
                )
                internalState.update {
                    it.copy(statusBannerMessage = "Skopiowano do $normalizedLabel$modeTag")
                }
                triggerRescan()
                onCompleted(true)
            } else {
                internalState.update {
                    it.copy(statusBannerMessage = "Nie udało się skopiować do $normalizedLabel")
                }
                onCompleted(false)
            }
        }
    }

    fun movePhotoToFolder(
        photo: PhotoItem,
        destinationFolderPath: String,
        onCompleted: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val normalizedDest = CameraFolderScanner
                .normalizeDestinationRelativePath(destinationFolderPath, photo.isVideo)
                .trimEnd('/')
            if (normalizedDest.equals(photo.folderPath.trim('/'), ignoreCase = true)) {
                internalState.update {
                    it.copy(statusBannerMessage = "Plik znajduje się już w $normalizedDest")
                }
                onCompleted(false)
                return@launch
            }

            if (shouldUseRootOperations() && photo.source == PhotoSource.MEDIA_STORE_CAMERA) {
                val movedPath = rootFileManager.movePhotoAsRoot(photo, destinationFolderPath)
                if (movedPath != null) {
                    removeDeletedFromInMemoryState(setOf(photo.id), internalState.value.trashedItems)
                    internalState.update {
                        it.copy(statusBannerMessage = "Przeniesiono do $normalizedDest (root)")
                    }
                    triggerRescan()
                    onCompleted(true)
                    return@launch
                }
            }

            val copiedUri = scanner.copyPhotoToFolder(photo, destinationFolderPath)
            if (copiedUri == null) {
                internalState.update {
                    it.copy(statusBannerMessage = "Nie udało się przenieść do $normalizedDest")
                }
                onCompleted(false)
                return@launch
            }

            val deleteOutcome = scanner.deletePhotos(listOf(photo))
            if (deleteOutcome.removedImportedUris.isNotEmpty()) {
                preferencesRepository.removeImportedPhotoUris(deleteOutcome.removedImportedUris)
            }
            if (deleteOutcome.removedGooglePhotosUris.isNotEmpty()) {
                preferencesRepository.removeGooglePhotosUris(deleteOutcome.removedGooglePhotosUris)
            }

            if (deleteOutcome.deletedIds.isNotEmpty()) {
                removeDeletedFromInMemoryState(deleteOutcome.deletedIds, internalState.value.trashedItems)
                internalState.update {
                    it.copy(statusBannerMessage = "Przeniesiono do $normalizedDest")
                }
                triggerRescan()
                onCompleted(true)
            } else if (deleteOutcome.requiresMediaStoreConsentUris.isNotEmpty()) {
                // Scoped Storage (Android 11+): kopia docelowa utworzona; poproś system o zgodę na usunięcie oryginału
                internalState.update {
                    it.copy(
                        pendingMediaStoreTrashConsents = emptyList(),
                        pendingMediaStoreVaultConsents = emptyList(),
                        pendingMediaStoreDeleteUris = deleteOutcome.requiresMediaStoreConsentUris,
                        statusBannerMessage = "Potwierdź, aby dokończyć przenoszenie do $normalizedDest"
                    )
                }
                triggerRescan()
                onCompleted(true)
            } else {
                internalState.update {
                    it.copy(statusBannerMessage = "Skopiowano do $normalizedDest (zachowano oryginał)")
                }
                triggerRescan()
                onCompleted(true)
            }
        }
    }

    fun copyPhotosToFolder(
        photos: List<PhotoItem>,
        destinationFolderPath: String
    ) {
        if (photos.isEmpty()) return
        viewModelScope.launch {
            val useRoot = shouldUseRootOperations()
            var copiedCount = 0
            var rootCopiedCount = 0
            val firstVideo = photos.any { it.isVideo }
            val normalizedLabel = CameraFolderScanner
                .normalizeDestinationRelativePath(destinationFolderPath, firstVideo)
                .trimEnd('/')
            for (photo in photos) {
                if (useRoot && photo.source == PhotoSource.MEDIA_STORE_CAMERA) {
                    val dest = rootFileManager.copyPhotoAsRoot(photo, destinationFolderPath)
                    if (dest != null) {
                        copiedCount++
                        rootCopiedCount++
                        continue
                    }
                }
                val uri = scanner.copyPhotoToFolder(photo, destinationFolderPath)
                if (uri != null) copiedCount++
            }
            val modeSuffix = if (rootCopiedCount > 0) " (root)" else ""
            AppLogger.i(
                AppLogCategory.MEDIA,
                "GalleryVM",
                "Skopiowano wsadowo $copiedCount/${photos.size} elementów do folderu docelowego$modeSuffix"
            )
            internalState.update {
                it.copy(
                    isSelectionMode = false,
                    selectedPhotoIds = emptySet(),
                    statusBannerMessage = if (copiedCount > 0) {
                        "Skopiowano elementy ($copiedCount) do $normalizedLabel$modeSuffix"
                    } else {
                        "Nie udało się skopiować wybranych elementów do $normalizedLabel"
                    }
                )
            }
            if (copiedCount > 0) {
                triggerRescan()
            }
        }
    }

    fun movePhotosToFolder(
        photos: List<PhotoItem>,
        destinationFolderPath: String
    ) {
        if (photos.isEmpty()) return
        viewModelScope.launch {
            val useRoot = shouldUseRootOperations()
            val rootMovedIds = mutableSetOf<String>()
            val copiedOriginals = mutableListOf<PhotoItem>()
            var skippedSameFolder = 0
            val firstVideo = photos.any { it.isVideo }
            val normalizedLabel = CameraFolderScanner
                .normalizeDestinationRelativePath(destinationFolderPath, firstVideo)
                .trimEnd('/')

            for (photo in photos) {
                val normalizedDest = CameraFolderScanner
                    .normalizeDestinationRelativePath(destinationFolderPath, photo.isVideo)
                    .trimEnd('/')
                if (normalizedDest.equals(photo.folderPath.trim('/'), ignoreCase = true)) {
                    skippedSameFolder++
                    continue
                }
                if (useRoot && photo.source == PhotoSource.MEDIA_STORE_CAMERA) {
                    val moved = rootFileManager.movePhotoAsRoot(photo, destinationFolderPath)
                    if (moved != null) {
                        rootMovedIds.add(photo.id)
                        continue
                    }
                }
                val copiedUri = scanner.copyPhotoToFolder(photo, destinationFolderPath)
                if (copiedUri != null) {
                    copiedOriginals += photo
                }
            }

            if (rootMovedIds.isEmpty() && copiedOriginals.isEmpty()) {
                internalState.update {
                    it.copy(
                        isSelectionMode = false,
                        selectedPhotoIds = emptySet(),
                        statusBannerMessage = if (skippedSameFolder > 0) {
                            "Wybrane elementy znajdują się już w $normalizedLabel"
                        } else {
                            "Nie udało się przenieść wybranych elementów do $normalizedLabel"
                        }
                    )
                }
                return@launch
            }

            val deleteOutcome = if (copiedOriginals.isNotEmpty()) {
                scanner.deletePhotos(copiedOriginals)
            } else {
                CameraFolderScanner.DeleteOutcome(
                    deletedIds = emptySet(),
                    removedImportedUris = emptySet(),
                    removedGooglePhotosUris = emptySet(),
                    failedCount = 0,
                    requiresMediaStoreConsentUris = emptyList()
                )
            }
            if (deleteOutcome.removedImportedUris.isNotEmpty()) {
                preferencesRepository.removeImportedPhotoUris(deleteOutcome.removedImportedUris)
            }
            if (deleteOutcome.removedGooglePhotosUris.isNotEmpty()) {
                preferencesRepository.removeGooglePhotosUris(deleteOutcome.removedGooglePhotosUris)
            }
            val totalMovedIds = rootMovedIds + deleteOutcome.deletedIds
            if (totalMovedIds.isNotEmpty()) {
                removeDeletedFromInMemoryState(totalMovedIds, internalState.value.trashedItems)
            }

            val movedNow = totalMovedIds.size
            val pendingConsent = deleteOutcome.requiresMediaStoreConsentUris
            val rootSuffix = if (rootMovedIds.isNotEmpty()) " (root)" else ""
            AppLogger.i(
                AppLogCategory.MEDIA,
                "GalleryVM",
                "Przenoszenie wsadowe zakończone: rootMoved=${rootMovedIds.size}, copied=${copiedOriginals.size}, deletedNow=$movedNow, pendingConsent=${pendingConsent.size}"
            )
            internalState.update {
                it.copy(
                    isSelectionMode = false,
                    selectedPhotoIds = emptySet(),
                    pendingMediaStoreTrashConsents = emptyList(),
                    pendingMediaStoreVaultConsents = emptyList(),
                    pendingMediaStoreDeleteUris = pendingConsent,
                    statusBannerMessage = when {
                        pendingConsent.isNotEmpty() ->
                            "Potwierdź, aby dokończyć przenoszenie elementów (${pendingConsent.size}) do $normalizedLabel"
                        movedNow > 0 ->
                            "Przeniesiono elementy ($movedNow) do $normalizedLabel$rootSuffix"
                        else ->
                            "Skopiowano elementy (${copiedOriginals.size}) do $normalizedLabel (zachowano oryginały)"
                    }
                )
            }
            triggerRescan()
        }
    }

    fun renameFolder(
        folder: ScannedFolder,
        newName: String
    ) {
        val folderPhotos = internalState.value.allPhotos.filter { it.folderPath == folder.path }
        if (folderPhotos.isEmpty()) {
            internalState.update {
                it.copy(statusBannerMessage = "Folder „${folder.name}” nie zawiera plików multimedialnych do przeniesienia")
            }
            return
        }
        val targetPath = CollectionFolderSorter.buildSiblingRenamedPath(
            currentFolderPath = folder.path,
            newFolderName = newName,
            hasAnyVideo = folderPhotos.any { it.isVideo }
        )
        if (targetPath == null) {
            internalState.update {
                it.copy(statusBannerMessage = "Wpisz inną poprawną nazwę folderu")
            }
            return
        }
        AppLogger.i(
            AppLogCategory.MEDIA,
            "GalleryVM",
            "Zmiana nazwy folderu (elementy: ${folderPhotos.size})"
        )
        val currentCustomOrder = latestPreferences.collectionsCustomOrder
        if (currentCustomOrder.isNotEmpty() && folder.path in currentCustomOrder) {
            val updatedOrder = currentCustomOrder.map { existing ->
                if (existing == folder.path) targetPath else existing
            }.distinct()
            viewModelScope.launch {
                preferencesRepository.setCollectionsCustomOrder(updatedOrder)
            }
        }
        if (shouldUseRootOperations() && folderPhotos.all { it.source == PhotoSource.MEDIA_STORE_CAMERA }) {
            viewModelScope.launch {
                val renamedAtomically = rootFileManager.renameFolderAsRoot(folder.path, targetPath)
                if (renamedAtomically) {
                    internalState.update {
                        it.copy(statusBannerMessage = "Zmieniono nazwę folderu na ${targetPath.substringAfterLast('/')} (root)")
                    }
                    triggerRescan()
                } else {
                    movePhotosToFolder(folderPhotos, targetPath)
                }
            }
            return
        }
        movePhotosToFolder(folderPhotos, targetPath)
    }

    fun triggerRescan(overridePrefs: GalleryPreferences? = null) {
        val prefs = overridePrefs ?: latestPreferences
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            AppLogger.i(
                AppLogCategory.SCANNER,
                "GalleryVM",
                "Rozpoczynanie skanowania (roots=${prefs.connectedTreeUris.size}, imported=${prefs.importedPhotoUris.size}, googlePhotos=${prefs.googlePhotosUris.size}, subfolders=${prefs.includeSubfolders}, smartQuality=${prefs.smartQualityFilter})"
            )
            internalState.update { state ->
                state.copy(
                    scanProgress = state.scanProgress.copy(
                        isScanning = true,
                        currentFolder = CameraFolderScanner.DEFAULT_CAMERA_RELATIVE_PATH,
                        foldersScanned = 0,
                        photosFound = 0
                    )
                )
            }

            val result = scanner.scanAll(
                connectedTreeUris = prefs.connectedTreeUris,
                importedPhotoUris = prefs.importedPhotoUris,
                googlePhotosUris = prefs.googlePhotosUris,
                includeSubfolders = prefs.includeSubfolders,
                smartQualityFilter = prefs.smartQualityFilter,
                onProgress = { folder, foldersScanned, photosFound ->
                    internalState.update { state ->
                        state.copy(
                            scanProgress = state.scanProgress.copy(
                                isScanning = true,
                                currentFolder = folder,
                                foldersScanned = foldersScanned,
                                photosFound = photosFound
                            )
                        )
                    }
                }
            )

            AppLogger.i(
                AppLogCategory.SCANNER,
                "GalleryVM",
                "Skanowanie zakończone w ${result.durationMs} ms: znaleziono ${result.photos.size} elementów w ${result.folders.size} folderach (filteredLowQuality=${result.filteredLowQualityCount})"
            )

            internalState.update { state ->
                val validSelectedFolder = state.selectedFolderPath?.takeIf { selected ->
                    result.folders.any { it.path == selected }
                }
                state.copy(
                    allPhotos = result.photos,
                    scannedFolders = result.folders,
                    connectedRoots = result.roots,
                    filteredLowQualityCount = result.filteredLowQualityCount,
                    selectedFolderPath = validSelectedFolder,
                    scanProgress = ScanProgress(
                        isScanning = false,
                        currentFolder = "",
                        foldersScanned = result.foldersScannedCount,
                        photosFound = result.photos.size,
                        lastScanTimestampMillis = System.currentTimeMillis(),
                        lastScanDurationMs = result.durationMs
                    )
                )
            }

            hydrateOriginalTimestamps(result.photos)
            indexSmartSearchTraits(result.photos)
            if (prefs.autoSyncGooglePhotosCheck) {
                refreshGooglePhotosSyncSummary(result.photos, prefs, recordSyncTime = false)
            }
        }
    }

    fun generateSamplePhotos(count: Int = 20) {
        if (internalState.value.isGeneratingSamplePhotos) return
        sampleSeedJob?.cancel()
        sampleSeedJob = viewModelScope.launch {
            internalState.update { it.copy(isGeneratingSamplePhotos = true) }
            try {
                val created = EmulatorSamplePhotoGenerator.generateSamplePhotosInMediaStore(
                    context = getApplication(),
                    count = count,
                    seed = System.currentTimeMillis()
                )
                preferencesRepository.setEmulatorSamplesSeeded(true)
                if (created.isNotEmpty()) {
                    internalState.update {
                        it.copy(statusBannerMessage = "Dodano losowe zdjęcia (${created.size}) do Aparatu i Kolekcji")
                    }
                    triggerRescan()
                } else {
                    internalState.update {
                        it.copy(statusBannerMessage = "Nie udało się utworzyć przykładowych zdjęć")
                    }
                }
            } finally {
                internalState.update { it.copy(isGeneratingSamplePhotos = false) }
            }
        }
    }

    private fun indexSmartSearchTraits(photos: List<PhotoItem>) {
        if (photos.isEmpty()) return
        smartIndexJob?.cancel()
        smartIndexJob = viewModelScope.launch {
            internalState.update { it.copy(isIndexingSmartSearch = true) }
            smartSearchEngine.indexNewItems(photos) { updatedMap ->
                internalState.update { it.copy(indexedTraits = updatedMap) }
            }
            internalState.update { it.copy(isIndexingSmartSearch = false) }
        }
    }

    private fun hydrateOriginalTimestamps(photos: List<PhotoItem>) {
        val needsHydration = photos.any {
            it.dateTakenMillis == null || it.dateTakenMillis <= 0L || (it.isVideo && it.durationMillis <= 0L)
        }
        if (!needsHydration) return
        timestampJob?.cancel()
        timestampJob = viewModelScope.launch {
            val resolvedMap = scanner.resolveMediaMetadata(photos)
            if (resolvedMap.isEmpty()) return@launch
            internalState.update { state ->
                val updatedPhotos = state.allPhotos.map { item ->
                    val meta = resolvedMap[item.id]
                    if (meta != null) {
                        item.copy(
                            dateTakenMillis = meta.dateTakenMillis?.takeIf { it > 0L } ?: item.dateTakenMillis,
                            durationMillis = meta.durationMillis?.takeIf { it > 0L } ?: item.durationMillis,
                            width = if (item.width <= 0 && meta.width > 0) meta.width else item.width,
                            height = if (item.height <= 0 && meta.height > 0) meta.height else item.height
                        )
                    } else {
                        item
                    }
                }
                val updatedFolders = rebuildScannedFolders(state.scannedFolders, updatedPhotos)
                state.copy(
                    allPhotos = updatedPhotos,
                    scannedFolders = updatedFolders
                )
            }
        }
    }

    private fun rebuildScannedFolders(
        existingFolders: List<ScannedFolder>,
        photos: List<PhotoItem>
    ): List<ScannedFolder> {
        val photosByFolder = photos.groupBy { it.folderPath }
        val existingByPath = existingFolders.associateBy { it.path }
        val activePaths = if (latestPreferences.smartQualityFilter) {
            photosByFolder.keys
        } else {
            (existingByPath.keys + photosByFolder.keys)
        }
        return CollectionFolderSorter.sortCollections(
            activePaths.mapNotNull { path ->
                val items = photosByFolder[path].orEmpty()
                val existing = existingByPath[path]
                if (items.isEmpty() && latestPreferences.smartQualityFilter) {
                    return@mapNotNull null
                }
                val newest = items.maxByOrNull { it.effectiveOriginalTimestampMillis }
                val normalized = path.trim('/').lowercase(java.util.Locale.US)
                ScannedFolder(
                    path = path,
                    name = existing?.name ?: path.substringAfterLast('/'),
                    photoCount = items.size,
                    videoCount = items.count { it.isVideo },
                    totalSizeBytes = items.sumOf { it.sizeBytes },
                    coverUri = newest?.uri,
                    coverIsVideo = newest?.isVideo == true,
                    lastModifiedMillis = newest?.effectiveOriginalTimestampMillis ?: existing?.lastModifiedMillis ?: 0L,
                    isDefaultCameraRoot = normalized == "dcim/camera",
                    isSubfolderOfCamera = normalized.startsWith("dcim/camera/")
                )
            }
        )
    }

    private fun filterAndSortPhotos(
        photos: List<PhotoItem>,
        selectedFolder: String?,
        mediaFilter: MediaFilter,
        searchQuery: String,
        smartPreset: SmartSearchPreset,
        smartCamera: String?,
        smartLocation: String?,
        traitsBySig: Map<String, IndexedMediaTraits>,
        sortOrder: SortOrder
    ): List<PhotoItem> {
        val filtered = photos.filter { photo ->
            val matchesFolder = selectedFolder == null || photo.folderPath == selectedFolder
            val matchesType = when (mediaFilter) {
                MediaFilter.ALL -> true
                MediaFilter.PHOTOS -> !photo.isVideo
                MediaFilter.VIDEOS -> photo.isVideo
            }
            val traits = traitsBySig[smartSearchEngine.signatureFor(photo)]
            val matchesSearch = smartSearchEngine.matches(
                photo = photo,
                traits = traits,
                preset = smartPreset,
                selectedCamera = smartCamera,
                selectedLocation = smartLocation,
                query = searchQuery
            )
            matchesFolder && matchesType && matchesSearch
        }

        return when (sortOrder) {
            SortOrder.DATE_TAKEN_NEWEST -> filtered.sortedByDescending { it.effectiveOriginalTimestampMillis }
            SortOrder.DATE_TAKEN_OLDEST -> filtered.sortedBy { it.effectiveOriginalTimestampMillis }
            SortOrder.NEWEST -> filtered.sortedByDescending { it.dateModifiedMillis }
            SortOrder.OLDEST -> filtered.sortedBy { it.dateModifiedMillis }
            SortOrder.NAME_ASC -> filtered.sortedBy { it.displayName.lowercase() }
            SortOrder.NAME_DESC -> filtered.sortedByDescending { it.displayName.lowercase() }
            SortOrder.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            SortOrder.SIZE_ASC -> filtered.sortedBy { it.sizeBytes }
        }
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val prefsRepo = GalleryPreferencesRepository(application)
            val scanner = CameraFolderScanner(application)
            val recycleBin = RecycleBinManager(application)
            val duplicateDetector = DuplicatePhotoDetector(application)
            val privateVault = PrivateVaultManager(application)
            val smartSearch = SmartSearchEngine(application)
            return GalleryViewModel(
                application = application,
                preferencesRepository = prefsRepo,
                scanner = scanner,
                recycleBinManager = recycleBin,
                duplicateDetector = duplicateDetector,
                privateVaultManager = privateVault,
                smartSearchEngine = smartSearch
            ) as T
        }
    }
}

