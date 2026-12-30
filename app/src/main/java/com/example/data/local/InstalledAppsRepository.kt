package com.example.data.local

import android.app.usage.StorageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.InstalledAppInfo
import com.example.data.model.InstalledAppPermissionInfo
import com.example.localshare.engine.LocalShareStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class InstalledAppsRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val packageManager: PackageManager = appContext.packageManager
    private val loadMutex = Mutex()

    private val _apps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val apps: StateFlow<List<InstalledAppInfo>> = _apps.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _hasLoadedOnce = MutableStateFlow(false)
    val hasLoadedOnce: StateFlow<Boolean> = _hasLoadedOnce.asStateFlow()

    private val iconCache = object : LruCache<String, ImageBitmap>(160) {}

    suspend fun refreshApps(forceReload: Boolean = false): List<InstalledAppInfo> {
        if (!forceReload && _hasLoadedOnce.value && _apps.value.isNotEmpty()) {
            return _apps.value
        }
        return loadMutex.withLock {
            if (!forceReload && _hasLoadedOnce.value && _apps.value.isNotEmpty()) {
                return@withLock _apps.value
            }
            _isLoading.value = true
            try {
                val loaded = withContext(Dispatchers.IO) {
                    queryInstalledApps()
                }
                _apps.value = loaded
                _hasLoadedOnce.value = true
                loaded
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun queryInstalledApps(): List<InstalledAppInfo> {
        val packages = getInstalledPackagesSafe()
        val storageStatsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appContext.getSystemService(StorageStatsManager::class.java) }.getOrNull()
        } else {
            null
        }
        val selfPkg = appContext.packageName
        val userHandle = Process.myUserHandle()

        val result = ArrayList<InstalledAppInfo>(packages.size)
        for (pkgInfo in packages) {
            val appInfo = pkgInfo.applicationInfo ?: continue
            val pkgName = pkgInfo.packageName ?: continue
            val label = runCatching {
                appInfo.loadLabel(packageManager)?.toString()?.trim()
            }.getOrNull().orEmpty().ifBlank { pkgName }

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            val versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }

            val apkSize = computeApkSizeBytes(appInfo)
            val totalSize = computeTotalSizeBytes(storageStatsManager, appInfo, pkgName, userHandle, apkSize)
            val isLaunchable = runCatching {
                packageManager.getLaunchIntentForPackage(pkgName) != null
            }.getOrDefault(false)

            val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                appInfo.minSdkVersion
            } else {
                0
            }
            val categoryId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appInfo.category
            } else {
                -1
            }

            result.add(
                InstalledAppInfo(
                    packageName = pkgName,
                    appName = label,
                    versionName = versionName,
                    versionCode = versionCode,
                    sizeBytes = totalSize,
                    apkSizeBytes = apkSize,
                    firstInstallTimeMs = pkgInfo.firstInstallTime.coerceAtLeast(0L),
                    lastUpdateTimeMs = pkgInfo.lastUpdateTime.coerceAtLeast(0L),
                    isSystemApp = isSystem,
                    isUpdatedSystemApp = isUpdatedSystem,
                    isEnabled = appInfo.enabled,
                    isLaunchable = isLaunchable,
                    isSelfApp = pkgName == selfPkg,
                    targetSdkVersion = appInfo.targetSdkVersion,
                    minSdkVersion = minSdk,
                    sourceDir = appInfo.publicSourceDir ?: appInfo.sourceDir.orEmpty(),
                    categoryId = categoryId
                )
            )
        }
        return result.sortedWith(
            compareBy<InstalledAppInfo> { it.appName.lowercase() }.thenBy { it.packageName.lowercase() }
        )
    }

    /**
     * Fast installed-app listing optimized for Share pickers: skips expensive per-package
     * StorageStatsManager Binder IPC and GET_META_DATA bundles so hundreds of apps return quickly.
     * Falls back to launcher/intent queries if package visibility returns an empty set.
     */
    suspend fun getShareableAppsFast(forceReload: Boolean = false): List<InstalledAppInfo> {
        if (!forceReload && _apps.value.isNotEmpty()) {
            return _apps.value
        }
        return withContext(Dispatchers.IO) {
            val packages = getInstalledPackagesFast()
            val selfPkg = appContext.packageName
            val seen = LinkedHashSet<String>()
            val result = ArrayList<InstalledAppInfo>(packages.size)

            for (pkgInfo in packages) {
                val appInfo = pkgInfo.applicationInfo ?: continue
                val pkgName = pkgInfo.packageName ?: continue
                if (!seen.add(pkgName)) continue
                result.add(buildFastAppInfo(pkgInfo, appInfo, pkgName, selfPkg))
            }

            // Fallback for Android 11+ restricted visibility where getInstalledPackages may omit entries
            val intentFallback = runCatching {
                val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.queryIntentActivities(
                        launcherIntent,
                        PackageManager.ResolveInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.queryIntentActivities(launcherIntent, 0)
                }
            }.getOrDefault(emptyList())

            for (resolve in intentFallback) {
                val appInfo = resolve.activityInfo?.applicationInfo ?: continue
                val pkgName = appInfo.packageName ?: continue
                if (!seen.add(pkgName)) continue
                val pkgInfo = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        packageManager.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        packageManager.getPackageInfo(pkgName, 0)
                    }
                }.getOrNull()
                if (pkgInfo != null) {
                    result.add(buildFastAppInfo(pkgInfo, appInfo, pkgName, selfPkg))
                } else {
                    val label = runCatching {
                        resolve.loadLabel(packageManager)?.toString()?.trim()
                    }.getOrNull().orEmpty().ifBlank { pkgName }
                    val apkSize = computeApkSizeBytes(appInfo)
                    result.add(
                        InstalledAppInfo(
                            packageName = pkgName,
                            appName = label,
                            versionName = "1.0",
                            versionCode = 0L,
                            sizeBytes = apkSize,
                            apkSizeBytes = apkSize,
                            firstInstallTimeMs = 0L,
                            lastUpdateTimeMs = 0L,
                            isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                            isUpdatedSystemApp = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
                            isEnabled = appInfo.enabled,
                            isLaunchable = true,
                            isSelfApp = pkgName == selfPkg,
                            targetSdkVersion = appInfo.targetSdkVersion,
                            minSdkVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 0,
                            sourceDir = appInfo.publicSourceDir ?: appInfo.sourceDir.orEmpty(),
                            categoryId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) appInfo.category else -1
                        )
                    )
                }
            }

            result.sortedWith(
                compareBy<InstalledAppInfo> { it.isSystemApp }
                    .thenBy { it.appName.lowercase() }
                    .thenBy { it.packageName.lowercase() }
            )
        }
    }

    private fun buildFastAppInfo(
        pkgInfo: PackageInfo,
        appInfo: ApplicationInfo,
        pkgName: String,
        selfPkg: String
    ): InstalledAppInfo {
        val label = runCatching {
            appInfo.loadLabel(packageManager)?.toString()?.trim()
        }.getOrNull().orEmpty().ifBlank { pkgName }
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdatedSystem = (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
        val apkSize = computeApkSizeBytes(appInfo)
        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 0
        val categoryId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) appInfo.category else -1
        return InstalledAppInfo(
            packageName = pkgName,
            appName = label,
            versionName = versionName,
            versionCode = versionCode,
            sizeBytes = apkSize,
            apkSizeBytes = apkSize,
            firstInstallTimeMs = pkgInfo.firstInstallTime.coerceAtLeast(0L),
            lastUpdateTimeMs = pkgInfo.lastUpdateTime.coerceAtLeast(0L),
            isSystemApp = isSystem,
            isUpdatedSystemApp = isUpdatedSystem,
            isEnabled = appInfo.enabled,
            isLaunchable = true,
            isSelfApp = pkgName == selfPkg,
            targetSdkVersion = appInfo.targetSdkVersion,
            minSdkVersion = minSdk,
            sourceDir = appInfo.publicSourceDir ?: appInfo.sourceDir.orEmpty(),
            categoryId = categoryId
        )
    }

    private fun getInstalledPackagesFast(): List<PackageInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstalledPackages(0)
            }
        }.getOrElse { emptyList() }
    }

    private fun getInstalledPackagesSafe(): List<PackageInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_META_DATA.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstalledPackages(PackageManager.GET_META_DATA)
            }
        }.getOrElse { emptyList() }
    }

    private fun computeApkSizeBytes(appInfo: ApplicationInfo): Long {
        val paths = LinkedHashSet<String>()
        appInfo.sourceDir?.takeIf { it.isNotBlank() }?.let { paths.add(it) }
        appInfo.publicSourceDir?.takeIf { it.isNotBlank() }?.let { paths.add(it) }
        appInfo.splitSourceDirs?.forEach { if (!it.isNullOrBlank()) paths.add(it) }
        appInfo.splitPublicSourceDirs?.forEach { if (!it.isNullOrBlank()) paths.add(it) }
        var sum = 0L
        for (path in paths) {
            val file = File(path)
            if (file.exists() && file.isFile) {
                sum += file.length().coerceAtLeast(0L)
            }
        }
        return sum
    }

    private fun computeTotalSizeBytes(
        storageStatsManager: StorageStatsManager?,
        appInfo: ApplicationInfo,
        packageName: String,
        userHandle: android.os.UserHandle,
        fallbackApkSize: Long
    ): Long {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && storageStatsManager != null) {
            val queried = runCatching {
                val stats = storageStatsManager.queryStatsForPackage(
                    appInfo.storageUuid,
                    packageName,
                    userHandle
                )
                (stats.appBytes + stats.dataBytes + stats.cacheBytes).coerceAtLeast(0L)
            }.getOrDefault(0L)
            if (queried > 0L) {
                return maxOf(queried, fallbackApkSize)
            }
        }
        return fallbackApkSize
    }

    suspend fun loadAppIcon(packageName: String): ImageBitmap? {
        iconCache.get(packageName)?.let { return it }
        return withContext(Dispatchers.IO) {
            iconCache.get(packageName)?.let { return@withContext it }
            val drawable = runCatching { packageManager.getApplicationIcon(packageName) }.getOrNull()
                ?: return@withContext null
            val bitmap = drawableToBitmap(drawable, maxSizePx = 128) ?: return@withContext null
            val imageBitmap = bitmap.asImageBitmap()
            iconCache.put(packageName, imageBitmap)
            imageBitmap
        }
    }

    fun getCachedIcon(packageName: String): ImageBitmap? = iconCache.get(packageName)

    fun evictCachedIcon(packageName: String) {
        iconCache.remove(packageName)
    }

    suspend fun loadPermissions(packageName: String): List<InstalledAppPermissionInfo> {
        return withContext(Dispatchers.IO) {
            val pkgInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(
                        packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
                }
            }.getOrNull() ?: return@withContext emptyList()

            val requested = pkgInfo.requestedPermissions ?: return@withContext emptyList()
            val flags = pkgInfo.requestedPermissionsFlags

            requested.mapIndexed { idx, permName ->
                val isGranted = flags != null && idx < flags.size &&
                    (flags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                val permInfo = runCatching {
                    packageManager.getPermissionInfo(permName, 0)
                }.getOrNull()
                val shortName = permName.substringAfterLast('.')
                val label = permInfo?.loadLabel(packageManager)?.toString()?.trim()
                    ?.takeIf { it.isNotBlank() && it != permName }
                    ?: shortName.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                val description = permInfo?.loadDescription(packageManager)?.toString()?.trim().orEmpty()
                val protection = if (permInfo != null) {
                    @Suppress("DEPRECATION")
                    val baseProtection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        permInfo.protection
                    } else {
                        permInfo.protectionLevel and PermissionInfo.PROTECTION_MASK_BASE
                    }
                    baseProtection == PermissionInfo.PROTECTION_DANGEROUS
                } else {
                    false
                }
                InstalledAppPermissionInfo(
                    permissionName = permName,
                    shortName = shortName,
                    label = label,
                    description = description,
                    isGranted = isGranted,
                    isRuntimeDangerous = protection
                )
            }.sortedWith(
                compareByDescending<InstalledAppPermissionInfo> { it.isRuntimeDangerous }
                    .thenByDescending { it.isGranted }
                    .thenBy { it.label.lowercase() }
            )
        }
    }

    fun resolveLaunchIntent(packageName: String): Intent? =
        runCatching { packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()

    fun openApplication(context: Context, app: InstalledAppInfo): Boolean {
        val intent = resolveLaunchIntent(app.packageName) ?: return false
        return launchIntentSafely(context, intent)
    }

    fun openSystemAppInfo(context: Context, packageName: String): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        return launchIntentSafely(context, intent)
    }

    fun requestUninstall(context: Context, app: InstalledAppInfo): Boolean {
        if (!app.canUninstall) return false
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.fromParts("package", app.packageName, null)
        }
        return launchIntentSafely(context, intent)
    }

    /**
     * Resolves an installed application's original APK file (both user-installed and system apps)
     * into a shareable [FileItem] without copying the file into memory or cache.
     * Supports arbitrarily large APKs using 64-bit file sizes and preserves metadata.
     */
    fun toShareableApkFileItem(app: InstalledAppInfo): FileItem? {
        val candidatePaths = LinkedHashSet<String>()
        if (app.sourceDir.isNotBlank()) candidatePaths.add(app.sourceDir)
        runCatching {
            val liveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(
                    app.packageName,
                    PackageManager.ApplicationInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(app.packageName, 0)
            }
            liveInfo.publicSourceDir?.takeIf { it.isNotBlank() }?.let { candidatePaths.add(it) }
            liveInfo.sourceDir?.takeIf { it.isNotBlank() }?.let { candidatePaths.add(it) }
        }
        val apkFile = candidatePaths
            .map { File(it) }
            .firstOrNull { it.exists() && it.isFile && it.canRead() }
            ?: return null

        val safeAppName = LocalShareStorage.sanitizeFileName(app.appName.ifBlank { app.packageName })
        val safeVer = LocalShareStorage.sanitizeFileName(app.versionName.ifBlank { "1.0" })
        val exportName = if (safeAppName.endsWith(".apk", ignoreCase = true)) {
            safeAppName
        } else {
            "${safeAppName}_${safeVer}.apk"
        }
        val modTime = app.lastUpdateTimeMs.takeIf { it > 0L } ?: apkFile.lastModified()
        return FileItem(
            id = "app:${app.packageName}",
            name = exportName,
            path = apkFile.absolutePath,
            sizeBytes = apkFile.length().coerceAtLeast(0L),
            modifiedTime = modTime,
            isDirectory = false,
            extension = "apk",
            category = FileCategory.APK,
            mimeType = "application/vnd.android.package-archive",
            parentDirectory = apkFile.parent.orEmpty()
        )
    }

    fun createShareAppIntent(app: InstalledAppInfo, formattedSize: String, shareSubject: String, shareBody: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, shareSubject)
            putExtra(Intent.EXTRA_TEXT, shareBody)
        }
        return Intent.createChooser(sendIntent, shareSubject)
    }

    fun launchIntentSafely(context: Context, intent: Intent): Boolean {
        return runCatching {
            val launchIntent = Intent(intent)
            if (context !is android.app.Activity) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    fun registerPackageReceiver(context: Context, onPackageChanged: (String?) -> Unit): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val pkg = intent?.data?.schemeSpecificPart
                if (!pkg.isNullOrBlank()) {
                    evictCachedIcon(pkg)
                }
                onPackageChanged(pkg)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        return receiver
    }

    private fun drawableToBitmap(drawable: Drawable, maxSizePx: Int): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            if (src.width <= maxSizePx && src.height <= maxSizePx) {
                return src
            }
            val scale = maxSizePx.toFloat() / maxOf(src.width, src.height).coerceAtLeast(1)
            val w = (src.width * scale).toInt().coerceAtLeast(1)
            val h = (src.height * scale).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(src, w, h, true)
        }
        val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(maxSizePx) ?: maxSizePx
        val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(maxSizePx) ?: maxSizePx
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    companion object {
        @Volatile
        private var INSTANCE: InstalledAppsRepository? = null

        fun getInstance(context: Context): InstalledAppsRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: InstalledAppsRepository(context).also { INSTANCE = it }
            }
        }
    }
}
