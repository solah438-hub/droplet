package com.eclipsevault.droplet.core.torrent

enum class TorrentState(val label: String) {
    DOWNLOADING("Downloading"),
    SEEDING("Seeding"),
    PAUSED("Paused"),
    CHECKING("Checking"),
    METADATA("Fetching metadata"),
    QUEUED("Queued"),
    FINISHED("Completed"),
    ERROR("Error"),
    ALLOCATING("Allocating")
}

enum class FilePriorityLevel(val label: String, val weight: Int) {
    IGNORE("Skip", 0),
    LOW("Low", 1),
    NORMAL("Normal", 4),
    HIGH("High", 7)
}

enum class TorrentFilter(val label: String) {
    ALL("All"),
    DOWNLOADING("Downloading"),
    SEEDING("Seeding"),
    QUEUED("Queued"),
    PAUSED("Paused"),
    ERROR("Error")
}

enum class TorrentSort(val label: String) {
    QUEUE_POSITION("Queue order"),
    DATE_ADDED("Date added"),
    NAME("Name"),
    PROGRESS("Progress"),
    SIZE("Size"),
    DOWNLOAD_SPEED("Download speed"),
    UPLOAD_SPEED("Upload speed")
}

data class TorrentItemUi(
    val infoHash: String,
    val name: String,
    val state: TorrentState,
    val progress: Float,
    val totalSizeBytes: Long,
    val downloadedBytes: Long,
    val uploadedBytes: Long,
    val downloadSpeedBytes: Long,
    val uploadSpeedBytes: Long,
    val etaSeconds: Long,
    val connectedSeeds: Int,
    val totalSeeds: Int,
    val connectedPeers: Int,
    val totalPeers: Int,
    val ratio: Float,
    val addedAtMillis: Long,
    val savePath: String,
    val sequential: Boolean,
    val firstLastPiecePriority: Boolean,
    val errorMessage: String? = null,
    val queuePosition: Int = -1,
    val category: String = "",
    val forceStart: Boolean = false,
    val superSeeding: Boolean = false,
    val seedingTimeSeconds: Long = 0L
)

data class SpeedSample(
    val timestampMillis: Long,
    val downloadBytesPerSec: Long,
    val uploadBytesPerSec: Long
)

data class TorrentFileItem(
    val index: Int,
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val downloadedBytes: Long,
    val priority: FilePriorityLevel
)

data class TorrentTrackerItem(
    val url: String,
    val tier: Int,
    val statusText: String,
    val seeders: Int,
    val leechers: Int,
    val fails: Int,
    val isWorking: Boolean
)

data class TorrentPeerItem(
    val ip: String,
    val port: Int,
    val client: String,
    val downSpeedBytes: Long,
    val upSpeedBytes: Long,
    val progress: Float,
    val sourceText: String,
    val isUtp: Boolean,
    val isEncrypted: Boolean
)

data class TorrentDetailsUi(
    val summary: TorrentItemUi,
    val magnetUri: String,
    val comment: String,
    val createdBy: String,
    val creationDateMillis: Long,
    val pieceLengthBytes: Int,
    val totalPieces: Int,
    val completedPieces: Int,
    val wastedBytes: Long,
    val activeTimeSeconds: Long,
    val seedingTimeSeconds: Long,
    val availability: Float,
    val downloadLimitKiB: Int,
    val uploadLimitKiB: Int,
    val files: List<TorrentFileItem>,
    val trackers: List<TorrentTrackerItem>,
    val peers: List<TorrentPeerItem>,
    val pieceCompletion: List<Boolean>,
    val pieceAvailability: List<Int> = emptyList(),
    val speedHistory: List<SpeedSample>,
    val safExportPending: Boolean = false
)

data class ParsedTorrentFilePreview(
    val name: String,
    val infoHash: String,
    val totalSizeBytes: Long,
    val comment: String,
    val creator: String,
    val pieceSizeBytes: Int,
    val files: List<TorrentFileItem>,
    val rawBytes: ByteArray,
    val isStagedMagnet: Boolean = false,
    val magnetUri: String = ""
)

data class SessionStatsUi(
    val isRunning: Boolean = false,
    val downloadRateBytes: Long = 0L,
    val uploadRateBytes: Long = 0L,
    val dhtNodes: Long = 0L,
    val isListening: Boolean = false,
    val listenPort: Int = 0,
    val activeCount: Int = 0,
    val downloadingCount: Int = 0,
    val pausedCount: Int = 0,
    val avgDownloadProgressPct: Int = 0,
    val downloadLimitKiB: Int = 0,
    val uploadLimitKiB: Int = 0,
    val pausedByRuleReason: String? = null,
    val engineError: String? = null,
    val primaryActiveHash: String? = null,
    val activeTransferSummary: String = "",
    val sessionTrafficBytes: Long = 0L,
    val sessionGeneration: Long = 0L,
    val sessionDownloadedBytes: Long = 0L,
    val sessionUploadedBytes: Long = 0L
)

data class StorageOperationUi(val label: String, val progress: Float? = null)

data class TorrentQueueSnapshot(
    val queuePosition: Int,
    val filePriorities: List<Int>,
    val magnetUri: String,
    val torrentBytes: ByteArray?
)

data class CreateTorrentRequest(
    val sourceDirOrFile: java.io.File,
    val outputTorrentFile: java.io.File,
    val trackers: List<String>,
    val webSeeds: List<String>,
    val comment: String,
    val pieceSizeBytes: Int, // 0 = auto
    val isPrivate: Boolean,
    val seedAfterCreate: Boolean
)
