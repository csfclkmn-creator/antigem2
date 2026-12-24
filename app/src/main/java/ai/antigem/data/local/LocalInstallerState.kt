package ai.antigem.data.local

sealed class LocalInstallerState {
    object Idle : LocalInstallerState()

    data class Packages(
        val tag: String,
        val selected: Set<TermuxTool> = TermuxTool.recommended,
        val step: PackageStep? = null,
        val error: String? = null,
        val retry: Boolean = false
    ) : LocalInstallerState() {
        val running get() = step != null && error == null
    }

    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val progressFraction: Float,
        val speedText: String,
        val currentPackageName: String
    ) : LocalInstallerState()

    data class Extracting(
        val extractedFilesCount: Int,
        val totalFilesEstimate: Int,
        val progressFraction: Float,
        val currentFileName: String
    ) : LocalInstallerState()

    data class Configuring(
        val stepDescription: String,
        val progressFraction: Float
    ) : LocalInstallerState()

    data class Verifying(
        val testName: String
    ) : LocalInstallerState()

    data class Success(
        val message: String,
        val prefixPath: String,
        val totalDiskUsageFormatted: String
    ) : LocalInstallerState()

    data class Error(
        val errorMessage: String,
        val canRetry: Boolean = true
    ) : LocalInstallerState()
}

