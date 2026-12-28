package com.erbws.respreviewdeveco.utils

import com.intellij.openapi.application.PathManager
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

data class SdkResourcePaths(
    val fontFile: Path,
    val resourcesFile: Path?,
    val resourcesRoot: Path? = null,
)

/**
 * Locates shared DevEco Studio SDK previewer resources:
 * - `HMSymbolVF.ttf` (for `sys.symbol.*`)
 * - `resources.txt` (for `sys.symbol.*` and `sys.color.*`)
 */
object SdkResourceLocator {
    private const val FONT_RELATIVE_PATH = "openharmony/previewer/common/bin/fonts/HMSymbolVF.ttf"
    private const val RESOURCES_DIR_RELATIVE_PATH = "openharmony/previewer/common/resources"
    private const val RESOURCES_RELATIVE_PATH = "openharmony/previewer/common/resources/entry/resources.txt"

    fun locate(): SdkResourcePaths? {
        for (sdkRoot in candidateSdkRoots()) {
            val font = sdkRoot.resolve(FONT_RELATIVE_PATH)
            if (Files.isRegularFile(font)) {
                val resourcesRoot = sdkRoot.resolve(RESOURCES_DIR_RELATIVE_PATH)
                    .takeIf { Files.isDirectory(it) }
                val resources = sdkRoot.resolve(RESOURCES_RELATIVE_PATH)
                    .takeIf { Files.isRegularFile(it) }
                return SdkResourcePaths(
                    fontFile = font,
                    resourcesFile = resources,
                    resourcesRoot = resourcesRoot,
                )
            }
        }
        return null
    }

    internal fun candidateSdkRoots(): List<Path> {
        val roots = LinkedHashSet<Path>()

        // 1. Running inside DevEco Studio
        runCatching {
            val home = Paths.get(PathManager.getHomePath())
            roots.add(home.resolve("sdk/default"))
            roots.add(home.resolve("sdk"))
        }

        // 2. Explicit SDK environment variables
        listOf("DEVECO_SDK_HOME", "HOS_SDK_HOME", "OHOS_SDK_HOME").forEach { envName ->
            System.getenv(envName)?.takeIf { it.isNotBlank() }?.let { raw ->
                val p = Paths.get(raw)
                roots.add(p.resolve("default"))
                roots.add(p)
            }
        }

        // 3. Standard installation locations across OSes
        val osName = System.getProperty("os.name").orEmpty().lowercase()
        when {
            osName.contains("mac") -> {
                roots.add(Paths.get("/Applications/DevEco-Studio.app/Contents/sdk/default"))
                System.getProperty("user.home")?.let { home ->
                    roots.add(Paths.get(home, "Applications/DevEco-Studio.app/Contents/sdk/default"))
                }
            }
            osName.contains("win") -> {
                listOf(
                    "C:\\Program Files\\Huawei\\DevEco Studio\\sdk\\default",
                    "D:\\Program Files\\Huawei\\DevEco Studio\\sdk\\default",
                ).forEach {
                    roots.add(Paths.get(it))
                }
                System.getenv("LOCALAPPDATA")?.let { localAppData ->
                    roots.add(Paths.get(localAppData, "Huawei\\Sdk"))
                }
            }
            else -> {
                System.getProperty("user.home")?.let { home ->
                    roots.add(Paths.get(home, "DevEco-Studio/sdk/default"))
                    roots.add(Paths.get(home, "Huawei/Sdk"))
                }
            }
        }

        return roots.toList()
    }
}
