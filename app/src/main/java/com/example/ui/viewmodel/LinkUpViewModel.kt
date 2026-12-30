package com.example.ui.viewmodel

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.gallery.GalleryController
import com.example.data.gallery.GalleryDeletePromptRequest
import com.example.data.gallery.GalleryImage
import com.example.data.gallery.GalleryUiState
import com.example.data.local.AppDatabase
import com.example.data.local.AppLockAuthMethod
import com.example.data.local.AppSettings
import com.example.data.local.DevicePermissionAudit
import com.example.data.local.DiagnosticReport
import com.example.data.local.FavoriteRepository
import com.example.data.local.FileConflictAction
import com.example.data.local.FileManagerRepository
import com.example.data.local.HiddenItemRecord
import com.example.data.local.HiddenItemsRepository
import com.example.data.local.HideActionOutcome
import com.example.data.local.LinkupFolderCategory
import com.example.data.local.LinkupStorageManager
import com.example.data.local.LinkupStorageStatus
import com.example.data.local.NoteRepository
import com.example.data.local.SecureVaultRepository
import com.example.data.local.SettingsRepository
import com.example.data.local.StorageScanWorker
import com.example.data.local.StorageScannerEngine
import com.example.data.local.TrashRepository
import com.example.data.local.UnhideActionOutcome
import com.example.data.local.VaultManager
import com.example.data.processing.ArchiveDuplicatePolicy
import com.example.data.processing.ArchiveExtractResult
import com.example.data.processing.ArchiveInspection
import com.example.data.processing.ArchiveProgress
import com.example.data.processing.StorageOutputHelper
import com.example.data.processing.ToolResult
import com.example.data.model.ExternalStorageAccount
import com.example.data.model.FavoriteItem
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.Note
import com.example.data.model.NoteItem
import com.example.data.model.NotificationItem
import com.example.data.model.SecureVaultItem
import com.example.data.model.StorageDashboardStats
import com.example.data.model.StorageDevice
import com.example.data.model.StorageScanState
import com.example.data.model.StorageSource
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.model.TaskRepeatRule
import com.example.data.model.TrashItem
import com.example.data.model.TrashMoveResult
import com.example.data.model.TrashOpResult
import com.example.data.model.TrashPendingConfirmation
import com.example.data.model.TrashRestoreResult
import com.example.data.music.MusicPlaybackHolder
import com.example.data.music.MusicPlaylist
import com.example.data.music.MusicPlayerController
import com.example.data.music.MusicTrack
import com.example.data.music.MusicUiState
import com.example.ui.theme.AppThemeMode
import com.example.util.LocaleHelper
import com.example.util.NotificationHelper
import com.example.util.StoragePermissionHelper
import com.example.util.StoragePermissionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class FileSortBy {
    NAME,
    DATE,
    SIZE,
    TYPE
}

enum class ViewMode {
    LIST,
    GRID
}

class LinkUpViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getDatabase(application)
    private val indexedFileDao = database.indexedFileDao()
    private val repository = FileManagerRepository(application, indexedFileDao)
    val fileRepository: FileManagerRepository get() = repository
    val pdfEngine get() = repository.pdfEngine
    val documentContentEngine = com.example.data.processing.DocumentContentEngine(application, pdfEngine)
    val documentProgressStore = com.example.data.processing.DocumentReadingProgressStore(application)
    val mediaEngine get() = repository.mediaEngine
    val archiveEngine get() = repository.archiveEngine
    val utilityEngine get() = repository.utilityEngine
    val authManager = com.example.data.local.AuthManager(application)
    val currentUser = authManager.currentUser
    val isIntroCompleted = authManager.isIntroCompleted

    val vaultManager = VaultManager(application)
    val settingsRepository = SettingsRepository(
        context = application,
        vaultManager = vaultManager,
        initialAccountId = authManager.currentUser.value?.id
    )
    val appSettings: StateFlow<AppSettings> = combine(
        settingsRepository.settingsFlow,
        VaultManager.entitlementVersion
    ) { settings, _ ->
        if (settings.themeMode == AppThemeMode.GOLDEN && !vaultManager.isVipActive()) {
            settings.copy(themeMode = AppThemeMode.BLACK)
        } else {
            settings
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AppSettings(
            biometricsEnabled = vaultManager.isBiometricsEnabled(),
            fingerprintEnabled = vaultManager.isFingerprintEnabled(),
            faceEnabled = vaultManager.isFaceEnabled(),
            appLockEnabled = vaultManager.isAppLockEnabled(),
            appLockAuthMethod = vaultManager.getAuthMethod(),
            autoLockTimeoutMs = vaultManager.getAutoLockTimeoutMs()
        )
    )

    private val noteDao = database.noteDao()
    val noteRepository = NoteRepository(noteDao)
    val taskRepository = com.example.data.local.TaskRepository.getInstance(application)
    val recentFilesRepository = com.example.data.local.RecentFilesRepository.getInstance(application)
    val recentItemsTracker = com.example.data.local.RecentItemsTracker.getInstance(application)
    val recentUnmonitoredLocations: StateFlow<List<String>> = recentItemsTracker.unmonitoredLocations
    val notificationRepository = com.example.data.local.NotificationRepository.getInstance(application)
    val remoteShareSessionDao = database.remoteShareSessionDao()
    val installedAppsRepository = com.example.data.local.InstalledAppsRepository.getInstance(application)
    val installedApps: StateFlow<List<com.example.data.model.InstalledAppInfo>> = installedAppsRepository.apps
    val isLoadingInstalledApps: StateFlow<Boolean> = installedAppsRepository.isLoading
    val secureVaultRepository = SecureVaultRepository(database.secureVaultDao())
    val musicController: MusicPlayerController = MusicPlaybackHolder.getController(application)
    val musicState: StateFlow<MusicUiState> = musicController.state

    private val favoriteDao = database.favoriteDao()
    val favoriteRepository = FavoriteRepository(application, favoriteDao, indexedFileDao)
    val galleryController = GalleryController(
        context = application,
        scope = viewModelScope,
        indexedFileDao = indexedFileDao,
        favoriteRepository = favoriteRepository
    )
    val galleryUiState: StateFlow<GalleryUiState> = galleryController.uiState
    val pendingGalleryDeleteRequest: StateFlow<GalleryDeletePromptRequest?> = galleryController.pendingDeleteRequest

    val videoController: com.example.video.VideoPlaybackController =
        com.example.video.VideoPlaybackHolder.getController(application)
    val videoUiState: StateFlow<com.example.data.video.VideoUiState> = videoController.libraryState
    val videoPlaybackState: StateFlow<com.example.data.video.VideoPlaybackState> = videoController.playbackState
    val videoCastState: StateFlow<com.example.data.video.VideoCastState> = videoController.castState

    val trashRepository = TrashRepository(
        context = application,
        trashDao = database.trashDao(),
        indexedFileDao = indexedFileDao,
        fileRepository = repository,
        favoriteDao = favoriteDao
    )

    val hiddenRepository = HiddenItemsRepository(
        context = application,
        indexedFileDao = indexedFileDao,
        fileRepository = repository
    ).also { hiddenRepo ->
        repository.hiddenPathsProvider = { hiddenRepo.getHiddenOriginalPathsNormalized() }
    }

    val hiddenItems: StateFlow<List<HiddenItemRecord>> = hiddenRepository.allHiddenItems
        .stateIn(viewModelScope, SharingStarted.Eagerly, hiddenRepository.getHiddenSnapshot())

    private val _isScanningHiddenItems = MutableStateFlow(false)
    val isScanningHiddenItems: StateFlow<Boolean> = _isScanningHiddenItems.asStateFlow()

    private val _archiveProgress = MutableStateFlow<ArchiveProgress?>(null)
    val archiveProgress: StateFlow<ArchiveProgress?> = _archiveProgress.asStateFlow()

    val favoriteItems: StateFlow<List<FavoriteItem>> = favoriteRepository.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val favoritePaths: StateFlow<Set<String>> = favoriteItems
        .map { list -> list.map { it.normalizedPath }.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val cloudController = com.example.data.cloud.CloudController(
        context = application,
        scope = viewModelScope,
        repository = com.example.data.cloud.CloudStorageLocator.getRepository(application),
        indexedFileDao = indexedFileDao,
        fileRepository = repository,
        wifiOnlyProvider = { appSettings.value.wifiOnlyTransfers },
        maxSimultaneousDownloadsProvider = { appSettings.value.maxSimultaneousDownloads },
        downloadDirProvider = {
            appSettings.value.defaultDownloadPath
                .takeIf { it.startsWith("/") && !LinkupStorageManager.isLegacyDownloadLinkupPath(it) }
                ?.let { File(it) }
        },
        onNotifyMessage = { msg -> showSnackbar(msg) },
        onLocalFileAdded = {
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
    )
    val cloudAccounts: StateFlow<List<com.example.data.cloud.CloudAccount>> = cloudController.accounts
    val cloudBrowserState: StateFlow<com.example.data.cloud.CloudBrowserUiState> = cloudController.browserState
    val cloudTransfers: StateFlow<List<com.example.data.cloud.CloudTransferTask>> = cloudController.activeTransfers
    val isConnectingCloudAuth: StateFlow<Boolean> = cloudController.isConnectingAuth
    val cloudAuthError: StateFlow<String?> = cloudController.authErrorMessage

    // 0: Explore, 1: Files, 2: Home, 3: Tools, 4: Settings
    private val _selectedTab = MutableStateFlow(2)
    val selectedTab: StateFlow<Int> = _selectedTab.asStateFlow()

    // Theme mode
    private val _themeMode = MutableStateFlow(AppThemeMode.BLACK)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    // Permission status & Audit & Linkup folder health
    private val _permissionStatus = MutableStateFlow(StoragePermissionHelper.getPermissionStatus(application))
    val permissionStatus: StateFlow<StoragePermissionStatus> = _permissionStatus.asStateFlow()

    private val _linkupStorageStatus = MutableStateFlow(
        LinkupStorageStatus(
            rootDir = application.filesDir,
            displayPath = "Internal Storage/Linkup",
            isPrimaryRootLocation = false,
            isAppSandboxFallback = false,
            subfoldersReady = true,
            needsStoragePermission = false,
            permissionMessage = null
        )
    )
    val linkupStorageStatus: StateFlow<LinkupStorageStatus> = _linkupStorageStatus.asStateFlow()

    private val _permissionAudit = MutableStateFlow(
        DevicePermissionAudit(
            storageStatus = "Checking...",
            storageGranted = _permissionStatus.value.hasAnyAccess,
            biometricStatus = "Checking...",
            biometricReady = false,
            networkStatus = "Checking...",
            networkActive = true,
            notificationStatus = "Checking...",
            notificationGranted = true
        )
    )
    val permissionAudit: StateFlow<DevicePermissionAudit> = _permissionAudit.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    @Volatile
    private var cachedSqlCategoryBreakdown: Map<FileCategory, Long> = emptyMap()

    @Volatile
    private var lastRefreshStorageAtMs: Long = 0L

    // Storage Devices
    private val _storageDevices = MutableStateFlow<List<StorageDevice>>(emptyList())
    val storageDevices: StateFlow<List<StorageDevice>> = _storageDevices.asStateFlow()

    // Hidden files toggle
    private val _showHiddenFiles = MutableStateFlow(repository.isShowHiddenFilesEnabled())
    val showHiddenFiles: StateFlow<Boolean> = _showHiddenFiles.asStateFlow()

    // Live Scan State
    private val _scanState = MutableStateFlow(StorageScanState())
    val scanState: StateFlow<StorageScanState> = _scanState.asStateFlow()

    private var lowStorageNotifiedThisSession = false
    private var initialSettingsApplied = false

    // Persistent Indexed Files from Room DB (survives restarts immediately; processed off-Main)
    val indexedFiles: StateFlow<List<FileItem>> = combine(
        indexedFileDao.observeAll(),
        hiddenItems
    ) { entities, _ ->
        entities
            .filter { !hiddenRepository.isPathHidden(it.path) }
            .map { it.toFileItem(isFavorite = repository.isFavorite(it.path)) }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val downloadFiles: StateFlow<List<FileItem>> = combine(
        indexedFiles,
        _showHiddenFiles
    ) { items, includeHidden ->
        items.filter {
            !it.isDirectory &&
                (it.category == FileCategory.DOWNLOADS || StorageScannerEngine.isInDownloadsFolder(it.path)) &&
                (includeHidden || !it.isHidden) &&
                !hiddenRepository.isPathHidden(it.path)
        }.sortedByDescending { it.modifiedTime }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _highlightedFilePath = MutableStateFlow<String?>(null)
    val highlightedFilePath: StateFlow<String?> = _highlightedFilePath.asStateFlow()

    val recentFilesHistory: StateFlow<List<com.example.data.local.RecentFileEntity>> = combine(
        recentFilesRepository.observeRecentFiles(),
        appSettings,
        _showHiddenFiles,
        hiddenItems
    ) { entities, settings, includeHidden, _ ->
        if (settings.incognitoBrowsing || !settings.trackRecentFiles) {
            emptyList()
        } else {
            entities.filter {
                (includeHidden || !it.isHidden) &&
                    !hiddenRepository.isPathHidden(it.path)
            }
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _recentFiles = MutableStateFlow<List<FileItem>>(emptyList())
    val recentFiles: StateFlow<List<FileItem>> = _recentFiles.asStateFlow()

    private val _scannedZipFiles = MutableStateFlow<List<FileItem>>(emptyList())

    val zipFiles: StateFlow<List<FileItem>> = combine(
        indexedFiles,
        _scannedZipFiles,
        hiddenItems
    ) { indexed, scanned, _ ->
        val merged = LinkedHashMap<String, FileItem>()
        for (item in indexed) {
            if (!item.isDirectory &&
                item.extension.equals("zip", ignoreCase = true) &&
                !hiddenRepository.isPathHidden(item.path)
            ) {
                merged.putIfAbsent(StorageScannerEngine.normalizePathKey(item.path), item)
            }
        }
        for (item in scanned) {
            if (!item.isDirectory &&
                item.extension.equals("zip", ignoreCase = true) &&
                !hiddenRepository.isPathHidden(item.path)
            ) {
                merged.putIfAbsent(StorageScannerEngine.normalizePathKey(item.path), item)
            }
        }
        merged.values.sortedByDescending { it.modifiedTime }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Dashboard Statistics derived directly from StorageDevices + Indexed Files
    val dashboardStats: StateFlow<StorageDashboardStats> = combine(
        _storageDevices,
        indexedFiles
    ) { devices, items ->
        repository.scannerEngine.buildDashboardStats(items, devices)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, StorageDashboardStats())

    // Current File Browser State
    private val _currentSource = MutableStateFlow(StorageSource.LOCAL)
    val currentSource: StateFlow<StorageSource> = _currentSource.asStateFlow()

    private val _currentPath = MutableStateFlow(repository.getRootPath())
    val currentPath: StateFlow<String> = _currentPath.asStateFlow()

    private val _filesInCurrentDir = MutableStateFlow<List<FileItem>>(emptyList())
    val filesInCurrentDir: StateFlow<List<FileItem>> = _filesInCurrentDir.asStateFlow()

    val downloadsRootPath: String by lazy {
        val publicDl = android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DOWNLOADS
        )
        if (publicDl != null && (publicDl.exists() || publicDl.parentFile?.canWrite() == true)) {
            publicDl.absolutePath
        } else {
            File(repository.getRootPath(), android.os.Environment.DIRECTORY_DOWNLOADS).absolutePath
        }
    }

    private val _downloadsCurrentPath = MutableStateFlow("")
    val downloadsCurrentPath: StateFlow<String> = _downloadsCurrentPath.asStateFlow()

    private val _downloadsItems = MutableStateFlow<List<FileItem>>(emptyList())
    val downloadsItems: StateFlow<List<FileItem>> = _downloadsItems.asStateFlow()

    val documentFiles: StateFlow<List<FileItem>> = combine(
        indexedFiles,
        filesInCurrentDir,
        recentFiles,
        _showHiddenFiles
    ) { indexed, currentDir, recent, includeHidden ->
        val base = indexed.ifEmpty { currentDir + recent }
        base.asSequence()
            .filter { com.example.data.model.DocumentClassifier.isDocument(it) }
            .filter { (includeHidden || !it.isHidden) && !hiddenRepository.isPathHidden(it.path) }
            .distinctBy { it.path }
            .sortedByDescending { it.modifiedTime }
            .toList()
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _viewMode = MutableStateFlow(ViewMode.LIST)
    val viewMode: StateFlow<ViewMode> = _viewMode.asStateFlow()

    private val _sortBy = MutableStateFlow(FileSortBy.NAME)
    val sortBy: StateFlow<FileSortBy> = _sortBy.asStateFlow()

    private val _sortAscending = MutableStateFlow(true)
    val sortAscending: StateFlow<Boolean> = _sortAscending.asStateFlow()

    private val _selectedCategory = MutableStateFlow(FileCategory.ALL)
    val selectedCategory: StateFlow<FileCategory> = _selectedCategory.asStateFlow()

    // Multi-selection
    private val _selectedFiles = MutableStateFlow<Set<String>>(emptySet())
    val selectedFiles: StateFlow<Set<String>> = _selectedFiles.asStateFlow()

    val isMultiSelectMode: Boolean get() = _selectedFiles.value.isNotEmpty()

    // Clipboard for copy / cut
    private val _clipboardFiles = MutableStateFlow<List<FileItem>>(emptyList())
    val hasClipboardContent: Boolean get() = _clipboardFiles.value.isNotEmpty()
    private var isCutOperation: Boolean = false

    // Unified Top-Bar Context Search
    private val _isSearchExpanded = MutableStateFlow(false)
    val isSearchExpanded: StateFlow<Boolean> = _isSearchExpanded.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchTypeFilter = MutableStateFlow(com.example.ui.search.UnifiedSearchTypeFilter.ALL)
    val searchTypeFilter: StateFlow<com.example.ui.search.UnifiedSearchTypeFilter> = _searchTypeFilter.asStateFlow()

    private val _isNotificationCenterOpen = MutableStateFlow(false)
    val isNotificationCenterOpen: StateFlow<Boolean> = _isNotificationCenterOpen.asStateFlow()

    private val _isProfileOpen = MutableStateFlow(false)
    val isProfileOpen: StateFlow<Boolean> = _isProfileOpen.asStateFlow()

    private val _isPremiumOpen = MutableStateFlow(false)
    val isPremiumOpen: StateFlow<Boolean> = _isPremiumOpen.asStateFlow()

    private val _isVaultUnlocked = MutableStateFlow(false)
    val isVaultUnlocked: StateFlow<Boolean> = _isVaultUnlocked.asStateFlow()

    private val _isVaultDialogOpen = MutableStateFlow(false)
    val isVaultDialogOpen: StateFlow<Boolean> = _isVaultDialogOpen.asStateFlow()

    private val _activeTextEditorFile = MutableStateFlow<FileItem?>(null)
    val activeTextEditorFile: StateFlow<FileItem?> = _activeTextEditorFile.asStateFlow()

    private val _activePdfFile = MutableStateFlow<FileItem?>(null)
    val activePdfFile: StateFlow<FileItem?> = _activePdfFile.asStateFlow()

    private val _activeReaderDocument = MutableStateFlow<FileItem?>(null)
    val activeReaderDocument: StateFlow<FileItem?> = _activeReaderDocument.asStateFlow()

    private val _isStorageAnalyzerOpen = MutableStateFlow(false)
    val isStorageAnalyzerOpen: StateFlow<Boolean> = _isStorageAnalyzerOpen.asStateFlow()

    private val _managedStorageSource = MutableStateFlow(StorageSource.LOCAL)
    val managedStorageSource: StateFlow<StorageSource> = _managedStorageSource.asStateFlow()

    private val _managedCloudAccountId = MutableStateFlow<String?>(null)
    val managedCloudAccountId: StateFlow<String?> = _managedCloudAccountId.asStateFlow()

    private val _secondaryRouteStack = MutableStateFlow<List<String>>(emptyList())
    val secondaryRouteStack: StateFlow<List<String>> = _secondaryRouteStack.asStateFlow()

    private val _activeToolId = MutableStateFlow<String?>(null)
    val activeToolId: StateFlow<String?> = _activeToolId.asStateFlow()

    private val _settingsSubPage = MutableStateFlow<com.example.ui.screens.settings.SettingsSubPage?>(null)
    val settingsSubPage: StateFlow<com.example.ui.screens.settings.SettingsSubPage?> = _settingsSubPage.asStateFlow()

    private val _isLauncherShortcutSession = MutableStateFlow(false)
    val isLauncherShortcutSession: StateFlow<Boolean> = _isLauncherShortcutSession.asStateFlow()

    private val _isDuplicateScannerOpen = MutableStateFlow(false)
    val isDuplicateScannerOpen: StateFlow<Boolean> = _isDuplicateScannerOpen.asStateFlow()

    private val _isShareModalOpen = MutableStateFlow(false)
    val isShareModalOpen: StateFlow<Boolean> = _isShareModalOpen.asStateFlow()

    private val _activeAudioFile = MutableStateFlow<FileItem?>(null)
    val activeAudioFile: StateFlow<FileItem?> = _activeAudioFile.asStateFlow()

    private val _isPlayingAudio = MutableStateFlow(false)
    val isPlayingAudio: StateFlow<Boolean> = _isPlayingAudio.asStateFlow()

    // Persistent Notifications backed by Room
    val notificationsHistory: StateFlow<List<com.example.data.local.AppNotificationEntity>> =
        notificationRepository.observeAll()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _notifications = MutableStateFlow<List<NotificationItem>>(emptyList())
    val notifications: StateFlow<List<NotificationItem>> = _notifications.asStateFlow()

    val unreadNotificationsCountFlow: StateFlow<Int> =
        notificationRepository.observeUnreadCount()
            .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    val unreadNotificationCount: Int get() = _notifications.value.count { !it.isRead }

    // Room Notes
    val allNotes: StateFlow<List<NoteItem>> = noteDao.getAllNotes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Unified Room Tasks (shared with Home-Screen Widget & Notification Scheduler)
    val allTasks: StateFlow<List<TaskItem>> = taskRepository.allTasks
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Encrypted Room Database Secured Vault Items
    val securedVaultItems: StateFlow<List<SecureVaultItem>> = secureVaultRepository.allSecuredItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Feedback Toast/Snackbar message
    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    // External Storage & Cloud accounts (combines connected Cloud Storage accounts and local mounted volumes)
    private val _manualExternalAccounts = MutableStateFlow<List<ExternalStorageAccount>>(emptyList())
    val externalAccounts: StateFlow<List<ExternalStorageAccount>> = combine(
        cloudController.accounts,
        _manualExternalAccounts
    ) { _, manual ->
        cloudController.toExternalStorageSummaries() + manual
    }.stateIn(viewModelScope, SharingStarted.Eagerly, cloudController.toExternalStorageSummaries())

    private val _isInsightsRefreshing = MutableStateFlow(false)
    private val _insightsLastUpdatedMs = MutableStateFlow(0L)

    val storageInsights: StateFlow<com.example.data.model.StorageInsightsSummary> = combine(
        _storageDevices,
        indexedFiles,
        cloudAccounts,
        _manualExternalAccounts,
        _permissionStatus
    ) { devices, items, clouds, manualExt, perm ->
        val internal = repository.scannerEngine.buildInternalStorageInsight(items, devices)
        val sdCard = repository.scannerEngine.buildSdCardInsight(items, devices)
        val cloudList = repository.scannerEngine.buildCloudStorageInsights(clouds, manualExt)
        com.example.data.model.StorageInsightsSummary(
            internalStorage = internal,
            sdCard = sdCard,
            cloudAccounts = cloudList,
            hasStoragePermission = perm.hasAnyAccess,
            isRefreshing = _isInsightsRefreshing.value,
            lastUpdatedMs = _insightsLastUpdatedMs.value
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.example.data.model.StorageInsightsSummary())

    // Persistent Trash items backed by Room database and .linkup_trash staging
    val trashItems: StateFlow<List<TrashItem>> = trashRepository.observeTrashItems()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _pendingTrashMediaConfirm = MutableStateFlow<TrashPendingConfirmation?>(null)
    val pendingTrashMediaConfirm: StateFlow<TrashPendingConfirmation?> = _pendingTrashMediaConfirm.asStateFlow()

    private val pendingMediaConfirmQueue = ArrayDeque<TrashPendingConfirmation>()

    private val _missingLocationRestoreQueue = MutableStateFlow<List<TrashItem>>(emptyList())
    val missingLocationRestoreQueue: StateFlow<List<TrashItem>> = _missingLocationRestoreQueue.asStateFlow()

    private var activeScanJob: Job? = null
    private var mediaObserverDebounceJob: Job? = null
    private var downloadsLoadJob: Job? = null

    private val mediaStoreObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            super.onChange(selfChange)
            scheduleDebouncedRescan()
        }
    }

    init {
        refreshTrashItems()
        viewModelScope.launch(Dispatchers.IO) {
            refreshPermissionStatusSync()
            refreshStorageDevicesSync()
            if (_downloadsCurrentPath.value.isBlank()) {
                _downloadsCurrentPath.value = downloadsRootPath
            }
            cachedSqlCategoryBreakdown = repository.getCategoryStorageBreakdownSuspend()
            hiddenRepository.reloadAndReconcile()
            favoriteRepository.reconcileAndMigrateLegacyFavorites()
            val audioFavPaths = favoriteRepository.getFavoritesSnapshot()
                .filter { it.category == FileCategory.AUDIO }
                .map { it.path }
                .toSet()
            if (audioFavPaths.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    musicController.mergeExternalFavoritePaths(audioFavPaths)
                }
            }
            refreshZipFilesList()
            refreshCacheSize()
        }
        registerMediaStoreObserver()
        seedInitialNotes()
        seedInitialSecuredVaultItems()

        viewModelScope.launch {
            authManager.currentUser.collect { user ->
                val changed = settingsRepository.setActiveAccountId(user?.id)
                if (changed) {
                    val accountSettings = settingsRepository.getSnapshot()
                    vaultManager.setBiometricsEnabled(accountSettings.biometricsEnabled)
                    vaultManager.setFingerprintEnabled(accountSettings.fingerprintEnabled)
                    vaultManager.setFaceEnabled(accountSettings.faceEnabled)
                    vaultManager.setAppLockEnabled(accountSettings.appLockEnabled)
                    vaultManager.setAuthMethod(accountSettings.appLockAuthMethod)
                    vaultManager.setAutoLockTimeoutMs(accountSettings.autoLockTimeoutMs)
                    val localizedApp = LocaleHelper.applyLocaleToContext(application, accountSettings.languageTag)
                    com.example.util.NotificationHelper.ensureChannels(localizedApp)
                    com.example.shortcuts.LinkUpShortcutManager.registerDynamicShortcuts(localizedApp)
                    com.example.widget.LinkUpWidgetTheme.refreshAllAppWidgets(application)
                    com.example.widget.TasksWidgetUpdater.refreshAllWidgetsAsync(application)
                    com.example.widget.BlockNoteWidgetUpdater.refreshAllWidgetsAsync(application)
                    com.example.widget.LinkUpHomeWidgetUpdater.refreshAllWidgetsAsync(application)
                    com.example.widget.MusicWidgetUpdater.updateAllWidgets(application, musicController.state.value)
                    com.example.music.MusicPlaybackService.refreshThemeIfActive(application)
                }
            }
        }

        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { loaded ->
                val effectiveTheme = if (loaded.themeMode == AppThemeMode.GOLDEN && !vaultManager.isVipActive()) {
                    AppThemeMode.BLACK
                } else {
                    loaded.themeMode
                }
                _themeMode.value = effectiveTheme
                _viewMode.value = loaded.viewMode
                _sortBy.value = loaded.sortBy
                _sortAscending.value = loaded.sortAscending
                _showHiddenFiles.value = loaded.showHiddenFiles

                if (loaded.incognitoBrowsing || !loaded.trackRecentFiles) {
                    _recentFiles.value = emptyList()
                }

                if (!initialSettingsApplied) {
                    initialSettingsApplied = true
                    _selectedTab.value = loaded.defaultHomeTab.coerceIn(0, 3)

                    val startPath = withContext(Dispatchers.IO) {
                        loaded.defaultOpenLocation.takeIf {
                            it.isNotBlank() && File(it).exists() && File(it).isDirectory && File(it).canRead()
                        } ?: repository.getRootPath()
                    }

                    loadDirectory(startPath)
                    galleryController.refresh(showIndicator = false)
                    videoController.refreshLibrary(showLoading = false)

                    if (loaded.autoScanOnStartup) {
                        triggerFullStorageScan(quiet = true)
                    }
                    if (loaded.backgroundScanEnabled) {
                        StorageScanWorker.schedulePeriodicScan(application)
                    } else {
                        StorageScanWorker.cancelPeriodicScan(application)
                    }
                }
            }
        }

        viewModelScope.launch {
            notificationRepository.seedInitialNotificationsIfNeeded()
            notificationsHistory.collect { entities ->
                _notifications.value = entities.map { it.toNotificationItem() }
            }
        }

        viewModelScope.launch {
            appSettings.collect { settings ->
                recentItemsTracker.setTrackingEnabled(!settings.incognitoBrowsing && settings.trackRecentFiles)
            }
        }
        recentItemsTracker.startMonitoring()

        viewModelScope.launch {
            recentFilesHistory.collect { entities ->
                val settings = appSettings.value
                if (!settings.incognitoBrowsing && settings.trackRecentFiles) {
                    _recentFiles.value = entities.map { it.toFileItem() }
                } else {
                    _recentFiles.value = emptyList()
                }
            }
        }

        @OptIn(FlowPreview::class)
        viewModelScope.launch {
            indexedFiles
                .debounce(260L)
                .distinctUntilChanged { old, new ->
                    old.size == new.size &&
                        old.firstOrNull()?.path == new.firstOrNull()?.path &&
                        old == new
                }
                .collect { files ->
                    if (files.isNotEmpty()) {
                        musicController.syncIndexedAudioFiles(files)
                        galleryController.syncIndexedFiles(files)
                        videoController.syncIndexedFiles(files)
                    }
                }
        }

        viewModelScope.launch {
            favoriteItems.drop(1).collect {
                galleryController.syncFavoriteFlagsFromStore()
                loadDirectory(_currentPath.value)
                refreshRecentFiles()
            }
        }

        viewModelScope.launch {
            musicController.state.collect { state ->
                _isPlayingAudio.value = state.isPlaying
                _activeAudioFile.value = state.currentTrack?.toFileItem()
            }
        }

        viewModelScope.launch {
            combine(appSettings, musicController.state) { settings, music ->
                settings to music
            }.collect { (settings, music) ->
                videoController.syncExternalSettings(
                    resumeVideoPlayback = settings.resumeVideoPlayback,
                    autoplayMobileData = settings.autoplayVideoMobileData,
                    showVideoHistory = settings.showVideoHistory,
                    playSimultaneouslyWithOtherApps = music.settings.playSimultaneouslyWithOtherApps
                )
            }
        }
    }

    private fun registerMediaStoreObserver() {
        val resolver = getApplication<Application>().contentResolver
        val uris = buildList {
            add(MediaStore.Files.getContentUri("external"))
            add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Downloads.EXTERNAL_CONTENT_URI)
            }
        }
        uris.forEach { uri ->
            try {
                resolver.registerContentObserver(uri, true, mediaStoreObserver)
            } catch (_: Exception) {
                // Safe ignore if collection unavailable
            }
        }
    }

    private fun scheduleDebouncedRescan() {
        mediaObserverDebounceJob?.cancel()
        mediaObserverDebounceJob = viewModelScope.launch {
            delay(800L)
            refreshDownloadsDirectory()
            triggerFullStorageScan(quiet = true, force = true)
        }
    }

    override fun onCleared() {
        super.onCleared()
        galleryController.release()
        videoController.release()
        try {
            getApplication<Application>().contentResolver.unregisterContentObserver(mediaStoreObserver)
        } catch (_: Exception) {}
    }

    private fun seedInitialSecuredVaultItems() {
        viewModelScope.launch {
            try {
                if (secureVaultRepository.count.first() == 0) {
                    secureVaultRepository.saveSecuredNote(
                        title = "Private Crypto Seed & Key Vault",
                        content = "Encrypted hardware keystore protected under AES-256-GCM.",
                        category = "CONFIDENTIAL"
                    )
                }
            } catch (_: Exception) {}
        }
    }

    private fun seedInitialNotes() {
        viewModelScope.launch {
            try {
                if (noteDao.getAllNotes().first().isEmpty()) {
                    noteDao.insertNote(
                        NoteItem(
                            title = "LinkUp Architecture",
                            content = "Real-time storage indexing, complete file management and encrypted vault.",
                            category = "NOTES",
                            isPinned = true
                        )
                    )
                }
            } catch (_: Exception) {}
        }
    }

    private fun localizedContext(): android.content.Context {
        return LocaleHelper.applyLocaleToContext(getApplication(), appSettings.value.languageTag)
    }

    fun selectTab(tabIndex: Int) {
        resetSearchState()
        _secondaryRouteStack.value = emptyList()
        _activeToolId.value = null
        _isLauncherShortcutSession.value = false
        _settingsSubPage.value = null
        _selectedTab.value = tabIndex
        if (tabIndex == 0) {
            refreshExploreStorageInsights()
        }
    }

    private var lastRouteOpenId: String? = null
    private var lastRouteOpenAtMs: Long = 0L

    fun openSecondaryRoute(
        routeId: String,
        replaceRoot: Boolean = false,
        isLauncherShortcut: Boolean = false
    ) {
        val rawRoute = routeId.trim()
        if (rawRoute.isBlank()) return
        val cleanedRoute = when (rawRoute) {
            "documents", "documents_reader", "pdf_reader" -> "quick_documents"
            else -> rawRoute
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (!replaceRoot && cleanedRoute == lastRouteOpenId && (now - lastRouteOpenAtMs) < 250L &&
            _activeToolId.value == cleanedRoute
        ) {
            return
        }
        lastRouteOpenId = cleanedRoute
        lastRouteOpenAtMs = now
        resetSearchState()
        val nextStack = if (replaceRoot) {
            listOf(cleanedRoute)
        } else {
            val current = _secondaryRouteStack.value
            if (current.lastOrNull() == cleanedRoute) {
                current
            } else {
                current.filterNot { it == cleanedRoute } + cleanedRoute
            }
        }
        _secondaryRouteStack.value = nextStack
        _activeToolId.value = nextStack.lastOrNull()
        _isLauncherShortcutSession.value = isLauncherShortcut
    }

    fun popSecondaryRoute(): Boolean {
        val current = _secondaryRouteStack.value
        if (current.isEmpty()) {
            _activeToolId.value = null
            _isLauncherShortcutSession.value = false
            return false
        }
        resetSearchState()
        val popped = current.last()
        val nextStack = current.dropLast(1)
        _secondaryRouteStack.value = nextStack
        _activeToolId.value = nextStack.lastOrNull()
        if (nextStack.isEmpty()) {
            _isLauncherShortcutSession.value = false
        }
        if (popped == "storage_analyzer" && "storage_analyzer" !in nextStack) {
            closeStorageAnalyzer()
        }
        if ((popped == "quick_documents" || popped == "documents" || popped == "documents_reader" || popped == "pdf_reader") &&
            "quick_documents" !in nextStack && "documents" !in nextStack &&
            "documents_reader" !in nextStack && "pdf_reader" !in nextStack
        ) {
            closeDocumentReader()
        }
        if (popped == "text_editor" && "text_editor" !in nextStack) {
            closeTextEditor()
        }
        return true
    }

    fun clearSecondaryRoutes() {
        val current = _secondaryRouteStack.value
        if (current.isNotEmpty()) {
            resetSearchState()
        }
        if ("storage_analyzer" in current) {
            closeStorageAnalyzer()
        }
        if (current.any { it == "quick_documents" || it == "documents" || it == "documents_reader" || it == "pdf_reader" }) {
            closeDocumentReader()
        }
        _secondaryRouteStack.value = emptyList()
        _activeToolId.value = null
        _isLauncherShortcutSession.value = false
    }

    fun openSettingsSubPage(subPage: com.example.ui.screens.settings.SettingsSubPage?) {
        resetSearchState()
        _settingsSubPage.value = subPage
    }

    fun navigateToSettingsSubPage(subPage: com.example.ui.screens.settings.SettingsSubPage) {
        clearSecondaryRoutes()
        resetSearchState()
        _selectedTab.value = 4
        _settingsSubPage.value = subPage
    }

    fun refreshExploreStorageInsights() {
        viewModelScope.launch(Dispatchers.IO) {
            _isInsightsRefreshing.value = true
            try {
                refreshPermissionStatusSync()
                refreshStorageDevicesSync()
                val now = System.currentTimeMillis()
                cloudAccounts.value.forEach { acc ->
                    if (acc.status == com.example.data.cloud.CloudConnectionStatus.CONNECTED &&
                        (now - acc.lastSyncedAtMs) > 60_000L
                    ) {
                        runCatching { cloudController.repository.refreshAccountConnection(acc.id) }
                    }
                }
                _insightsLastUpdatedMs.value = System.currentTimeMillis()
            } finally {
                _isInsightsRefreshing.value = false
            }
        }
    }

    fun enforceGoldenThemeEntitlement() {
        if (_themeMode.value == AppThemeMode.GOLDEN && !vaultManager.isVipActive()) {
            _themeMode.value = AppThemeMode.BLACK
            viewModelScope.launch {
                settingsRepository.setThemeMode(AppThemeMode.BLACK)
            }
            showSnackbar(localizedContext().getString(R.string.theme_golden_vip_expired))
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        if (mode == AppThemeMode.GOLDEN && !vaultManager.isVipActive()) {
            showSnackbar(localizedContext().getString(R.string.theme_golden_vip_only))
            return
        }
        _themeMode.value = mode
        viewModelScope.launch {
            settingsRepository.setThemeMode(mode)
        }
    }

    fun toggleTheme() {
        val nextMode = when (_themeMode.value) {
            AppThemeMode.LIGHT -> AppThemeMode.BLACK
            AppThemeMode.BLACK -> AppThemeMode.LIGHT
            AppThemeMode.GOLDEN -> AppThemeMode.LIGHT
            AppThemeMode.SYSTEM -> AppThemeMode.LIGHT
        }
        setThemeMode(nextMode)
        showSnackbar(
            when (nextMode) {
                AppThemeMode.BLACK -> "Dark theme activated"
                AppThemeMode.LIGHT -> "Light theme activated"
                AppThemeMode.GOLDEN -> "Golden Theme activated"
                AppThemeMode.SYSTEM -> "System theme activated"
            }
        )
    }

    private fun refreshPermissionStatusSync() {
        val app = getApplication<Application>()
        _permissionStatus.value = StoragePermissionHelper.getPermissionStatus(app)
        _linkupStorageStatus.value = LinkupStorageManager.ensureLinkupStructure(app)
        _permissionAudit.value = settingsRepository.auditDevicePermissions()
    }

    private fun refreshStorageDevicesSync() {
        _storageDevices.value = repository.getStorageDevices()
    }

    fun refreshPermissionStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshPermissionStatusSync()
        }
    }

    fun refreshPermissionAudit() {
        viewModelScope.launch(Dispatchers.IO) {
            _permissionAudit.value = settingsRepository.auditDevicePermissions()
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _cacheSizeBytes.value = settingsRepository.calculateCacheSizeBytes()
        }
    }

    fun refreshStorageDevices() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshStorageDevicesSync()
        }
    }

    fun recordRecentAccess(
        fileItem: FileItem,
        actionType: String = com.example.data.local.RecentFileEntity.ACTION_OPENED
    ) {
        // Opening/viewing files is intentionally NOT tracked in Recent Items history.
        if (actionType == com.example.data.local.RecentFileEntity.ACTION_OPENED) return
        if (fileItem.path.isBlank()) return
        val settings = appSettings.value
        if (settings.incognitoBrowsing || !settings.trackRecentFiles) return
        if (hiddenRepository.isPathHidden(fileItem.path)) return
        viewModelScope.launch(Dispatchers.IO) {
            recentFilesRepository.recordAccess(fileItem, actionType = actionType)
        }
    }

    fun deleteRecentHistoryEntries(normalizedPaths: List<String>) {
        if (normalizedPaths.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            recentFilesRepository.deleteHistoryEntries(normalizedPaths)
        }
    }

    fun clearRecentHistory() {
        viewModelScope.launch {
            recentFilesRepository.clearAll()
            _recentFiles.value = emptyList()
            showSnackbar(localizedContext().getString(R.string.vm_recent_cleared))
        }
    }

    fun refreshRecentFiles() {
        val settings = appSettings.value
        if (settings.incognitoBrowsing || !settings.trackRecentFiles) {
            _recentFiles.value = emptyList()
            return
        }
        recentItemsTracker.onAppForegrounded()
        viewModelScope.launch(Dispatchers.IO) {
            val entities = recentFilesRepository.getRecentFilesSnapshot()
                .filter { (_showHiddenFiles.value || !it.isHidden) && !hiddenRepository.isPathHidden(it.path) }
            _recentFiles.value = entities.map { it.toFileItem() }
        }
    }

    fun refreshStorage(force: Boolean = false) {
        val now = System.currentTimeMillis()
        val withinCooldown = !force && lastRefreshStorageAtMs > 0L && (now - lastRefreshStorageAtMs) < 15_000L
        lastRefreshStorageAtMs = now

        refreshPermissionStatus()
        refreshStorageDevices()
        loadDirectory(_currentPath.value)
        refreshDownloadsDirectory()
        if (withinCooldown) {
            return
        }
        refreshCacheSize()
        viewModelScope.launch(Dispatchers.IO) {
            favoriteRepository.reconcileAndMigrateLegacyFavorites()
        }
        galleryController.refresh(showIndicator = false)
        videoController.refreshLibrary(showLoading = false)
        musicController.refreshLibrary(showLoading = false)
        if (appSettings.value.autoScanOnStartup) {
            triggerFullStorageScan(quiet = true)
        }
    }

    fun onPermissionsUpdated() {
        LinkupStorageManager.invalidateCache()
        lastRefreshStorageAtMs = System.currentTimeMillis()
        refreshPermissionStatus()
        refreshStorageDevices()
        refreshCacheSize()
        loadDirectory(_currentPath.value)
        refreshDownloadsDirectory()
        viewModelScope.launch(Dispatchers.IO) {
            favoriteRepository.reconcileAndMigrateLegacyFavorites()
        }
        galleryController.refresh(showIndicator = false)
        videoController.refreshLibrary(showLoading = false)
        musicController.refreshLibrary(showLoading = false)
        recentItemsTracker.onAppForegrounded()
        triggerFullStorageScan(quiet = true, force = true)
    }

    fun manualRescan() {
        LinkupStorageManager.invalidateCache()
        lastRefreshStorageAtMs = System.currentTimeMillis()
        refreshPermissionStatus()
        refreshStorageDevices()
        refreshCacheSize()
        refreshDownloadsDirectory()
        galleryController.refresh(showIndicator = true)
        videoController.refreshLibrary(showLoading = true)
        musicController.refreshLibrary(showLoading = true)
        triggerFullStorageScan(quiet = false, force = true)
        StorageScanWorker.enqueueImmediateScan(getApplication())
    }

    fun triggerFullStorageScan(quiet: Boolean = false, force: Boolean = false) {
        if (!force && activeScanJob?.isActive == true) return
        if (force) {
            activeScanJob?.cancel()
        }
        activeScanJob = viewModelScope.launch {
            _scanState.value = _scanState.value.copy(
                isScanning = true,
                progressFraction = 0.05f,
                statusMessage = localizedContext().getString(R.string.vm_scanning_storage),
                errorMessage = null
            )
            try {
                val result = repository.scanAndIndexAll(force = force) { progress ->
                    _scanState.value = progress
                }
                _storageDevices.value = result.devices
                _scanState.value = result.scanState
                loadDirectory(_currentPath.value)
                refreshZipFilesList()
                refreshCacheSize()

                val primary = result.devices.firstOrNull { it.source == StorageSource.LOCAL }
                if (!lowStorageNotifiedThisSession && primary != null && primary.totalBytes > 0L) {
                    val freePercent = (primary.freeBytes.toDouble() / primary.totalBytes.toDouble()) * 100.0
                    if (freePercent < 10.0) {
                        lowStorageNotifiedThisSession = true
                        postAppNotification(
                            category = "STORAGE",
                            title = "Low Storage Warning",
                            message = "Only ${StorageDevice.formatBytes(primary.freeBytes)} (${freePercent.toInt()}%) free on internal storage."
                        )
                    }
                }

                if (!quiet) {
                    showSnackbar(
                        localizedContext().getString(
                            R.string.vm_indexed_summary_fmt,
                            result.dashboardStats.totalFilesCount,
                            result.dashboardStats.totalFoldersCount
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                _scanState.value = _scanState.value.copy(
                    isScanning = false,
                    statusMessage = localizedContext().getString(R.string.downloads_perm_desc),
                    errorMessage = e.message
                )
            } catch (e: Exception) {
                _scanState.value = _scanState.value.copy(
                    isScanning = false,
                    statusMessage = localizedContext().getString(R.string.vm_scan_interrupted),
                    errorMessage = e.message
                )
            }
        }
    }

    fun toggleShowHiddenFiles(enabled: Boolean? = null) {
        val next = enabled ?: !_showHiddenFiles.value
        _showHiddenFiles.value = next
        repository.setShowHiddenFilesEnabled(next)
        viewModelScope.launch {
            settingsRepository.setShowHiddenFiles(next)
        }
        loadDirectory(_currentPath.value)
        refreshDownloadsDirectory()
        refreshRecentFiles()
        showSnackbar(
            localizedContext().getString(
                if (next) R.string.vm_showing_hidden else R.string.vm_hiding_hidden
            )
        )
    }

    fun getHiddenFiles(): List<FileItem> {
        return indexedFiles.value.filter { it.isHidden }
    }

    fun getFileUri(fileItem: FileItem): android.net.Uri? {
        return repository.getFileUri(fileItem)
    }

    fun getCategoryFiles(category: FileCategory): List<FileItem> {
        val pool = indexedFiles.value
        val sourceList = pool.ifEmpty { repository.getFilesByCategory(category) }
        val filtered = when (category) {
            FileCategory.ALL -> sourceList
            FileCategory.DOWNLOADS -> sourceList.filter {
                !it.isDirectory &&
                    (it.category == FileCategory.DOWNLOADS ||
                        com.example.data.local.StorageScannerEngine.isInDownloadsFolder(it.path))
            }
            FileCategory.DOCUMENTS -> sourceList.filter {
                !it.isDirectory && (it.category == FileCategory.DOCUMENTS || it.category == FileCategory.PDF)
            }
            else -> sourceList.filter { !it.isDirectory && it.category == category }
        }
        return filtered
            .filter { (_showHiddenFiles.value || !it.isHidden) && !hiddenRepository.isPathHidden(it.path) }
            .sortedByDescending { it.modifiedTime }
    }

    fun getDownloadFiles(): List<FileItem> {
        return getCategoryFiles(FileCategory.DOWNLOADS)
    }

    fun loadDownloadsDirectory(path: String = _downloadsCurrentPath.value) {
        val targetPath = path.ifBlank { downloadsRootPath }
        val normalizedRoot = StorageScannerEngine.safeCanonicalPath(File(downloadsRootPath))
        val targetCanonical = StorageScannerEngine.safeCanonicalPath(File(targetPath))
        val safePath = if (targetCanonical == normalizedRoot || targetCanonical.startsWith("$normalizedRoot/")) {
            targetPath
        } else {
            downloadsRootPath
        }
        _downloadsCurrentPath.value = safePath
        downloadsLoadJob?.cancel()
        downloadsLoadJob = viewModelScope.launch {
            val loaded = repository.loadRealDownloadsFeed(
                targetPath = safePath,
                rootPath = downloadsRootPath,
                includeHidden = _showHiddenFiles.value
            )
            _downloadsItems.value = loaded
        }
    }

    fun navigateUpDownloads(): Boolean {
        val curCanonical = StorageScannerEngine.safeCanonicalPath(File(_downloadsCurrentPath.value))
        val rootCanonical = StorageScannerEngine.safeCanonicalPath(File(downloadsRootPath))
        if (curCanonical == rootCanonical) return false
        val parent = File(_downloadsCurrentPath.value).parentFile ?: return false
        val parentCanonical = StorageScannerEngine.safeCanonicalPath(parent)
        val next = if (parentCanonical == rootCanonical || parentCanonical.startsWith("$rootCanonical/")) {
            parent.absolutePath
        } else {
            downloadsRootPath
        }
        loadDownloadsDirectory(next)
        return true
    }

    fun refreshDownloadsDirectory() {
        loadDownloadsDirectory(_downloadsCurrentPath.value)
    }

    fun hasStoragePermission(): Boolean {
        return StoragePermissionHelper.hasStoragePermission(getApplication())
    }

    fun setSource(source: StorageSource) {
        _currentSource.value = source
        _selectedCategory.value = FileCategory.ALL
        when (source) {
            StorageSource.LOCAL -> {
                val root = _storageDevices.value.firstOrNull { it.source == StorageSource.LOCAL }?.mountPath
                    ?: repository.getRootPath()
                loadDirectory(root)
            }
            StorageSource.SD_CARD -> {
                val sd = _storageDevices.value.firstOrNull { it.source == StorageSource.SD_CARD }
                if (sd != null && sd.mountPath.isNotBlank()) {
                    loadDirectory(sd.mountPath)
                } else {
                    _currentPath.value = "/SD Card (Not Mounted)"
                    _filesInCurrentDir.value = emptyList()
                    showSnackbar(localizedContext().getString(R.string.vm_no_sd_card))
                }
            }
            StorageSource.USB -> {
                val usb = _storageDevices.value.firstOrNull { it.source == StorageSource.USB }
                if (usb != null && usb.mountPath.isNotBlank()) {
                    loadDirectory(usb.mountPath)
                } else {
                    _currentPath.value = "/USB OTG (Not Connected)"
                    _filesInCurrentDir.value = emptyList()
                    showSnackbar(localizedContext().getString(R.string.vm_no_usb_otg))
                }
            }
            StorageSource.GOOGLE_DRIVE -> {
                val gd = externalAccounts.value.firstOrNull { it.provider.contains("Google", ignoreCase = true) }
                _currentPath.value = "/Google Drive"
                _filesInCurrentDir.value = gd?.files ?: emptyList()
            }
            StorageSource.ADD_STORAGE -> {
                showSnackbar(localizedContext().getString(R.string.vm_open_cloud_quick_access))
            }
        }
    }

    private var loadDirectoryJob: Job? = null

    fun openByPath(fileItem: FileItem) {
        if (fileItem.path.isBlank()) return
        if (fileItem.source == StorageSource.GOOGLE_DRIVE) {
            _currentSource.value = StorageSource.GOOGLE_DRIVE
            _selectedCategory.value = FileCategory.ALL
            _highlightedFilePath.value = fileItem.path
            _selectedTab.value = 1
            val gd = cloudAccounts.value.firstOrNull {
                it.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE
            }
            if (gd != null) {
                cloudController.openAccountFolder(gd)
            }
            return
        }

        val normalizedTarget = StorageScannerEngine.normalizePathKey(fileItem.path)
        val matchedDevice = _storageDevices.value
            .filter { it.mountPath.isNotBlank() && it.source != StorageSource.ADD_STORAGE }
            .sortedByDescending { it.mountPath.length }
            .firstOrNull { dev ->
                val devNorm = StorageScannerEngine.normalizePathKey(dev.mountPath)
                normalizedTarget == devNorm || normalizedTarget.startsWith("$devNorm/")
            }
        val resolvedSource = matchedDevice?.source ?: when (fileItem.source) {
            StorageSource.ADD_STORAGE -> StorageSource.LOCAL
            else -> fileItem.source
        }

        val parentDir = fileItem.parentDirectory
            .ifBlank { File(fileItem.path).parent.orEmpty() }
            .ifBlank { matchedDevice?.mountPath ?: repository.getRootPath() }

        if (fileItem.isHidden && !_showHiddenFiles.value) {
            _showHiddenFiles.value = true
        }
        initialSettingsApplied = true
        _currentSource.value = resolvedSource
        _selectedCategory.value = FileCategory.ALL
        _selectedFiles.value = emptySet()
        _highlightedFilePath.value = fileItem.path
        _selectedTab.value = 1
        loadDirectory(parentDir)
    }

    fun clearHighlightedFilePath() {
        _highlightedFilePath.value = null
    }

    fun loadDirectory(path: String) {
        if (path.isBlank() || path.startsWith("/SD Card (Not") || path.startsWith("/USB OTG (Not")) return
        _currentPath.value = path
        _selectedFiles.value = emptySet()
        loadDirectoryJob?.cancel()
        loadDirectoryJob = viewModelScope.launch {
            val list = try {
                repository.listFiles(path, includeHidden = _showHiddenFiles.value)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                showSnackbar("Unable to open folder: ${e.message ?: "Access unavailable"}")
                emptyList()
            }
            if (_currentPath.value == path) {
                _filesInCurrentDir.value = list
            }
        }
    }

    fun navigateUp(): Boolean {
        return try {
            val current = File(_currentPath.value)
            val deviceRoots = _storageDevices.value.map { it.mountPath.trimEnd('/') }.toSet()
            val currentNorm = current.absolutePath.trimEnd('/')
            if (currentNorm in deviceRoots || currentNorm == repository.getRootPath().trimEnd('/')) {
                return false
            }
            val parent = current.parentFile ?: return false
            if (!parent.canRead()) return false
            loadDirectory(parent.absolutePath)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun setViewMode(mode: ViewMode) {
        _viewMode.value = mode
        viewModelScope.launch {
            settingsRepository.setViewMode(mode)
        }
    }

    fun setSortBy(sortBy: FileSortBy) {
        val nextAsc = if (_sortBy.value == sortBy) !_sortAscending.value else true
        _sortBy.value = sortBy
        _sortAscending.value = nextAsc
        viewModelScope.launch {
            settingsRepository.setSort(sortBy, nextAsc)
        }
    }

    fun setSortOrder(ascending: Boolean) {
        _sortAscending.value = ascending
        viewModelScope.launch {
            settingsRepository.setSort(_sortBy.value, ascending)
        }
    }

    fun setSort(sortBy: FileSortBy, ascending: Boolean) {
        _sortBy.value = sortBy
        _sortAscending.value = ascending
        viewModelScope.launch {
            settingsRepository.setSort(sortBy, ascending)
        }
    }

    fun setFilterCategory(category: FileCategory) {
        _selectedCategory.value = category
    }

    fun toggleFileSelection(id: String) {
        val current = _selectedFiles.value.toMutableSet()
        if (current.contains(id)) current.remove(id) else current.add(id)
        _selectedFiles.value = current
    }

    fun selectAll() {
        val activeList = if (_selectedCategory.value == FileCategory.ALL) {
            _filesInCurrentDir.value
        } else {
            getCategoryFiles(_selectedCategory.value)
        }
        _selectedFiles.value = activeList.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedFiles.value = emptySet()
    }

    fun toggleFavorite(item: FileItem) {
        viewModelScope.launch {
            val nowFav = favoriteRepository.toggleFavorite(item)
            if (item.category == FileCategory.AUDIO) {
                musicController.setFavorite(item.path, nowFav)
            }
            galleryController.syncFavoriteFlagsFromStore()
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            showSnackbar(
                localizedContext().getString(
                    if (nowFav) R.string.vm_added_favorites else R.string.vm_removed_favorites
                )
            )
        }
    }

    fun toggleFavoriteVideo(video: com.example.data.video.VideoItem) {
        toggleFavorite(video.toFileItem())
    }

    fun moveVideoToTrash(video: com.example.data.video.VideoItem) {
        if (videoController.playbackState.value.currentVideo?.normalizedPath == video.normalizedPath) {
            if (videoController.hasNextVideoInQueue()) {
                videoController.skipToNextInQueue()
            } else {
                videoController.exitPlayerWithoutBackground()
            }
        }
        moveToTrash(video.toFileItem())
    }

    fun removeFavoriteItem(item: FavoriteItem) {
        viewModelScope.launch {
            favoriteRepository.removeFavorite(item)
            if (item.category == FileCategory.AUDIO) {
                musicController.setFavorite(item.path, false)
            }
            galleryController.syncFavoriteFlagsFromStore()
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            showSnackbar("Removed ${item.name} from Favorites")
        }
    }

    fun removeSelectedFavoriteItems(items: List<FavoriteItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val count = favoriteRepository.removeFavoritesBatch(items)
            items.filter { it.category == FileCategory.AUDIO }.forEach {
                musicController.setFavorite(it.path, false)
            }
            galleryController.syncFavoriteFlagsFromStore()
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            showSnackbar("Removed $count item(s) from Favorites")
        }
    }

    fun deleteGalleryImages(images: List<GalleryImage>) {
        if (images.isEmpty()) return
        moveFilesToTrash(images.map { it.toFileItem() })
    }

    fun createFolder(folderName: String) {
        if (folderName.isBlank()) return
        viewModelScope.launch {
            val trimmed = folderName.trim()
            val success = repository.createFolder(_currentPath.value, trimmed)
            if (success) {
                val createdDir = File(_currentPath.value, trimmed)
                if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                    recentFilesRepository.recordCreatedFolder(createdDir)
                }
                loadDirectory(_currentPath.value)
                showSnackbar(localizedContext().getString(R.string.vm_folder_created))
            } else {
                showSnackbar(localizedContext().getString(R.string.vm_folder_create_failed))
            }
        }
    }

    fun createNewTextFile(name: String, content: String) {
        val finalName = if (name.contains('.')) name else "$name.txt"
        viewModelScope.launch {
            val success = repository.createFile(_currentPath.value, finalName, content)
            if (success) {
                val createdFile = File(_currentPath.value, finalName)
                if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                    recentFilesRepository.recordLocalFile(
                        createdFile,
                        actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED
                    )
                }
                loadDirectory(_currentPath.value)
                refreshRecentFiles()
                showSnackbar(localizedContext().getString(R.string.vm_saved_name_fmt, finalName))
            } else {
                showSnackbar(localizedContext().getString(R.string.vm_file_create_failed))
            }
        }
    }

    fun renameFile(item: FileItem, newName: String) {
        if (newName.isBlank() || newName == item.name) return
        viewModelScope.launch {
            val destFile = repository.renameFileReturningDest(item.path, newName.trim())
            if (destFile != null) {
                favoriteRepository.onItemRenamedOrMoved(item.path, destFile)
                val updatedItem = repository.mapToFileItem(destFile)
                recentFilesRepository.onRenamedOrMoved(item.path, updatedItem)
                galleryController.notifyFileMovedOrRenamed(item.path, destFile.absolutePath)
                videoController.notifyFileRenamedOrMoved(item.path, destFile.absolutePath)
                musicController.notifyFileRenamedOrMoved(item.path, destFile.absolutePath)
                loadDirectory(_currentPath.value)
                refreshDownloadsDirectory()
                refreshRecentFiles()
                showSnackbar(localizedContext().getString(R.string.vm_renamed_to_fmt, destFile.name))
            } else {
                showSnackbar(localizedContext().getString(R.string.vm_rename_failed))
            }
        }
    }

    fun deleteFile(item: FileItem) {
        moveToTrash(item)
    }

    fun deleteSelectedFiles() {
        moveSelectedToTrash()
    }

    fun moveSelectedToTrash() {
        val targetIds = _selectedFiles.value.toSet()
        val itemMap = (filesInCurrentDir.value + indexedFiles.value).associateBy { it.id }
        val selectedItems = targetIds.mapNotNull { id ->
            itemMap[id] ?: filesInCurrentDir.value.find { it.path == id } ?: indexedFiles.value.find { it.path == id }
        }
        clearSelection()
        moveFilesToTrash(selectedItems)
    }

    fun moveFilesToTrash(items: List<FileItem>) {
        if (items.isEmpty()) return
        // Deduplicate & skip descendants when an ancestor folder is already included
        val sortedByDepth = items.distinctBy { it.path }
            .sortedBy { it.path.trimEnd('/').count { c -> c == '/' } }
        val effectiveItems = mutableListOf<FileItem>()
        val includedDirs = mutableListOf<String>()
        for (item in sortedByDepth) {
            val cleanPath = item.path.trimEnd('/')
            if (includedDirs.any { dirPath -> cleanPath == dirPath || cleanPath.startsWith("$dirPath/") }) {
                continue
            }
            effectiveItems.add(item)
            if (item.isDirectory) {
                includedDirs.add(cleanPath)
            }
        }

        viewModelScope.launch {
            var movedCount = 0
            var alreadyInTrashCount = 0
            val errors = mutableListOf<String>()
            val newConfirmations = mutableListOf<TrashPendingConfirmation>()

            for (item in effectiveItems) {
                when (val res = trashRepository.moveToTrash(item)) {
                    is TrashMoveResult.Moved -> {
                        movedCount++
                        recentFilesRepository.onDeleted(item.path)
                        musicController.notifyFileDeleted(item.path)
                    }
                    is TrashMoveResult.AlreadyInTrash -> alreadyInTrashCount++
                    is TrashMoveResult.RequiresUserConfirmation -> {
                        newConfirmations.add(
                            TrashPendingConfirmation(
                                stagedEntryId = res.stagedEntryId,
                                itemName = res.itemName,
                                intentSender = res.intentSender
                            )
                        )
                    }
                    is TrashMoveResult.Error -> errors.add(res.message)
                }
            }

            if (newConfirmations.isNotEmpty()) {
                newConfirmations.forEach { pendingMediaConfirmQueue.addLast(it) }
                if (_pendingTrashMediaConfirm.value == null) {
                    _pendingTrashMediaConfirm.value = pendingMediaConfirmQueue.removeFirstOrNull()
                }
            }

            loadDirectory(_currentPath.value)
            refreshDownloadsDirectory()
            refreshRecentFiles()
            if (movedCount > 0) {
                galleryController.refresh(showIndicator = false)
                videoController.refreshLibrary(showLoading = false)
            }

            when {
                movedCount > 0 && errors.isEmpty() -> {
                    val msg = if (movedCount == 1 && effectiveItems.size == 1) {
                        "Moved ${effectiveItems.first().name} to Trash"
                    } else {
                        "Moved $movedCount item(s) to Trash"
                    }
                    showSnackbar(msg)
                }
                movedCount > 0 && errors.isNotEmpty() -> {
                    showSnackbar("Moved $movedCount item(s) to Trash. ${errors.first()}")
                }
                alreadyInTrashCount > 0 && errors.isEmpty() -> {
                    showSnackbar("Item is already in Trash")
                }
                errors.isNotEmpty() -> {
                    showSnackbar(errors.first())
                }
            }
        }
    }

    fun copyFileToClipboard(item: FileItem) {
        _clipboardFiles.value = listOf(item)
        isCutOperation = false
        showSnackbar("Copied ${item.name} — navigate to target folder & tap Paste")
    }

    fun cutFileToClipboard(item: FileItem) {
        _clipboardFiles.value = listOf(item)
        isCutOperation = true
        showSnackbar("Cut ${item.name} — navigate to target folder & tap Paste")
    }

    fun copySelected() {
        val pool = filesInCurrentDir.value + indexedFiles.value
        val selected = pool.filter { _selectedFiles.value.contains(it.id) }.distinctBy { it.path }
        _clipboardFiles.value = selected
        isCutOperation = false
        clearSelection()
        showSnackbar("${selected.size} items copied to clipboard")
    }

    fun cutSelected() {
        val pool = filesInCurrentDir.value + indexedFiles.value
        val selected = pool.filter { _selectedFiles.value.contains(it.id) }.distinctBy { it.path }
        _clipboardFiles.value = selected
        isCutOperation = true
        clearSelection()
        showSnackbar("${selected.size} items ready to move")
    }

    fun pasteClipboard() {
        val items = _clipboardFiles.value
        if (items.isEmpty()) return
        val destPath = _currentPath.value
        viewModelScope.launch {
            var successCount = 0
            for (item in items) {
                if (isCutOperation) {
                    val destFile = repository.moveFileReturningDest(item.path, destPath, item.contentUriString)
                    if (destFile != null) {
                        favoriteRepository.onItemRenamedOrMoved(item.path, destFile)
                        recentFilesRepository.onRenamedOrMoved(item.path, repository.mapToFileItem(destFile))
                        galleryController.notifyFileMovedOrRenamed(item.path, destFile.absolutePath)
                        videoController.notifyFileRenamedOrMoved(item.path, destFile.absolutePath)
                        musicController.notifyFileRenamedOrMoved(item.path, destFile.absolutePath)
                        successCount++
                    }
                } else {
                    if (repository.copyFile(item.path, destPath, item.contentUriString)) {
                        val destFile = File(destPath, item.name)
                        if (destFile.exists()) {
                            repository.registerOutputFile(destFile)
                        }
                        successCount++
                    }
                }
            }
            if (isCutOperation) {
                _clipboardFiles.value = emptyList()
            }
            loadDirectory(destPath)
            refreshDownloadsDirectory()
            galleryController.refresh(showIndicator = false)
            videoController.refreshLibrary(showLoading = false)
            refreshRecentFiles()
            showSnackbar(
                if (isCutOperation) "Moved $successCount items" else "Pasted $successCount items"
            )
        }
    }

    fun compressSelected() {
        val pool = filesInCurrentDir.value + indexedFiles.value
        val items = pool.filter { _selectedFiles.value.contains(it.id) }.distinctBy { it.path }
        if (items.isEmpty()) return
        viewModelScope.launch {
            val zipName = "Archive_${System.currentTimeMillis() % 10000}.zip"
            val outPath = File(_currentPath.value, zipName).absolutePath
            val success = repository.compressFiles(items, outPath)
            clearSelection()
            loadDirectory(_currentPath.value)
            showSnackbar(
                if (success) localizedContext().getString(R.string.vm_created_zip_fmt, zipName)
                else localizedContext().getString(R.string.vm_compression_failed)
            )
        }
    }

    fun extractArchive(fileItem: FileItem) {
        viewModelScope.launch {
            val parent = File(fileItem.path).parentFile ?: File(_currentPath.value)
            val targetDir = File(parent, fileItem.name.substringBeforeLast(".")).absolutePath
            val success = repository.extractZip(fileItem.path, targetDir)
            if (success) triggerFullStorageScan(quiet = true)
            loadDirectory(_currentPath.value)
            showSnackbar(
                localizedContext().getString(
                    if (success) R.string.vm_extracted_ok else R.string.vm_extraction_failed
                )
            )
        }
    }

    fun copyFile(fileItem: FileItem, targetDirName: String) {
        viewModelScope.launch {
            val targetDir = if (targetDirName.startsWith("/")) {
                File(targetDirName)
            } else {
                File(repository.getRootPath(), targetDirName)
            }
            if (!targetDir.exists()) targetDir.mkdirs()
            val ok = repository.copyFile(fileItem.path, targetDir.absolutePath, fileItem.contentUriString)
            if (ok) {
                val destFile = File(targetDir, fileItem.name)
                if (destFile.exists()) {
                    repository.registerOutputFile(destFile)
                }
                galleryController.refresh(showIndicator = false)
                videoController.refreshLibrary(showLoading = false)
                refreshDownloadsDirectory()
            }
            loadDirectory(_currentPath.value)
            showSnackbar(
                if (ok) localizedContext().getString(R.string.vm_copied_to_fmt, fileItem.name, targetDir.name)
                else localizedContext().getString(R.string.vm_copy_failed)
            )
        }
    }

    fun moveFile(fileItem: FileItem, targetDirName: String) {
        viewModelScope.launch {
            val targetDir = if (targetDirName.startsWith("/")) {
                File(targetDirName)
            } else {
                File(repository.getRootPath(), targetDirName)
            }
            if (!targetDir.exists()) targetDir.mkdirs()
            val srcParent = File(fileItem.path).parentFile
            if (srcParent != null &&
                com.example.data.local.StorageScannerEngine.safeCanonicalPath(srcParent) ==
                com.example.data.local.StorageScannerEngine.safeCanonicalPath(targetDir)
            ) {
                showSnackbar("${fileItem.name} is already in ${targetDir.name}")
                return@launch
            }
            val destFile = repository.moveFileReturningDest(fileItem.path, targetDir.absolutePath, fileItem.contentUriString)
            if (destFile != null) {
                favoriteRepository.onItemRenamedOrMoved(fileItem.path, destFile)
                recentFilesRepository.onRenamedOrMoved(fileItem.path, repository.mapToFileItem(destFile))
                galleryController.notifyFileMovedOrRenamed(fileItem.path, destFile.absolutePath)
                videoController.notifyFileRenamedOrMoved(fileItem.path, destFile.absolutePath)
                musicController.notifyFileRenamedOrMoved(fileItem.path, destFile.absolutePath)
            }
            loadDirectory(_currentPath.value)
            refreshDownloadsDirectory()
            refreshRecentFiles()
            showSnackbar(
                if (destFile != null) localizedContext().getString(R.string.vm_moved_to_fmt, fileItem.name, targetDir.name)
                else localizedContext().getString(R.string.vm_move_failed)
            )
        }
    }

    fun refreshDocumentsIfNeeded() {
        refreshPermissionStatus()
        if (indexedFiles.value.none { com.example.data.model.DocumentClassifier.isDocument(it) }) {
            triggerFullStorageScan(quiet = true)
        }
    }

    fun getQuickDestinationFolders(): List<File> {
        val root = File(repository.getRootPath())
        val docs = File(root, android.os.Environment.DIRECTORY_DOCUMENTS).apply {
            if (!exists()) mkdirs()
        }
        val downloads = File(root, android.os.Environment.DIRECTORY_DOWNLOADS).apply {
            if (!exists()) mkdirs()
        }
        return listOf(root, docs, downloads)
            .distinctBy { com.example.data.local.StorageScannerEngine.safeCanonicalPath(it) }
            .filter { it.exists() && it.isDirectory }
    }

    suspend fun listSubdirectories(directoryPath: String): List<File> = withContext(Dispatchers.IO) {
        val dir = File(directoryPath)
        if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return@withContext emptyList()
        dir.listFiles()
            ?.filter {
                it.isDirectory &&
                    it.name != ".linkup_trash" &&
                    it.name != ".linkup_hidden" &&
                    (_showHiddenFiles.value || !it.name.startsWith(".")) &&
                    !hiddenRepository.isPathHidden(it.absolutePath)
            }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    }

    suspend fun createFolderForPicker(parentPath: String, folderName: String): File? = withContext(Dispatchers.IO) {
        val trimmed = folderName.trim()
        if (trimmed.isEmpty() || trimmed.contains('/')) return@withContext null
        val created = repository.createFolder(parentPath, trimmed)
        if (created) {
            val dir = File(parentPath, trimmed)
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordCreatedFolder(dir)
            }
            dir
        } else {
            null
        }
    }

    fun moveToVault(fileItem: FileItem) {
        viewModelScope.launch {
            val file = File(fileItem.path)
            if (file.exists()) {
                secureVaultRepository.saveSecuredFile(file, category = "CONFIDENTIAL_FILE", deleteOriginal = false)
                vaultManager.moveToVault(file)
                loadDirectory(_currentPath.value)
                showSnackbar("${fileItem.name} encrypted with AES-256 & secured in Room Vault")
            } else {
                secureVaultRepository.saveSecuredNote(
                    title = fileItem.name,
                    content = "Encrypted metadata payload for ${fileItem.name} (${fileItem.formattedSize}) at ${fileItem.path}",
                    category = "SECURED_FILE"
                )
                showSnackbar("${fileItem.name} secured in encrypted Room Vault")
            }
        }
    }

    fun saveSecuredNote(title: String, content: String, category: String = "SECRET_NOTE") {
        viewModelScope.launch {
            secureVaultRepository.saveSecuredNote(
                title = title,
                content = content,
                folderName = "Personal",
                category = category
            )
            showSnackbar("Encrypted note \"$title\" saved to Vault")
        }
    }

    suspend fun encryptFileToVaultOp(fileItem: FileItem): com.example.data.processing.ToolResult<SecureVaultItem> =
        withContext(Dispatchers.IO) {
            val file = File(fileItem.path)
            if (!file.exists() || !file.canRead()) {
                return@withContext com.example.data.processing.ToolResult.Error("Cannot read file: ${fileItem.name}")
            }
            val outcome = secureVaultRepository.importFileToVault(file, folderName = "Personal", moveFile = false)
            if (outcome.success) {
                val matched = securedVaultItems.value.firstOrNull { it.id == outcome.itemId }
                    ?: SecureVaultItem(
                        id = outcome.itemId,
                        title = file.name,
                        encryptedPayload = "",
                        iv = "",
                        itemType = "FILE",
                        originalFileName = file.name,
                        fileExtension = file.extension.lowercase(),
                        sizeBytes = file.length(),
                        category = "Confidential",
                        isEncryptedVerified = true
                    )
                com.example.data.processing.ToolResult.Success(matched, outcome.message)
            } else {
                com.example.data.processing.ToolResult.Error(outcome.message)
            }
        }

    suspend fun decryptSecuredNote(item: SecureVaultItem): String {
        return secureVaultRepository.decryptNote(item)
    }

    fun deleteSecuredItem(item: SecureVaultItem) {
        viewModelScope.launch {
            secureVaultRepository.deleteSecuredItem(item)
            showSnackbar("Item removed from secure vault")
        }
    }

    fun restoreSecuredItem(item: SecureVaultItem) {
        viewModelScope.launch {
            val targetDir = File(repository.getRootPath())
            val ok = secureVaultRepository.restoreFileFromVault(item, targetDir)
            if (ok) {
                loadDirectory(_currentPath.value)
                showSnackbar("File restored to ${targetDir.name}")
            } else {
                secureVaultRepository.deleteSecuredItem(item)
                showSnackbar("Item removed from vault")
            }
        }
    }

    // Unified Top-Bar Search Controls
    fun openSearch() { _isSearchExpanded.value = true }
    fun closeSearch() {
        _isSearchExpanded.value = false
    }
    fun toggleSearch() {
        if (_isSearchExpanded.value) {
            resetSearchState()
        } else {
            _isSearchExpanded.value = true
        }
    }
    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }
    fun clearSearchQuery() {
        _searchQuery.value = ""
    }
    fun setSearchTypeFilter(filter: com.example.ui.search.UnifiedSearchTypeFilter) {
        _searchTypeFilter.value = filter
    }
    fun resetSearchState() {
        _isSearchExpanded.value = false
        _searchQuery.value = ""
        _searchTypeFilter.value = com.example.ui.search.UnifiedSearchTypeFilter.ALL
    }

    fun openNotificationCenter() {
        _isNotificationCenterOpen.value = true
    }
    fun closeNotificationCenter() { _isNotificationCenterOpen.value = false }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            notificationRepository.markRead(notificationId)
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            notificationRepository.markAllRead()
        }
    }

    fun deleteNotification(notificationId: String) {
        viewModelScope.launch {
            notificationRepository.deleteNotification(notificationId)
        }
    }

    fun clearAllNotifications() {
        viewModelScope.launch {
            notificationRepository.clearAll()
        }
    }

    fun openProfile() { _isProfileOpen.value = true }
    fun closeProfile() { _isProfileOpen.value = false }

    fun openPremium() { _isPremiumOpen.value = true }
    fun closePremium() { _isPremiumOpen.value = false }

    fun openVaultDialog() { _isVaultDialogOpen.value = true }
    fun closeVaultDialog() { _isVaultDialogOpen.value = false }
    fun setVaultUnlocked(unlocked: Boolean) { _isVaultUnlocked.value = unlocked }

    fun openTextEditor(fileItem: FileItem?) {
        _activeTextEditorFile.value = fileItem
        if (fileItem != null) {
            recordRecentAccess(fileItem, com.example.data.local.RecentFileEntity.ACTION_OPENED)
        }
    }
    fun closeTextEditor() { _activeTextEditorFile.value = null }

    fun openPdfViewer(fileItem: FileItem) {
        _activePdfFile.value = fileItem
        _activeReaderDocument.value = fileItem
        recordRecentAccess(fileItem, com.example.data.local.RecentFileEntity.ACTION_OPENED)
    }

    fun closePdfViewer() {
        _activePdfFile.value = null
        _activeReaderDocument.value = null
    }

    fun openDocumentReader(fileItem: FileItem) {
        _activeReaderDocument.value = fileItem
        _activePdfFile.value = fileItem
        recordRecentAccess(fileItem, com.example.data.local.RecentFileEntity.ACTION_OPENED)
    }

    fun closeDocumentReader() {
        _activeReaderDocument.value = null
        _activePdfFile.value = null
    }

    suspend fun renameDocumentForReader(
        item: FileItem,
        newName: String
    ): com.example.data.processing.ToolResult<FileItem> = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed.contains('/')) {
            return@withContext com.example.data.processing.ToolResult.Error("Enter a valid file name.")
        }
        if (trimmed == item.name) {
            return@withContext com.example.data.processing.ToolResult.Error("File name is unchanged.")
        }
        val destFile = repository.renameFileReturningDest(item.path, trimmed)
            ?: return@withContext com.example.data.processing.ToolResult.Error("Could not rename \"${item.name}\" (duplicate name or permission denied).")
        favoriteRepository.onItemRenamedOrMoved(item.path, destFile)
        documentProgressStore.migrateProgress(item.path, destFile.absolutePath)
        galleryController.notifyFileMovedOrRenamed(item.path, destFile.absolutePath)
        videoController.notifyFileRenamedOrMoved(item.path, destFile.absolutePath)
        musicController.notifyFileRenamedOrMoved(item.path, destFile.absolutePath)
        val updated = repository.mapToFileItem(destFile).copy(
            isFavorite = favoriteRepository.isFavorite(destFile.absolutePath)
        )
        recentFilesRepository.onRenamedOrMoved(item.path, updated)
        if (_activeReaderDocument.value?.path == item.path) {
            _activeReaderDocument.value = updated
            _activePdfFile.value = updated
        }
        loadDirectory(_currentPath.value)
        refreshDownloadsDirectory()
        refreshRecentFiles()
        showSnackbar("Renamed to ${updated.name}")
        com.example.data.processing.ToolResult.Success(updated, "Renamed to ${updated.name}", destFile)
    }

    suspend fun moveDocumentForReader(
        item: FileItem,
        targetDirPath: String
    ): com.example.data.processing.ToolResult<FileItem> = withContext(Dispatchers.IO) {
        val targetDir = if (targetDirPath.startsWith("/")) {
            File(targetDirPath)
        } else {
            File(repository.getRootPath(), targetDirPath)
        }
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return@withContext com.example.data.processing.ToolResult.Error("Cannot access destination folder: ${targetDir.name}")
        }
        val srcParent = File(item.path).parentFile
        if (srcParent != null &&
            com.example.data.local.StorageScannerEngine.safeCanonicalPath(srcParent) ==
            com.example.data.local.StorageScannerEngine.safeCanonicalPath(targetDir)
        ) {
            return@withContext com.example.data.processing.ToolResult.Error("\"${item.name}\" is already in ${targetDir.name}.")
        }
        val destFile = repository.moveFileReturningDest(item.path, targetDir.absolutePath, item.contentUriString)
            ?: return@withContext com.example.data.processing.ToolResult.Error("Could not move \"${item.name}\" to ${targetDir.name} (check duplicates or permissions).")
        favoriteRepository.onItemRenamedOrMoved(item.path, destFile)
        documentProgressStore.migrateProgress(item.path, destFile.absolutePath)
        galleryController.notifyFileMovedOrRenamed(item.path, destFile.absolutePath)
        videoController.notifyFileRenamedOrMoved(item.path, destFile.absolutePath)
        musicController.notifyFileRenamedOrMoved(item.path, destFile.absolutePath)
        val updated = repository.mapToFileItem(destFile).copy(
            isFavorite = favoriteRepository.isFavorite(destFile.absolutePath)
        )
        recentFilesRepository.onRenamedOrMoved(item.path, updated)
        if (_activeReaderDocument.value?.path == item.path) {
            _activeReaderDocument.value = updated
            _activePdfFile.value = updated
        }
        loadDirectory(_currentPath.value)
        refreshDownloadsDirectory()
        refreshRecentFiles()
        showSnackbar("Moved ${updated.name} to ${targetDir.name}")
        com.example.data.processing.ToolResult.Success(updated, "Moved to ${targetDir.name}", destFile)
    }

    fun openStorageAnalyzer(
        source: StorageSource = StorageSource.LOCAL,
        cloudAccountId: String? = null
    ) {
        selectManagedStorage(source, cloudAccountId)
        _isStorageAnalyzerOpen.value = true
    }

    fun closeStorageAnalyzer() {
        _isStorageAnalyzerOpen.value = false
        _managedStorageSource.value = StorageSource.LOCAL
        _managedCloudAccountId.value = null
    }

    fun selectManagedStorage(
        source: StorageSource,
        cloudAccountId: String? = null
    ) {
        _managedStorageSource.value = source
        _managedCloudAccountId.value = cloudAccountId
        if (source == StorageSource.GOOGLE_DRIVE) {
            val targetAccount = cloudAccounts.value.firstOrNull { acc ->
                if (!cloudAccountId.isNullOrBlank()) {
                    acc.id == cloudAccountId
                } else {
                    acc.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE &&
                        (acc.status == com.example.data.cloud.CloudConnectionStatus.CONNECTED ||
                            acc.status == com.example.data.cloud.CloudConnectionStatus.REFRESHING)
                }
            } ?: cloudAccounts.value.firstOrNull {
                it.provider == com.example.data.cloud.CloudProvider.GOOGLE_DRIVE
            }
            if (targetAccount != null) {
                cloudController.openAccountFolder(targetAccount)
            }
        } else {
            setSource(source)
        }
    }

    fun getStorageBreakdownAndStatsFor(
        source: StorageSource,
        device: StorageDevice?
    ): Pair<Map<FileCategory, Long>, StorageDashboardStats> {
        if (source == StorageSource.LOCAL) {
            return getCategoryStorageBreakdown() to dashboardStats.value
        }
        val mountNorm = device?.mountPath?.takeIf { it.isNotBlank() }?.let {
            StorageScannerEngine.normalizePathKey(it)
        }.orEmpty()
        val matchingItems = indexedFiles.value.filter { item ->
            val pathNorm = StorageScannerEngine.normalizePathKey(item.path)
            item.source == source || (mountNorm.isNotBlank() && (pathNorm == mountNorm || pathNorm.startsWith("$mountNorm/")))
        }
        val filesOnly = matchingItems.filter { !it.isDirectory }
        val foldersOnly = matchingItems.filter { it.isDirectory }
        val categorySizes = HashMap<FileCategory, Long>()
        val categoryCounts = HashMap<FileCategory, Int>()
        filesOnly.forEach { file ->
            categorySizes[file.category] = (categorySizes[file.category] ?: 0L) + file.sizeBytes
            categoryCounts[file.category] = (categoryCounts[file.category] ?: 0) + 1
        }
        val totalBytes = device?.totalBytes ?: 0L
        val freeBytes = device?.freeBytes ?: 0L
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
        val stats = StorageDashboardStats(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            availableBytes = freeBytes,
            totalFilesCount = filesOnly.size,
            totalFoldersCount = foldersOnly.size,
            hiddenItemsCount = matchingItems.count { it.isHidden },
            totalIndexedBytes = filesOnly.sumOf { it.sizeBytes },
            categorySizes = categorySizes,
            categoryCounts = categoryCounts
        )
        return categorySizes to stats
    }

    fun openDuplicateScanner() { _isDuplicateScannerOpen.value = true }
    fun closeDuplicateScanner() { _isDuplicateScannerOpen.value = false }

    fun openShareModal() { _isShareModalOpen.value = true }
    fun closeShareModal() { _isShareModalOpen.value = false }

    fun playAudio(fileItem: FileItem) {
        musicController.playFileItem(fileItem)
    }

    fun toggleAudioPlayback() {
        musicController.togglePlayPause()
    }

    fun closeAudio() {
        musicController.clearQueue()
    }

    fun playMusicTrack(track: MusicTrack, queue: List<MusicTrack>) {
        musicController.playTrack(track, queue)
    }

    fun toggleMusicFavorite(track: MusicTrack) {
        val nowFav = musicController.toggleFavorite(track.path)
        viewModelScope.launch {
            favoriteRepository.setFavorite(track.toFileItem(), nowFav)
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            showSnackbar(
                localizedContext().getString(
                    if (nowFav) R.string.vm_added_favorites else R.string.vm_removed_favorites
                )
            )
        }
    }

    fun resolvePlaylistTracks(playlist: MusicPlaylist): List<MusicTrack> {
        return musicController.resolvePlaylistTracks(playlist)
    }

    // Notes operations
    fun addNote(title: String, content: String, category: String = "NOTES") {
        viewModelScope.launch {
            noteRepository.insertNote(Note(title = title, content = content, category = category))
            showSnackbar(localizedContext().getString(R.string.vm_note_saved))
        }
    }

    fun deleteNote(note: Note) {
        viewModelScope.launch {
            noteRepository.deleteNote(note)
            showSnackbar(localizedContext().getString(R.string.vm_note_deleted))
        }
    }

    fun toggleNoteDone(note: Note) {
        viewModelScope.launch {
            noteRepository.toggleDone(note)
        }
    }

    fun toggleNotePin(note: Note) {
        viewModelScope.launch {
            noteRepository.togglePin(note)
        }
    }

    // Unified Tasks CRUD operations
    fun createTask(
        title: String,
        description: String = "",
        dueAtMillis: Long,
        hasDueTime: Boolean = true,
        priority: TaskPriority = TaskPriority.MEDIUM,
        reminderEnabled: Boolean = false,
        reminderAtMillis: Long? = null,
        repeatRule: TaskRepeatRule = TaskRepeatRule.NONE,
        repeatIntervalDays: Int = 1,
        customSoundId: String? = null
    ) {
        viewModelScope.launch {
            taskRepository.createTask(
                title = title,
                description = description,
                dueAtMillis = dueAtMillis,
                hasDueTime = hasDueTime,
                priority = priority,
                reminderEnabled = reminderEnabled,
                reminderAtMillis = reminderAtMillis,
                repeatRule = repeatRule,
                repeatIntervalDays = repeatIntervalDays,
                customSoundId = customSoundId
            )
            showSnackbar(localizedContext().getString(R.string.vm_task_saved))
        }
    }

    fun updateTask(task: TaskItem) {
        viewModelScope.launch {
            taskRepository.updateTask(task)
            showSnackbar(localizedContext().getString(R.string.vm_task_updated))
        }
    }

    fun moveTaskToDate(taskId: Long, targetDate: java.time.LocalDate) {
        viewModelScope.launch {
            taskRepository.moveTaskToDate(taskId, targetDate)
            showSnackbar(localizedContext().getString(R.string.vm_task_moved))
        }
    }

    fun toggleTaskCompletion(task: TaskItem) {
        viewModelScope.launch {
            taskRepository.toggleTaskCompletion(task.id)
        }
    }

    fun deleteTask(task: TaskItem) {
        viewModelScope.launch {
            taskRepository.deleteTask(task.id)
            showSnackbar(localizedContext().getString(R.string.vm_task_deleted))
        }
    }

    fun cleanJunkCache() {
        viewModelScope.launch {
            val freed = settingsRepository.clearAppCacheSafely()
            refreshCacheSize()
            refreshStorageDevices()
            val msg = if (freed > 0L) {
                "Freed ${StorageDevice.formatBytes(freed)} of app cache"
            } else {
                "App cache is already clean"
            }
            showSnackbar(msg)
        }
    }

    suspend fun cleanJunkCacheAndReturnFreed(): Long {
        val freed = settingsRepository.clearAppCacheSafely()
        _cacheSizeBytes.value = settingsRepository.calculateCacheSizeBytes()
        refreshStorageDevices()
        return freed
    }

    fun showSnackbar(message: String) {
        _snackbarMessage.value = message
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun getCategoryStorageBreakdown(): Map<FileCategory, Long> {
        val statsSizes = dashboardStats.value.categorySizes
        if (statsSizes.values.any { it > 0L }) return statsSizes
        val sqlCached = cachedSqlCategoryBreakdown
        if (sqlCached.values.any { it > 0L }) return sqlCached
        return statsSizes.ifEmpty { sqlCached }
    }

    suspend fun getDuplicates(): List<Pair<FileItem, FileItem>> {
        return repository.scanDuplicates()
    }

    fun getLargeFiles(): List<FileItem> {
        val indexed = indexedFiles.value
        return if (indexed.isNotEmpty()) {
            indexed.filter { !it.isDirectory && it.sizeBytes >= 100 * 1024 }
                .sortedByDescending { it.sizeBytes }
        } else {
            repository.getLargeFiles()
        }
    }

    suspend fun convertFileOp(
        fileItem: FileItem,
        targetFormat: String,
        targetSubdir: String? = null
    ): com.example.data.processing.ToolResult<File> {
        val result = repository.convertFileDetailed(fileItem.path, targetFormat, targetSubdir)
        if (result is com.example.data.processing.ToolResult.Success) {
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            galleryController.refresh(showIndicator = false)
            videoController.refreshLibrary(showLoading = false)
            musicController.refreshLibrary(showLoading = false)
        }
        return result
    }

    fun toFileItem(file: File): FileItem = repository.mapToFileItem(file)

    suspend fun saveTextDocumentOp(
        existingFile: FileItem?,
        name: String,
        content: String,
        conflictAction: FileConflictAction = FileConflictAction.RENAME
    ): com.example.data.processing.ToolResult<File> = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        val finalName = LinkupStorageManager.sanitizeFileName(
            if (trimmed.contains('.')) trimmed else "$trimmed.txt",
            fallbackExt = "txt"
        )
        if (existingFile != null &&
            File(existingFile.path).exists() &&
            finalName.equals(existingFile.name, ignoreCase = true) &&
            conflictAction == FileConflictAction.REPLACE
        ) {
            val res = repository.updateTextFile(existingFile.path, content)
            if (res is com.example.data.processing.ToolResult.Success) {
                LinkupStorageManager.notifyMediaScanner(getApplication(), File(existingFile.path))
                if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                    recentFilesRepository.recordLocalFile(File(existingFile.path), actionType = com.example.data.local.RecentFileEntity.ACTION_MODIFIED)
                }
                loadDirectory(_currentPath.value)
                refreshRecentFiles()
            }
            return@withContext res
        }

        val targetCategory = if (existingFile == null) {
            LinkupFolderCategory.CREATED
        } else {
            LinkupFolderCategory.EDITED
        }
        val docsDir = LinkupStorageManager.getSubfolder(getApplication(), targetCategory)
        val outFile = LinkupStorageManager.resolveDestinationWithPolicy(
            targetDir = docsDir,
            rawFileName = finalName,
            action = conflictAction
        ) ?: return@withContext com.example.data.processing.ToolResult.Error("Save cancelled to keep existing file.")

        return@withContext try {
            outFile.writeText(content)
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordLocalFile(outFile, actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED)
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            com.example.data.processing.ToolResult.Success(
                data = outFile,
                message = "Saved ${outFile.name} to ${LinkupStorageManager.formatReadableLocation(getApplication(), outFile)}",
                outputFile = outFile
            )
        } catch (e: Exception) {
            com.example.data.processing.ToolResult.Error("Could not save ${outFile.name}: ${e.message}", e)
        }
    }

    suspend fun batchCopyOrMoveOp(
        items: List<FileItem>,
        targetFolder: String,
        move: Boolean
    ): com.example.data.processing.ToolResult<Int> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext com.example.data.processing.ToolResult.Error("Select at least one file or folder.")
        }
        val destDir = if (targetFolder.startsWith("/")) {
            File(targetFolder)
        } else {
            File(repository.getRootPath(), targetFolder.trim().trimStart('/'))
        }
        if (!destDir.exists() && !destDir.mkdirs()) {
            return@withContext com.example.data.processing.ToolResult.Error("Cannot access destination folder: ${destDir.name}")
        }
        var count = 0
        for (item in items) {
            if (move) {
                val destFile = repository.moveFileReturningDest(item.path, destDir.absolutePath, item.contentUriString)
                if (destFile != null) {
                    favoriteRepository.onItemRenamedOrMoved(item.path, destFile)
                    galleryController.notifyFileMovedOrRenamed(item.path, destFile.absolutePath)
                    count++
                }
            } else {
                if (repository.copyFile(item.path, destDir.absolutePath, item.contentUriString)) {
                    count++
                }
            }
        }
        loadDirectory(_currentPath.value)
        refreshRecentFiles()
        if (count > 0) {
            val verb = if (move) "Moved" else "Copied"
            com.example.data.processing.ToolResult.Success(count, "$verb $count item(s) to ${destDir.name}")
        } else {
            com.example.data.processing.ToolResult.Error("Operation failed for selected files (check permissions or duplicates).")
        }
    }

    suspend fun inspectImageOp(fileItem: FileItem): com.example.data.processing.ToolResult<com.example.data.processing.ImageMetadataInfo> {
        return mediaEngine.inspectImage(File(fileItem.path))
    }

    suspend fun inspectVideoOp(fileItem: FileItem): com.example.data.processing.ToolResult<com.example.data.processing.VideoMetadataInfo> {
        return mediaEngine.inspectVideo(File(fileItem.path))
    }

    suspend fun inspectAudioOp(fileItem: FileItem): com.example.data.processing.ToolResult<com.example.data.processing.AudioMetadataInfo> {
        return mediaEngine.inspectAudio(File(fileItem.path))
    }

    suspend fun extractAudioFromVideoOp(fileItem: FileItem): com.example.data.processing.ToolResult<File> {
        val createdDir = LinkupStorageManager.getSubfolder(
            getApplication(),
            LinkupFolderCategory.CREATED
        )
        val outFile = LinkupStorageManager.resolveUniqueFile(
            createdDir,
            "${File(fileItem.path).nameWithoutExtension}_audio.m4a"
        )
        val res = mediaEngine.extractAudioFromVideo(File(fileItem.path), outFile)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun trimVideoOp(
        fileItem: FileItem,
        startMs: Long,
        endMs: Long
    ): com.example.data.processing.ToolResult<File> {
        val editedDir = LinkupStorageManager.getSubfolder(
            getApplication(),
            LinkupFolderCategory.EDITED
        )
        val outFile = LinkupStorageManager.resolveUniqueFile(
            editedDir,
            "${File(fileItem.path).nameWithoutExtension}_trim.mp4"
        )
        val res = mediaEngine.trimVideo(File(fileItem.path), startMs, endMs, outFile)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun trimVideoItemOp(
        video: com.example.data.video.VideoItem,
        startMs: Long,
        endMs: Long
    ): com.example.data.processing.ToolResult<File> {
        val res = trimVideoOp(video.toFileItem(), startMs, endMs)
        if (res is com.example.data.processing.ToolResult.Success) {
            videoController.refreshLibrary(showLoading = false)
            showSnackbar("Saved trimmed video to ${LinkupStorageManager.formatReadableLocation(getApplication(), res.data)}")
        }
        return res
    }

    suspend fun extractVideoThumbnailOp(
        fileItem: FileItem,
        timestampMs: Long
    ): com.example.data.processing.ToolResult<File> {
        val createdDir = LinkupStorageManager.getSubfolder(
            getApplication(),
            LinkupFolderCategory.CREATED
        )
        val outFile = LinkupStorageManager.resolveUniqueFile(
            createdDir,
            "${File(fileItem.path).nameWithoutExtension}_frame.jpg"
        )
        val res = mediaEngine.extractVideoThumbnail(File(fileItem.path), timestampMs, outFile)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun inspectPdfOp(fileItem: FileItem): com.example.data.processing.ToolResult<com.example.data.processing.PdfDocumentInfo> {
        return pdfEngine.inspectPdf(File(fileItem.path))
    }

    suspend fun renderPdfPageOp(
        fileItem: FileItem,
        pageIndexZeroBased: Int,
        widthPx: Int = 1080
    ): com.example.data.processing.ToolResult<android.graphics.Bitmap> {
        return pdfEngine.renderPageBitmap(File(fileItem.path), pageIndexZeroBased, widthPx)
    }

    suspend fun extractPdfTextOp(
        fileItem: FileItem,
        pageOneBased: Int
    ): com.example.data.processing.ToolResult<String> {
        return pdfEngine.extractPageText(File(fileItem.path), pageOneBased)
    }

    suspend fun inspectZipOp(
        fileItem: FileItem,
        password: String? = null
    ): com.example.data.processing.ToolResult<com.example.data.processing.ArchiveInspection> {
        return archiveEngine.inspectZip(File(fileItem.path), password)
    }

    suspend fun verifyArchiveOp(
        fileItem: FileItem,
        password: String? = null
    ): com.example.data.processing.ToolResult<String> {
        return archiveEngine.verifyIntegrity(File(fileItem.path), password)
    }

    suspend fun compareFilesOp(
        fileA: FileItem,
        fileB: FileItem
    ): com.example.data.processing.ToolResult<com.example.data.processing.FileComparisonResult> {
        return utilityEngine.compareFiles(File(fileA.path), File(fileB.path))
    }

    suspend fun inspectDeveloperFileOp(
        fileItem: FileItem
    ): com.example.data.processing.ToolResult<com.example.data.processing.DeveloperFileInspection> {
        return utilityEngine.inspectForDeveloper(File(fileItem.path))
    }

    suspend fun findDuplicateGroupsOp(): List<com.example.data.processing.DuplicateGroupResult> {
        return repository.findDuplicateGroups(indexedFiles.value)
    }

    suspend fun loadLargeFilesOp(minSizeBytes: Long = 1024L * 1024L): List<FileItem> {
        return repository.findLargeFiles(minSizeBytes, indexedFiles.value)
    }

    suspend fun loadEmptyFoldersOp(): List<com.example.data.model.EmptyFolderItem> {
        return repository.findEmptyFolders()
    }

    suspend fun deleteEmptyFoldersOp(folders: List<com.example.data.model.EmptyFolderItem>): Int {
        val count = repository.deleteVerifiedEmptyFolders(folders.map { it.path })
        if (count > 0) {
            loadDirectory(_currentPath.value)
            refreshStorageDevices()
            refreshExploreStorageInsights()
            showSnackbar("Deleted $count empty folder(s)")
        } else {
            showSnackbar("No empty folders were deleted (folders may no longer be empty or are protected)")
        }
        return count
    }

    suspend fun loadOldDownloadsOp(): List<FileItem> {
        return repository.findOldDownloads(indexedFiles.value)
    }

    suspend fun loadRecentlyModifiedOp(): List<FileItem> {
        return repository.findRecentlyModifiedFiles(indexedPool = indexedFiles.value)
    }

    suspend fun runLocalAiAssistantOp(
        query: String,
        attachedFile: FileItem? = null
    ): com.example.data.processing.SmartFileInsight {
        val targetPool = if (attachedFile != null) {
            listOf(attachedFile) + indexedFiles.value.filter { it.path != attachedFile.path }
        } else {
            indexedFiles.value.ifEmpty { repository.getAllFilesRecursive() }
        }
        val effectiveQuery = if (attachedFile != null && !query.lowercase().contains(attachedFile.name.lowercase())) {
            "$query ${attachedFile.name}"
        } else query
        return utilityEngine.analyzeQueryLocally(effectiveQuery, targetPool, pdfEngine)
    }

    suspend fun exportTextReportOp(
        fileName: String,
        content: String,
        asPdf: Boolean
    ): com.example.data.processing.ToolResult<File> = withContext(Dispatchers.IO) {
        if (content.isBlank()) {
            return@withContext com.example.data.processing.ToolResult.Error("Cannot export empty content.")
        }
        val createdDir = LinkupStorageManager.getSubfolder(
            getApplication(),
            LinkupFolderCategory.CREATED
        )
        if (asPdf) {
            val outPdf = LinkupStorageManager.resolveUniqueFile(createdDir, fileName, "pdf")
            val title = outPdf.nameWithoutExtension
            when (val res = pdfEngine.textToPdf(title, content, outPdf)) {
                is com.example.data.processing.ToolResult.Success -> {
                    LinkupStorageManager.notifyFileCreated(getApplication(), outPdf, repository)
                    loadDirectory(_currentPath.value)
                    refreshRecentFiles()
                    com.example.data.processing.ToolResult.Success(outPdf, "Saved PDF: ${outPdf.name}", outPdf)
                }
                is com.example.data.processing.ToolResult.Error -> res
            }
        } else {
            val ext = if (fileName.contains('.')) "" else "txt"
            val outTxt = LinkupStorageManager.resolveUniqueFile(createdDir, fileName, ext)
            try {
                outTxt.writeText(content)
                LinkupStorageManager.notifyFileCreated(getApplication(), outTxt, repository)
                loadDirectory(_currentPath.value)
                refreshRecentFiles()
                com.example.data.processing.ToolResult.Success(outTxt, "Saved ${outTxt.name}", outTxt)
            } catch (e: Exception) {
                com.example.data.processing.ToolResult.Error("Failed to save ${outTxt.name}: ${e.message}", e)
            }
        }
    }

    suspend fun createLocalBackupZipOp(
        sourcePaths: List<String>,
        outputName: String,
        password: String? = null
    ): com.example.data.processing.ToolResult<com.example.data.processing.ArchiveInspection> {
        val sources = sourcePaths.map { File(it) }.filter { it.exists() }
        if (sources.isEmpty()) {
            return com.example.data.processing.ToolResult.Error("Select at least one valid existing folder or file to back up.")
        }
        val compressedDir = LinkupStorageManager.getSubfolder(
            getApplication(),
            LinkupFolderCategory.COMPRESSED
        )
        val outZip = LinkupStorageManager.resolveUniqueFile(compressedDir, outputName, "zip")
        val res = archiveEngine.createZip(sources, outZip, password = password, compressionLevel = 6)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outZip, repository)
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            refreshZipFilesList()
            postAppNotification(
                category = "TRANSFER",
                title = "Archive Created",
                message = "Compressed ${sources.size} item(s) into ${outZip.name}"
            )
        }
        return res
    }

    suspend fun mergePdfsOp(
        files: List<FileItem>,
        outputName: String,
        outputDirectoryPath: String? = null
    ): com.example.data.processing.ToolResult<com.example.data.processing.PdfDocumentInfo> {
        val editedDir = resolvePdfOutputDir(outputDirectoryPath, LinkupFolderCategory.EDITED)
        val outFile = LinkupStorageManager.resolveUniqueFile(editedDir, outputName, "pdf")
        val res = pdfEngine.mergePdfs(files.map { File(it.path) }, outFile)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordLocalFile(outFile, actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED)
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun splitPdfOp(
        fileItem: FileItem,
        outputName: String,
        pageRangeSpec: String?,
        outputDirectoryPath: String? = null
    ): com.example.data.processing.ToolResult<List<File>> {
        val editedDir = resolvePdfOutputDir(outputDirectoryPath, LinkupFolderCategory.EDITED)
        val src = File(fileItem.path)
        val res = if (!pageRangeSpec.isNullOrBlank()) {
            val outFile = LinkupStorageManager.resolveUniqueFile(editedDir, outputName, "pdf")
            when (val extracted = pdfEngine.extractPages(src, pageRangeSpec, outFile)) {
                is com.example.data.processing.ToolResult.Success -> {
                    LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
                    if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                        recentFilesRepository.recordLocalFile(outFile, actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED)
                    }
                    com.example.data.processing.ToolResult.Success(listOf(outFile), extracted.message, outFile)
                }
                is com.example.data.processing.ToolResult.Error -> extracted
            }
        } else {
            pdfEngine.splitIntoIndividualPages(src, editedDir, outputName).also { splitRes ->
                if (splitRes is com.example.data.processing.ToolResult.Success) {
                    splitRes.data.forEach { created ->
                        LinkupStorageManager.notifyFileCreated(getApplication(), created, repository)
                        if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                            recentFilesRepository.recordLocalFile(created, actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED)
                        }
                    }
                }
            }
        }
        if (res is com.example.data.processing.ToolResult.Success) {
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun rotatePdfOp(
        fileItem: FileItem,
        degrees: Int,
        pageRangeSpec: String?,
        outputName: String,
        outputDirectoryPath: String? = null
    ): com.example.data.processing.ToolResult<com.example.data.processing.PdfDocumentInfo> {
        val editedDir = resolvePdfOutputDir(outputDirectoryPath, LinkupFolderCategory.EDITED)
        val outFile = LinkupStorageManager.resolveUniqueFile(editedDir, outputName, "pdf")
        val res = pdfEngine.rotatePdf(File(fileItem.path), degrees, pageRangeSpec, outFile)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordLocalFile(outFile, actionType = com.example.data.local.RecentFileEntity.ACTION_MODIFIED)
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun compressPdfOp(
        fileItem: FileItem,
        jpegQuality: Float = 0.55f,
        maxImageDim: Int = 1280,
        outputName: String? = null,
        outputDirectoryPath: String? = null
    ): com.example.data.processing.ToolResult<com.example.data.processing.PdfCompressionSummary> {
        val src = File(fileItem.path)
        val outDir = resolvePdfOutputDir(outputDirectoryPath, LinkupFolderCategory.COMPRESSED)
        val targetName = outputName?.takeIf { it.isNotBlank() } ?: "${src.nameWithoutExtension}_compressed.pdf"
        val outFile = LinkupStorageManager.resolveUniqueFile(outDir, targetName, "pdf")
        val res = pdfEngine.compressPdf(src, outFile, jpegQuality, maxImageDim)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordLocalFile(outFile, actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED)
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun imagesToPdfOp(
        images: List<FileItem>,
        outputName: String
    ): com.example.data.processing.ToolResult<com.example.data.processing.PdfDocumentInfo> {
        val convertedDir = LinkupStorageManager.getSubfolder(
            getApplication(),
            LinkupFolderCategory.CONVERTED
        )
        val outFile = LinkupStorageManager.resolveUniqueFile(convertedDir, outputName, "pdf")
        val res = pdfEngine.imagesToPdf(images.map { File(it.path) }, outFile)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordLocalFile(outFile, actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED)
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun textToPdfOp(
        title: String,
        bodyText: String,
        outputName: String
    ): com.example.data.processing.ToolResult<com.example.data.processing.PdfDocumentInfo> {
        val convertedDir = LinkupStorageManager.getSubfolder(
            getApplication(),
            LinkupFolderCategory.CONVERTED
        )
        val outFile = LinkupStorageManager.resolveUniqueFile(convertedDir, outputName, "pdf")
        val res = pdfEngine.textToPdf(title, bodyText, outFile)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordLocalFile(outFile, actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED)
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun watermarkPdfOp(
        fileItem: FileItem,
        watermarkText: String,
        outputName: String,
        outputDirectoryPath: String? = null
    ): com.example.data.processing.ToolResult<com.example.data.processing.PdfDocumentInfo> {
        val editedDir = resolvePdfOutputDir(outputDirectoryPath, LinkupFolderCategory.EDITED)
        val outFile = LinkupStorageManager.resolveUniqueFile(editedDir, outputName, "pdf")
        val res = pdfEngine.addWatermark(File(fileItem.path), watermarkText, outFile)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordLocalFile(outFile, actionType = com.example.data.local.RecentFileEntity.ACTION_MODIFIED)
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    private fun resolvePdfOutputDir(customPath: String?, fallback: LinkupFolderCategory): File {
        val clean = customPath?.trim().orEmpty()
        if (clean.isNotEmpty()) {
            val dir = File(clean)
            if ((dir.exists() && dir.isDirectory && dir.canWrite()) || dir.mkdirs()) {
                return dir
            }
        }
        return LinkupStorageManager.getSubfolder(getApplication(), fallback)
    }

    suspend fun processImageOp(
        fileItem: FileItem,
        config: com.example.data.processing.ImageProcessConfig,
        outputName: String,
        conflictAction: FileConflictAction = FileConflictAction.RENAME
    ): com.example.data.processing.ToolResult<com.example.data.processing.ImageProcessResult> {
        val editedDir = LinkupStorageManager.getSubfolder(getApplication(), LinkupFolderCategory.EDITED)
        val outFile = LinkupStorageManager.resolveDestinationWithPolicy(
            targetDir = editedDir,
            rawFileName = outputName,
            action = conflictAction,
            fallbackExt = config.format.ext
        ) ?: return com.example.data.processing.ToolResult.Error("Save cancelled to keep existing image.")
        val res = mediaEngine.processImage(File(fileItem.path), outFile, config)
        if (res is com.example.data.processing.ToolResult.Success) {
            LinkupStorageManager.notifyFileCreated(getApplication(), outFile, repository)
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    fun getLabeledQuickDestinationFolders(): List<Pair<String, File>> {
        val root = File(repository.getRootPath())
        val candidates = linkedMapOf<String, File>()
        val linkupRoot = LinkupStorageManager.getLinkupRootDirectory(getApplication())
        candidates["Linkup"] = linkupRoot
        LinkupStorageManager.REQUIRED_SUBFOLDERS.forEach { category ->
            candidates["Linkup/${category.folderName}"] = LinkupStorageManager.getSubfolder(getApplication(), category)
        }
        candidates["Internal"] = root
        val downloads = File(downloadsRootPath)
        if (downloads.exists() || downloads.parentFile?.canWrite() == true) {
            candidates["Downloads"] = downloads
        }
        val publicDocs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        if (publicDocs != null && (publicDocs.exists() || publicDocs.parentFile?.canWrite() == true)) {
            candidates["Documents"] = publicDocs
        }
        val publicPics = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        if (publicPics != null && publicPics.exists()) {
            candidates["Pictures"] = publicPics
        }
        val current = File(_currentPath.value)
        if (current.exists() && current.isDirectory) {
            candidates["Current"] = current
        }
        _storageDevices.value
            .filter { it.source == StorageSource.SD_CARD || it.source == StorageSource.USB }
            .forEach { dev ->
                val f = File(dev.mountPath)
                if (f.exists() && f.isDirectory) {
                    candidates[dev.volumeLabel.ifBlank { dev.source.name }] = f
                }
            }
        return candidates.entries.map { it.key to it.value }
    }

    suspend fun listBrowseItemsForZipTool(directoryPath: String): List<FileItem> = withContext(Dispatchers.IO) {
        repository.listFiles(directoryPath, includeHidden = false)
            .filterNot { hiddenRepository.isPathHidden(it.path) }
    }

    suspend fun createFolderAndReturnSuccess(parentPath: String, folderName: String): Boolean {
        val created = repository.createFolder(parentPath, folderName)
        if (created) {
            val dir = File(parentPath, folderName.trim())
            if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                recentFilesRepository.recordCreatedFolder(dir)
            }
            loadDirectory(_currentPath.value)
        }
        return created
    }

    fun refreshZipFilesList() {
        viewModelScope.launch(Dispatchers.IO) {
            val found = LinkedHashMap<String, FileItem>()
            indexedFiles.value.forEach { item ->
                if (!item.isDirectory && item.extension.equals("zip", ignoreCase = true)) {
                    found[StorageScannerEngine.normalizePathKey(item.path)] = item
                }
            }
            val dirsToCheck = listOfNotNull(
                File(repository.getRootPath()),
                File(downloadsRootPath),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                LinkupStorageManager.getSubfolder(getApplication(), LinkupFolderCategory.COMPRESSED),
                LinkupStorageManager.getSubfolder(getApplication(), LinkupFolderCategory.RECEIVED),
                LinkupStorageManager.getSubfolder(getApplication(), LinkupFolderCategory.DOWNLOADED),
                LinkupStorageManager.getSubfolder(getApplication(), LinkupFolderCategory.CONVERTED),
                File(_currentPath.value)
            )
            dirsToCheck.distinctBy { it.absolutePath }.forEach { dir ->
                if (dir.exists() && dir.isDirectory && dir.canRead()) {
                    dir.listFiles()?.forEach { f ->
                        if (f.isFile &&
                            f.extension.equals("zip", ignoreCase = true) &&
                            !hiddenRepository.isPathHidden(f.absolutePath)
                        ) {
                            val key = StorageScannerEngine.normalizePathKey(f.absolutePath)
                            if (!found.containsKey(key)) {
                                found[key] = repository.mapToFileItem(f)
                            }
                        }
                    }
                }
            }
            _scannedZipFiles.value = found.values.toList()
        }
    }

    suspend fun createZipToDestination(
        sources: List<FileItem>,
        destinationDir: File,
        archiveName: String,
        password: String? = null,
        compressionLevel: Int = 5,
        duplicatePolicy: ArchiveDuplicatePolicy = ArchiveDuplicatePolicy.RENAME
    ): ToolResult<ArchiveInspection> {
        val cleanName = archiveName.trim().let {
            if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
        }
        val targetZip = File(destinationDir, cleanName)
        return try {
            val res = archiveEngine.createZip(
                sources = sources.map { File(it.path) },
                outputZip = targetZip,
                password = password,
                compressionLevel = compressionLevel,
                duplicatePolicy = duplicatePolicy,
                onProgress = { progress -> _archiveProgress.value = progress }
            )
            if (res is ToolResult.Success) {
                val createdFile = res.outputFile ?: res.data.archiveFile
                repository.registerOutputFile(createdFile)
                if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles) {
                    recentFilesRepository.recordLocalFile(createdFile, actionType = com.example.data.local.RecentFileEntity.ACTION_CREATED)
                }
                clearSelection()
                loadDirectory(_currentPath.value)
                refreshDownloadsDirectory()
                refreshRecentFiles()
                refreshZipFilesList()
            }
            res
        } finally {
            _archiveProgress.value = null
        }
    }

    suspend fun extractZipToDestination(
        archive: FileItem,
        destinationDir: File,
        createSubfolder: Boolean = true,
        password: String? = null,
        duplicatePolicy: ArchiveDuplicatePolicy = ArchiveDuplicatePolicy.RENAME
    ): ToolResult<ArchiveExtractResult> {
        val src = File(archive.path)
        val resolvedDest = if (createSubfolder) {
            val folderName = src.nameWithoutExtension.ifBlank { "Extracted" }
            if (duplicatePolicy == ArchiveDuplicatePolicy.RENAME) {
                LinkupStorageManager.resolveUniqueDirectory(destinationDir, folderName)
            } else {
                File(destinationDir, folderName)
            }
        } else {
            destinationDir
        }
        return try {
            val res = archiveEngine.extractZip(
                archiveFile = src,
                outputDir = resolvedDest,
                password = password,
                duplicatePolicy = duplicatePolicy,
                onProgress = { progress -> _archiveProgress.value = progress }
            )
            if (res is ToolResult.Success) {
                res.data.extractedFiles.forEach {
                    repository.registerOutputFile(it)
                    if (!appSettings.value.incognitoBrowsing && appSettings.value.trackRecentFiles && it.isFile) {
                        recentFilesRepository.recordLocalFile(it, actionType = com.example.data.local.RecentFileEntity.ACTION_EXTRACTED)
                    }
                }
                if (createSubfolder && resolvedDest.exists()) {
                    repository.registerOutputFile(resolvedDest)
                }
                clearSelection()
                loadDirectory(_currentPath.value)
                refreshDownloadsDirectory()
                refreshRecentFiles()
                galleryController.refresh(showIndicator = false)
                videoController.refreshLibrary(showLoading = false)
            }
            res
        } finally {
            _archiveProgress.value = null
        }
    }

    suspend fun renameZipFile(item: FileItem, newName: String): Boolean {
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed.contains('/')) return false
        val normalized = if (trimmed.endsWith(".zip", ignoreCase = true)) trimmed else "$trimmed.zip"
        val dest = repository.renameFileReturningDest(item.path, normalized)
        if (dest != null) {
            favoriteRepository.onItemRenamedOrMoved(item.path, dest)
            recentFilesRepository.onRenamedOrMoved(item.path, repository.mapToFileItem(dest))
            loadDirectory(_currentPath.value)
            refreshDownloadsDirectory()
            refreshRecentFiles()
            refreshZipFilesList()
            showSnackbar("Renamed to ${dest.name}")
            return true
        }
        showSnackbar("Could not rename ${item.name}")
        return false
    }

    suspend fun deleteZipFilePermanently(item: FileItem): Boolean {
        val ok = repository.deleteFile(item.path, item.contentUriString)
        if (ok) {
            recentFilesRepository.onDeleted(item.path)
            loadDirectory(_currentPath.value)
            refreshDownloadsDirectory()
            refreshRecentFiles()
            refreshZipFilesList()
            showSnackbar("Deleted ${item.name}")
        } else {
            showSnackbar("Could not delete ${item.name}")
        }
        return ok
    }

    fun compressToZipFromSelection(
        sources: List<FileItem>,
        destinationDir: File,
        archiveName: String,
        password: String? = null,
        compressionLevel: Int = 5,
        duplicatePolicy: ArchiveDuplicatePolicy = ArchiveDuplicatePolicy.RENAME
    ) {
        viewModelScope.launch {
            when (val res = createZipToDestination(sources, destinationDir, archiveName, password, compressionLevel, duplicatePolicy)) {
                is ToolResult.Success -> showSnackbar(res.message)
                is ToolResult.Error -> showSnackbar(res.message)
            }
        }
    }

    fun extractZipFromSelection(
        archive: FileItem,
        destinationDir: File,
        createSubfolder: Boolean,
        password: String? = null,
        duplicatePolicy: ArchiveDuplicatePolicy = ArchiveDuplicatePolicy.RENAME
    ) {
        viewModelScope.launch {
            when (val res = extractZipToDestination(archive, destinationDir, createSubfolder, password, duplicatePolicy)) {
                is ToolResult.Success -> showSnackbar(res.message)
                is ToolResult.Error -> showSnackbar(res.message)
            }
        }
    }

    fun hideFiles(
        items: List<FileItem>,
        onRestricted: (List<HideActionOutcome.ScopedStorageRestricted>) -> Unit = {}
    ) {
        if (items.isEmpty()) return
        clearSelection()
        viewModelScope.launch {
            val summary = hiddenRepository.hideItems(items)
            if (summary.hiddenRecords.isNotEmpty()) {
                summary.hiddenRecords.forEach { record ->
                    musicController.notifyFileDeleted(record.originalPath)
                }
                loadDirectory(_currentPath.value)
                refreshDownloadsDirectory()
                refreshRecentFiles()
                refreshZipFilesList()
                galleryController.refresh(showIndicator = false)
                videoController.refreshLibrary(showLoading = false)
                val count = summary.hiddenRecords.size
                showSnackbar(
                    if (count == 1) "Hidden ${summary.hiddenRecords.first().displayName}"
                    else "Hidden $count items"
                )
            }
            if (summary.restrictedItems.isNotEmpty()) {
                onRestricted(summary.restrictedItems)
            } else if (summary.errors.isNotEmpty()) {
                showSnackbar(summary.errors.first())
            }
        }
    }

    fun scanHiddenItems(customRoots: List<File>? = null) {
        if (!vaultManager.isPremiumActive()) {
            hiddenRepository.clearScannedHiddenItems()
            showSnackbar(localizedContext().getString(R.string.vm_hidden_vip_scan))
            return
        }
        if (customRoots == null && !hasStoragePermission()) {
            hiddenRepository.clearScannedHiddenItems()
            showSnackbar(localizedContext().getString(R.string.vm_hidden_perm_scan))
            return
        }
        if (_isScanningHiddenItems.value) return
        viewModelScope.launch {
            _isScanningHiddenItems.value = true
            try {
                hiddenRepository.scanDeviceHiddenItems(customRoots)
            } finally {
                _isScanningHiddenItems.value = false
            }
        }
    }

    fun unhideItem(record: HiddenItemRecord) {
        if (!vaultManager.isPremiumActive()) {
            showSnackbar("VIP Membership required to reveal hidden items.")
            return
        }
        viewModelScope.launch {
            when (val res = hiddenRepository.unhideItem(record)) {
                is UnhideActionOutcome.Restored -> {
                    loadDirectory(_currentPath.value)
                    refreshDownloadsDirectory()
                    refreshRecentFiles()
                    refreshZipFilesList()
                    galleryController.refresh(showIndicator = false)
                    videoController.refreshLibrary(showLoading = false)
                    val note = if (res.wasRenamedDueToCollision) {
                        "Restored as ${res.restoredFile.name} (renamed to avoid overwrite)"
                    } else {
                        "Restored ${res.restoredFile.name} to original location"
                    }
                    showSnackbar(note)
                }
                is UnhideActionOutcome.Error -> showSnackbar(res.message)
            }
        }
    }

    fun renameHiddenItem(record: HiddenItemRecord, newName: String) {
        if (!vaultManager.isPremiumActive()) {
            showSnackbar("VIP Membership required to rename hidden items.")
            return
        }
        viewModelScope.launch {
            when (val res = hiddenRepository.renameHiddenItem(record, newName)) {
                is HiddenItemsRepository.ToolResultCompat.Success -> {
                    if (record.isDeviceDotHidden) {
                        loadDirectory(_currentPath.value)
                        refreshRecentFiles()
                    }
                    showSnackbar(res.message)
                }
                is HiddenItemsRepository.ToolResultCompat.Error -> showSnackbar(res.message)
            }
        }
    }

    fun moveHiddenItem(record: HiddenItemRecord, targetFolder: File, keepHidden: Boolean) {
        if (!vaultManager.isPremiumActive()) {
            showSnackbar("VIP Membership required to move hidden items.")
            return
        }
        viewModelScope.launch {
            when (val res = hiddenRepository.moveHiddenItem(record, targetFolder, keepHidden)) {
                is HiddenItemsRepository.ToolResultCompat.Success -> {
                    if (!keepHidden || record.isDeviceDotHidden) {
                        loadDirectory(_currentPath.value)
                        refreshDownloadsDirectory()
                        refreshRecentFiles()
                        refreshZipFilesList()
                        galleryController.refresh(showIndicator = false)
                        videoController.refreshLibrary(showLoading = false)
                    }
                    showSnackbar(res.message)
                }
                is HiddenItemsRepository.ToolResultCompat.Error -> showSnackbar(res.message)
            }
        }
    }

    fun deleteHiddenItemPermanently(record: HiddenItemRecord) {
        if (!vaultManager.isPremiumActive()) {
            showSnackbar("VIP Membership required to delete hidden items.")
            return
        }
        viewModelScope.launch {
            when (val res = hiddenRepository.deleteHiddenItemPermanently(record)) {
                is HiddenItemsRepository.ToolResultCompat.Success -> {
                    if (record.isDeviceDotHidden) {
                        loadDirectory(_currentPath.value)
                        refreshRecentFiles()
                    }
                    showSnackbar(res.message)
                }
                is HiddenItemsRepository.ToolResultCompat.Error -> showSnackbar(res.message)
            }
        }
    }

    fun listHiddenFolderChildren(record: HiddenItemRecord): List<FileItem> {
        return hiddenRepository.listHiddenFolderChildren(record)
    }

    suspend fun compressToZipOp(
        files: List<FileItem>,
        outputName: String,
        password: String? = null,
        compressionLevel: Int = 5
    ): ToolResult<ArchiveInspection> {
        val outDir = LinkupStorageManager.getSubfolder(getApplication(), LinkupFolderCategory.COMPRESSED)
        return createZipToDestination(
            sources = files,
            destinationDir = outDir,
            archiveName = outputName,
            password = password,
            compressionLevel = compressionLevel,
            duplicatePolicy = ArchiveDuplicatePolicy.RENAME
        )
    }

    suspend fun extractZipOp(
        archive: FileItem,
        password: String? = null
    ): ToolResult<ArchiveExtractResult> {
        val src = File(archive.path)
        val baseParent = LinkupStorageManager.getSubfolder(getApplication(), LinkupFolderCategory.EXTRACTED)
        val targetDir = LinkupStorageManager.resolveUniqueDirectory(
            baseParent,
            src.nameWithoutExtension.ifBlank { "Extracted" }
        )
        val res = archiveEngine.extractZip(
            archiveFile = src,
            outputDir = targetDir,
            password = password
        )
        if (res is ToolResult.Success) {
            res.data.extractedFiles.forEach { LinkupStorageManager.notifyFileCreated(getApplication(), it, repository) }
            if (targetDir.exists()) {
                LinkupStorageManager.notifyFileCreated(getApplication(), targetDir, repository)
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
        }
        return res
    }

    suspend fun batchRenameDetailedOp(
        items: List<FileItem>,
        findText: String,
        replaceWith: String,
        prefix: String = "",
        suffix: String = "",
        useSequentialNumbering: Boolean = false
    ): com.example.data.processing.ToolResult<Int> = withContext(Dispatchers.IO) {
        val preview = utilityEngine.buildBatchRenamePreview(
            files = items,
            findText = findText,
            replaceWith = replaceWith,
            prefix = prefix,
            suffix = suffix,
            useSequentialNumbering = useSequentialNumbering
        )
        var renamedCount = 0
        var skippedConflicts = 0
        for (entry in preview) {
            if (!entry.willChange) continue
            if (entry.willConflict) {
                skippedConflicts++
                continue
            }
            val destFile = repository.renameFileReturningDest(entry.original.path, entry.newName)
            if (destFile != null) {
                favoriteRepository.onItemRenamedOrMoved(entry.original.path, destFile)
                galleryController.notifyFileMovedOrRenamed(entry.original.path, destFile.absolutePath)
                renamedCount++
            } else {
                skippedConflicts++
            }
        }
        loadDirectory(_currentPath.value)
        refreshRecentFiles()
        if (renamedCount == 0 && skippedConflicts > 0) {
            com.example.data.processing.ToolResult.Error("All $skippedConflicts renames skipped due to name conflicts or permissions.")
        } else if (renamedCount == 0) {
            com.example.data.processing.ToolResult.Error("No files matched rename rules.")
        } else {
            val suffixNote = if (skippedConflicts > 0) " ($skippedConflicts skipped)" else ""
            com.example.data.processing.ToolResult.Success(renamedCount, "Renamed $renamedCount file(s)$suffixNote")
        }
    }

    suspend fun batchOrganizeByCategoryOp(items: List<FileItem>): com.example.data.processing.ToolResult<Int> =
        withContext(Dispatchers.IO) {
            val regular = items.filter { !it.isDirectory }
            if (regular.isEmpty()) {
                return@withContext com.example.data.processing.ToolResult.Error("Select files to organize into Linkup category folders.")
            }
            LinkupStorageManager.ensureLinkupStructure(getApplication())
            var moved = 0
            for (item in regular) {
                val destDir = LinkupStorageManager.getDestinationDirectoryForFile(
                    context = getApplication(),
                    fileName = item.name,
                    mimeType = item.mimeType,
                    isDownload = false
                )
                val destFile = repository.moveFileReturningDest(item.path, destDir.absolutePath, item.contentUriString)
                if (destFile != null) {
                    LinkupStorageManager.notifyMediaScanner(getApplication(), destFile)
                    favoriteRepository.onItemRenamedOrMoved(item.path, destFile)
                    galleryController.notifyFileMovedOrRenamed(item.path, destFile.absolutePath)
                    moved++
                }
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            if (moved > 0) {
                com.example.data.processing.ToolResult.Success(moved, "Organized $moved file(s) into Linkup subfolders")
            } else {
                com.example.data.processing.ToolResult.Error("Could not organize selected files (check write permissions).")
            }
        }

    suspend fun exportEncryptedVaultBackupOp(password: String): com.example.data.processing.ToolResult<File> =
        withContext(Dispatchers.IO) {
            if (password.length < 4) {
                return@withContext com.example.data.processing.ToolResult.Error("Enter an export password (at least 4 characters).")
            }
            val items = securedVaultItems.value
            val stagedDir = File(getApplication<Application>().cacheDir, "vault_export_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                for (item in items) {
                    if (item.itemType == "NOTE") {
                        val plain = secureVaultRepository.decryptNote(item)
                        val noteFile = com.example.data.processing.StorageOutputHelper.resolveUniqueFile(
                            stagedDir,
                            "${item.title}.txt"
                        )
                        noteFile.writeText("Title: ${item.title}\nCategory: ${item.category}\nFolder: ${item.folderName}\n\n$plain")
                    } else {
                        val bytes = secureVaultRepository.decryptFileBytes(item) ?: continue
                        val outF = com.example.data.processing.StorageOutputHelper.resolveUniqueFile(
                            stagedDir,
                            item.originalFileName ?: item.title
                        )
                        outF.writeBytes(bytes)
                    }
                }
                val vaultFiles = vaultManager.vaultDir.listFiles()?.filter { it.isFile } ?: emptyList()
                val compressedDir = LinkupStorageManager.getSubfolder(
                    getApplication(),
                    LinkupFolderCategory.COMPRESSED
                )
                val backupZip = LinkupStorageManager.resolveUniqueFile(
                    compressedDir,
                    "LinkUp_Vault_Backup_${System.currentTimeMillis() % 100000}.zip"
                )
                val sources = (stagedDir.listFiles()?.toList().orEmpty()) + vaultFiles
                if (sources.isEmpty()) {
                    return@withContext com.example.data.processing.ToolResult.Error("Vault has no items to export.")
                }
                val zipResult = archiveEngine.createZip(sources, backupZip, password = password)
                if (zipResult is com.example.data.processing.ToolResult.Success) {
                    repository.registerOutputFile(backupZip)
                    vaultManager.logAudit("Encrypted Backup Exported", "EXPORT", backupZip.name)
                }
                when (zipResult) {
                    is com.example.data.processing.ToolResult.Success ->
                        com.example.data.processing.ToolResult.Success(backupZip, "Encrypted Vault Backup saved: ${backupZip.name}", backupZip)
                    is com.example.data.processing.ToolResult.Error -> zipResult
                }
            } finally {
                stagedDir.deleteRecursively()
            }
        }

    fun refreshTrashItems() {
        viewModelScope.launch(Dispatchers.IO) {
            trashRepository.reconcileAndMigrateLegacyTrash()
        }
    }

    fun moveToTrash(item: FileItem) {
        moveFilesToTrash(listOf(item))
    }

    fun handleTrashMediaConfirmResult(approved: Boolean) {
        val current = _pendingTrashMediaConfirm.value ?: return
        viewModelScope.launch {
            if (approved) {
                when (val res = trashRepository.finalizePendingMoveToTrash(current.stagedEntryId)) {
                    is TrashMoveResult.Moved -> {
                        loadDirectory(_currentPath.value)
                        refreshRecentFiles()
                        galleryController.refresh(showIndicator = false)
                        showSnackbar("Moved ${res.item.name} to Trash")
                    }
                    is TrashMoveResult.Error -> showSnackbar(res.message)
                    else -> {}
                }
            } else {
                trashRepository.cancelPendingMoveToTrash(current.stagedEntryId)
                showSnackbar("Permission denied — ${current.itemName} was not moved to Trash")
            }
            _pendingTrashMediaConfirm.value = pendingMediaConfirmQueue.removeFirstOrNull()
        }
    }

    fun convertFile(fileItem: FileItem, targetFormat: String) {
        viewModelScope.launch {
            when (val res = convertFileOp(fileItem, targetFormat)) {
                is com.example.data.processing.ToolResult.Success -> showSnackbar(res.message)
                is com.example.data.processing.ToolResult.Error -> showSnackbar(res.message)
            }
        }
    }

    fun mergePdfs(files: List<FileItem>, outputName: String) {
        viewModelScope.launch {
            when (val res = mergePdfsOp(files, outputName)) {
                is com.example.data.processing.ToolResult.Success -> showSnackbar(res.message)
                is com.example.data.processing.ToolResult.Error -> showSnackbar(res.message)
            }
        }
    }

    fun splitPdf(fileItem: FileItem, outputName: String) {
        viewModelScope.launch {
            when (val res = splitPdfOp(fileItem, outputName, null)) {
                is com.example.data.processing.ToolResult.Success -> showSnackbar(res.message)
                is com.example.data.processing.ToolResult.Error -> showSnackbar(res.message)
            }
        }
    }

    fun compressPdf(fileItem: FileItem) {
        viewModelScope.launch {
            when (val res = compressPdfOp(fileItem)) {
                is com.example.data.processing.ToolResult.Success -> showSnackbar(res.message)
                is com.example.data.processing.ToolResult.Error -> showSnackbar(res.message)
            }
        }
    }

    fun saveEditedImage(fileItem: FileItem, filterName: String, newName: String) {
        viewModelScope.launch {
            val ok = repository.saveEditedImage(fileItem.path, filterName, newName)
            if (ok) {
                loadDirectory(_currentPath.value)
                refreshRecentFiles()
                showSnackbar("Saved edited photo $newName ($filterName)")
            } else {
                showSnackbar("Failed to save edited photo")
            }
        }
    }

    fun cleanEmptyFolders() {
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { repository.cleanEmptyFolders() }
            triggerFullStorageScan(quiet = true)
            showSnackbar("Removed $count empty folders")
        }
    }

    fun batchRename(findText: String, replaceWith: String) {
        viewModelScope.launch {
            val count = repository.batchRenameFiles(_currentPath.value, findText, replaceWith)
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            showSnackbar("Renamed $count files matching \"$findText\"")
        }
    }

    fun cleanDuplicates() {
        viewModelScope.launch {
            val dupes = repository.scanDuplicates()
            var removed = 0
            for (pair in dupes) {
                when (trashRepository.moveToTrash(pair.second)) {
                    is TrashMoveResult.Moved -> removed++
                    else -> {}
                }
            }
            loadDirectory(_currentPath.value)
            refreshRecentFiles()
            if (removed > 0) {
                galleryController.refresh(showIndicator = false)
            }
            showSnackbar("Moved $removed duplicate file(s) to Trash")
        }
    }

    fun compressFileList(files: List<FileItem>, outputZipName: String, password: String? = null) {
        viewModelScope.launch {
            when (val res = compressToZipOp(files, outputZipName, password)) {
                is com.example.data.processing.ToolResult.Success -> showSnackbar(res.message)
                is com.example.data.processing.ToolResult.Error -> showSnackbar(res.message)
            }
        }
    }

    fun getFileChecksums(fileItem: FileItem): Pair<String, String> {
        val f = File(fileItem.path)
        val sha256 = repository.calculateSha256(f)
        val md5 = if (f.exists()) {
            try {
                val md = java.security.MessageDigest.getInstance("MD5")
                f.inputStream().use { s ->
                    val b = ByteArray(8192)
                    var r = s.read(b)
                    while (r != -1) { md.update(b, 0, r); r = s.read(b) }
                }
                md.digest().joinToString("") { "%02x".format(it) }
            } catch (_: Exception) { "unavailable" }
        } else "unavailable"
        return Pair(md5, sha256)
    }

    // External Storage accounts
    fun addExternalStorage(name: String, provider: String, emailOrHost: String, mountPath: String) {
        val newId = "ext_${System.currentTimeMillis()}"
        val sanitizedName = name.ifBlank { "$provider Storage" }
        val scannedFiles = if (mountPath.isNotBlank() && File(mountPath).exists()) {
            repository.getAllFilesRecursive(File(mountPath))
        } else {
            emptyList()
        }
        val newAccount = ExternalStorageAccount(
            id = newId,
            name = sanitizedName,
            provider = provider,
            accountEmailOrHost = emailOrHost.ifBlank { "local.mount" },
            totalBytes = when (provider) {
                "USB OTG" -> 64L * 1024 * 1024 * 1024
                else -> 0L
            },
            usedBytes = scannedFiles.sumOf { it.sizeBytes },
            isConnected = true,
            lastSyncTime = "Just now",
            files = scannedFiles,
            mountedPath = mountPath.trim()
        )
        _manualExternalAccounts.value = _manualExternalAccounts.value + newAccount
        showSnackbar("Connected $sanitizedName ($provider)")
    }

    fun removeExternalStorage(id: String) {
        if (cloudController.accounts.value.any { it.id == id }) {
            cloudController.disconnectAccount(id)
            return
        }
        val account = _manualExternalAccounts.value.find { it.id == id }
        _manualExternalAccounts.value = _manualExternalAccounts.value.filterNot { it.id == id }
        showSnackbar("Disconnected ${account?.name ?: "storage"}")
    }

    fun syncExternalStorage(id: String) {
        if (cloudController.accounts.value.any { it.id == id }) {
            cloudController.refreshAccountConnection(id)
            return
        }
        _manualExternalAccounts.value = _manualExternalAccounts.value.map { acc ->
            if (acc.id == id) acc.copy(lastSyncTime = "Just now") else acc
        }
        showSnackbar("Synced ${_manualExternalAccounts.value.find { it.id == id }?.name}")
    }

    fun uploadFileToExternalStorage(accountId: String, file: FileItem) {
        if (appSettings.value.wifiOnlyTransfers && !settingsRepository.isWifiConnected()) {
            showSnackbar("Wi-Fi Only Transfers is enabled. Connect to Wi-Fi or adjust Data & Storage settings.")
            return
        }
        if (cloudController.accounts.value.any { it.id == accountId }) {
            cloudController.uploadLocalFileToCloud(accountId, file)
            return
        }
        val accName = _manualExternalAccounts.value.find { it.id == accountId }?.name ?: "Storage"
        val cloudItem = file.copy(
            id = "mount_${System.currentTimeMillis()}",
            path = "/$accName/${file.name}"
        )
        _manualExternalAccounts.value = _manualExternalAccounts.value.map { acc ->
            if (acc.id == accountId) {
                acc.copy(
                    files = listOf(cloudItem) + acc.files,
                    usedBytes = acc.usedBytes + file.sizeBytes,
                    lastSyncTime = "Just now"
                )
            } else acc
        }
        postAppNotification("TRANSFER", "Upload Complete", "Uploaded ${file.name} to $accName")
        showSnackbar("Uploaded ${file.name} to $accName")
    }

    fun deleteFileFromExternalStorage(accountId: String, file: FileItem) {
        _manualExternalAccounts.value = _manualExternalAccounts.value.map { acc ->
            if (acc.id == accountId) {
                acc.copy(
                    files = acc.files.filterNot { it.id == file.id },
                    usedBytes = (acc.usedBytes - file.sizeBytes).coerceAtLeast(0)
                )
            } else acc
        }
        showSnackbar("Removed ${file.name} from mount list")
    }

    // Persistent Trash operations (restore, missing-location recovery, batch, permanent delete, empty)
    fun restoreTrashItem(item: TrashItem) {
        restoreSelectedTrashItems(listOf(item))
    }

    fun restoreSelectedTrashItems(items: List<TrashItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            var restoredCount = 0
            val missingLocation = mutableListOf<TrashItem>()
            val errors = mutableListOf<String>()

            for (item in items) {
                when (val res = trashRepository.restoreToOriginalLocation(item)) {
                    is TrashRestoreResult.Restored -> restoredCount++
                    is TrashRestoreResult.MissingOriginalLocation -> missingLocation.add(res.item)
                    is TrashRestoreResult.Error -> errors.add(res.message)
                }
            }

            if (restoredCount > 0) {
                loadDirectory(_currentPath.value)
                refreshDownloadsDirectory()
                refreshRecentFiles()
                galleryController.refresh(showIndicator = false)
                videoController.refreshLibrary(showLoading = false)
                musicController.refreshLibrary(showLoading = false)
            }

            if (missingLocation.isNotEmpty()) {
                _missingLocationRestoreQueue.value = missingLocation
            }

            when {
                restoredCount > 0 && missingLocation.isEmpty() && errors.isEmpty() -> {
                    val msg = if (restoredCount == 1) {
                        "Restored ${items.first().name} to original location"
                    } else {
                        "Restored $restoredCount item(s)"
                    }
                    showSnackbar(msg)
                }
                restoredCount > 0 && errors.isNotEmpty() -> {
                    showSnackbar("Restored $restoredCount item(s). ${errors.first()}")
                }
                errors.isNotEmpty() && missingLocation.isEmpty() -> {
                    showSnackbar(errors.first())
                }
            }
        }
    }

    fun restoreMissingLocationToDirectory(items: List<TrashItem>, targetDir: File) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            var restoredCount = 0
            val errors = mutableListOf<String>()
            for (item in items) {
                when (val res = trashRepository.restoreToDirectory(item, targetDir)) {
                    is TrashRestoreResult.Restored -> restoredCount++
                    is TrashRestoreResult.Error -> errors.add(res.message)
                    is TrashRestoreResult.MissingOriginalLocation -> errors.add(res.reason)
                }
            }
            _missingLocationRestoreQueue.value = emptyList()
            if (restoredCount > 0) {
                loadDirectory(_currentPath.value)
                refreshRecentFiles()
                galleryController.refresh(showIndicator = false)
            }
            if (errors.isEmpty()) {
                showSnackbar("Restored $restoredCount item(s) to ${targetDir.name}")
            } else {
                showSnackbar(errors.first())
            }
        }
    }

    fun restoreMissingLocationToSafeDefault(items: List<TrashItem>) {
        val safeDir = trashRepository.getSafeDefaultRestoreDirectory()
        restoreMissingLocationToDirectory(items, safeDir)
    }

    fun restoreMissingLocationToTreeUri(items: List<TrashItem>, treeUri: Uri) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            var restoredCount = 0
            val errors = mutableListOf<String>()
            for (item in items) {
                when (val res = trashRepository.restoreToTreeUri(item, treeUri)) {
                    is TrashRestoreResult.Restored -> restoredCount++
                    is TrashRestoreResult.Error -> errors.add(res.message)
                    is TrashRestoreResult.MissingOriginalLocation -> errors.add(res.reason)
                }
            }
            _missingLocationRestoreQueue.value = emptyList()
            if (restoredCount > 0) {
                loadDirectory(_currentPath.value)
                refreshRecentFiles()
                galleryController.refresh(showIndicator = false)
            }
            if (errors.isEmpty()) {
                showSnackbar("Restored $restoredCount item(s) to selected location")
            } else {
                showSnackbar(errors.first())
            }
        }
    }

    fun dismissMissingLocationPrompt() {
        _missingLocationRestoreQueue.value = emptyList()
    }

    fun getSafeDefaultRestorePath(): String =
        trashRepository.getSafeDefaultRestoreDirectory().absolutePath

    fun getAccessibleRestoreFolders(): List<File> =
        trashRepository.getAccessibleRestoreDirectories()

    fun permanentlyDeleteTrashItem(item: TrashItem) {
        viewModelScope.launch {
            when (val res = trashRepository.permanentlyDelete(item)) {
                is TrashOpResult.Success -> showSnackbar(res.message)
                is TrashOpResult.Error -> showSnackbar(res.message)
            }
        }
    }

    fun permanentlyDeleteSelectedTrashItems(items: List<TrashItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val res = trashRepository.permanentlyDeleteBatch(items)
            when {
                res.succeededCount > 0 && res.errors.isEmpty() ->
                    showSnackbar("Permanently deleted ${res.succeededCount} item(s)")
                res.succeededCount > 0 && res.errors.isNotEmpty() ->
                    showSnackbar("Deleted ${res.succeededCount} item(s). ${res.errors.first()}")
                res.errors.isNotEmpty() ->
                    showSnackbar(res.errors.first())
            }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            val res = trashRepository.emptyTrash()
            when {
                res.succeededCount > 0 && res.errors.isEmpty() ->
                    showSnackbar("Trash emptied (${res.succeededCount} item(s) permanently deleted)")
                res.succeededCount > 0 && res.errors.isNotEmpty() ->
                    showSnackbar("Emptied ${res.succeededCount} item(s). ${res.errors.first()}")
                res.errors.isNotEmpty() ->
                    showSnackbar(res.errors.first())
                else -> showSnackbar("Trash is already empty")
            }
        }
    }

    fun restoreAllTrash() {
        restoreSelectedTrashItems(trashItems.value)
    }

    fun clearDownloadsCache() {
        cleanJunkCache()
    }

    // --- Comprehensive Settings Update Actions ---

    fun setAccentColor(argb: Long) {
        viewModelScope.launch {
            settingsRepository.setAccentColorArgb(argb)
        }
    }

    fun setFrostedGlassEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setFrostedGlassEnabled(enabled)
        }
    }

    fun setAnimatedWavesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAnimatedWavesEnabled(enabled)
        }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch {
            settingsRepository.setFontScale(scale)
        }
    }

    fun setLanguageTag(tag: String) {
        val normalized = LocaleHelper.normalizeLanguageTag(tag)
        LocaleHelper.persistLanguageTagSync(getApplication(), normalized)
        viewModelScope.launch {
            settingsRepository.setLanguageTag(normalized)
            val localizedApp = LocaleHelper.withPersistedLocale(getApplication())
            com.example.util.NotificationHelper.ensureChannels(localizedApp)
            com.example.shortcuts.LinkUpShortcutManager.registerDynamicShortcuts(localizedApp)
            com.example.widget.TasksWidgetUpdater.refreshAllWidgetsAsync(getApplication())
            com.example.widget.BlockNoteWidgetUpdater.refreshAllWidgetsAsync(getApplication())
            com.example.widget.LinkUpHomeWidgetUpdater.refreshAllWidgetsAsync(getApplication())
            com.example.widget.MusicWidgetUpdater.updateAllWidgets(
                getApplication(),
                musicController.state.value
            )
            com.example.music.MusicPlaybackService.refreshThemeIfActive(getApplication())
        }
    }

    fun set24HourTime(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setIs24HourTime(enabled)
        }
    }

    fun setDateFormatPattern(pattern: String) {
        viewModelScope.launch {
            settingsRepository.setDateFormatPattern(pattern)
        }
    }

    fun setDefaultOpenLocation(path: String) {
        viewModelScope.launch {
            settingsRepository.setDefaultOpenLocation(path)
        }
    }

    fun setFolderFirstSorting(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setFolderFirstSorting(enabled)
        }
    }

    fun setShowFileExtensions(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowFileExtensions(enabled)
        }
    }

    fun setDisplayFileSizes(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDisplayFileSizes(enabled)
        }
    }

    fun setConfirmBeforeDelete(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setConfirmBeforeDelete(enabled)
        }
    }

    fun setAutoScanOnStartup(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoScanOnStartup(enabled)
        }
    }

    fun setBackgroundScanEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBackgroundScanEnabled(enabled)
            if (enabled) {
                StorageScanWorker.schedulePeriodicScan(getApplication())
            } else {
                StorageScanWorker.cancelPeriodicScan(getApplication())
            }
        }
    }

    fun setDefaultDownloadPath(path: String) {
        viewModelScope.launch {
            settingsRepository.setDefaultDownloadPath(path)
        }
    }

    fun setWifiOnlyTransfers(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setWifiOnlyTransfers(enabled)
        }
    }

    fun setResumeVideoPlayback(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setResumeVideoPlayback(enabled)
        }
    }

    fun setAutoplayVideoMobileData(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoplayVideoMobileData(enabled)
        }
    }

    fun setShowVideoHistory(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowVideoHistory(enabled)
        }
    }

    fun setVideoOrientationPreference(pref: String) {
        viewModelScope.launch {
            settingsRepository.setVideoOrientationPreference(pref)
        }
    }

    fun setMaxSimultaneousDownloads(count: Int) {
        viewModelScope.launch {
            settingsRepository.setMaxSimultaneousDownloads(count)
        }
    }

    fun setCompressBeforeShare(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCompressBeforeShare(enabled)
        }
    }

    fun addSearchHistoryQuery(query: String) {
        if (appSettings.value.incognitoBrowsing) return
        viewModelScope.launch {
            settingsRepository.addSearchQuery(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            settingsRepository.clearSearchHistory()
            showSnackbar("Search history cleared")
        }
    }

    fun setPrivateVaultEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setPrivateVaultEnabled(enabled)
            if (!enabled) {
                setVaultUnlocked(false)
            }
        }
    }

    fun setBiometricsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBiometricsEnabled(enabled)
        }
    }

    fun setFingerprintEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setFingerprintEnabled(enabled)
        }
    }

    fun setFaceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setFaceEnabled(enabled)
        }
    }

    fun setAppLockAuthMethod(method: AppLockAuthMethod) {
        viewModelScope.launch {
            settingsRepository.setAppLockAuthMethod(method)
        }
    }

    fun setAppLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAppLockEnabled(enabled)
        }
    }

    fun setAutoLockTimeoutMs(timeoutMs: Long) {
        viewModelScope.launch {
            settingsRepository.setAutoLockTimeoutMs(timeoutMs)
        }
    }

    fun changeAppLockCredential(
        method: AppLockAuthMethod,
        currentSecret: String,
        newSecret: String
    ): Boolean {
        if (vaultManager.hasCredentialSet() && !vaultManager.verifyCredential(currentSecret)) {
            postAppNotification("SECURITY", "App Lock Intruder Alert", "Incorrect current credential entered during update.")
            return false
        }
        val ok = vaultManager.setCredential(newSecret, method)
        if (ok) {
            viewModelScope.launch {
                settingsRepository.setAppLockAuthMethod(method)
            }
            vaultManager.logAudit("App Lock ${method.name} Updated", "SETTINGS", "Updated via App Lock settings")
        }
        return ok
    }

    fun changeMasterPin(currentPin: String, newPin: String): Boolean {
        return changeAppLockCredential(AppLockAuthMethod.PIN, currentPin, newPin)
    }

    fun verifyAppLockCredential(secret: String): Boolean {
        val ok = vaultManager.verifyCredential(secret)
        if (!ok) {
            postAppNotification("SECURITY", "App Lock Intruder Alert", "Failed App Lock unlock attempt detected.")
        }
        return ok
    }

    fun verifyAppLockPin(pin: String): Boolean = verifyAppLockCredential(pin)

    fun setStealthPrivacyMode(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setStealthPrivacyMode(enabled)
        }
    }

    fun setIncognitoBrowsing(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setIncognitoBrowsing(enabled)
            if (enabled) {
                _recentFiles.value = emptyList()
            } else {
                refreshRecentFiles()
            }
        }
    }

    fun setTwoFactorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setTwoFactorEnabled(enabled)
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotificationsEnabled(enabled)
        }
    }

    fun setNotifyTasks(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotifyTasks(enabled)
        }
    }

    fun setNotifyFileTransfers(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotifyFileTransfers(enabled)
        }
    }

    fun setNotifyRemoteShare(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotifyRemoteShare(enabled)
        }
    }

    fun setNotifyLowStorage(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotifyLowStorage(enabled)
        }
    }

    fun setNotifySubscription(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotifySubscription(enabled)
        }
    }

    fun setNotifyAppUpdates(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotifyAppUpdates(enabled)
        }
    }

    fun setNotifySecurityAlerts(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotifySecurityAlerts(enabled)
        }
    }

    fun setNotifyJunkSuggestions(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotifyJunkSuggestions(enabled)
        }
    }

    fun setNotificationSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotificationSoundEnabled(enabled)
        }
    }

    fun setNotificationVibrateEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotificationVibrateEnabled(enabled)
        }
    }

    fun setNotificationSoundId(soundId: String) {
        viewModelScope.launch {
            settingsRepository.setNotificationSoundId(soundId)
        }
    }

    fun postAppNotification(
        category: String,
        title: String,
        message: String,
        targetRoute: String? = null,
        targetArg: String? = null,
        isImportant: Boolean = false,
        forceForTest: Boolean = false
    ) {
        val cat = com.example.data.local.NotificationCategory.fromRaw(category)
        val item = NotificationHelper.dispatchNotification(
            context = getApplication(),
            settings = appSettings.value,
            category = cat.name,
            title = title,
            message = message,
            forceForTest = forceForTest
        )
        if (item != null) {
            _notifications.value = listOf(item) + _notifications.value.filterNot { it.id == item.id }
            viewModelScope.launch {
                notificationRepository.recordNotification(
                    category = cat,
                    title = title,
                    message = message,
                    targetRoute = targetRoute ?: com.example.data.local.AppNotificationEntity.defaultTargetRouteFor(cat),
                    targetArg = targetArg,
                    isImportant = isImportant
                )
            }
        }
    }

    fun sendTestNotification() {
        val ctx = localizedContext()
        val title = ctx.getString(com.example.R.string.notif_test_title)
        val body = ctx.getString(com.example.R.string.notif_test_body)
        val hasSystemPerm = NotificationHelper.hasNotificationPermission(getApplication())
        val item = NotificationHelper.dispatchNotification(
            context = getApplication(),
            settings = appSettings.value,
            category = "GENERAL",
            title = title,
            message = body,
            forceForTest = true
        )
        if (item != null) {
            viewModelScope.launch {
                notificationRepository.recordNotification(
                    category = com.example.data.local.NotificationCategory.GENERAL,
                    title = title,
                    message = body,
                    targetRoute = "notification_center"
                )
            }
        }
        if (hasSystemPerm) {
            showSnackbar("$title: $body")
        } else {
            showSnackbar("Saved in-app notification. Enable Android notification permission to show alerts in the shade.")
        }
    }

    fun setDefaultHomeTab(tabIndex: Int) {
        viewModelScope.launch {
            settingsRepository.setDefaultHomeTab(tabIndex)
        }
    }

    fun setTrackRecentFiles(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setTrackRecentFiles(enabled)
            if (!enabled) {
                _recentFiles.value = emptyList()
            } else {
                refreshRecentFiles()
            }
        }
    }

    fun setOpenTextFilesInApp(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setOpenTextFilesInApp(enabled)
        }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setHapticFeedbackEnabled(enabled)
        }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAnimationsEnabled(enabled)
        }
    }

    suspend fun runDiagnosticsReport(): DiagnosticReport {
        return settingsRepository.runRealDiagnostics(indexedFiles.value.size)
    }

    fun resetAllPreferences() {
        viewModelScope.launch {
            settingsRepository.resetAllPreferences()
            StorageScanWorker.schedulePeriodicScan(getApplication())
            showSnackbar("All preferences restored to defaults")
        }
    }

    fun refreshInstalledApps(forceReload: Boolean = false) {
        viewModelScope.launch {
            installedAppsRepository.refreshApps(forceReload)
        }
    }

    fun resetOnboardingWalkthrough() {
        authManager.resetIntroForTesting()
        showSnackbar("Intro walkthrough reset")
    }
}
