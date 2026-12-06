package ai.saniou.thread.domain.model.update

/**
 * How the app behaves about new releases.
 *
 * [Auto] and [Check] differ only in whether the package is downloaded without asking; both
 * still need the user to start the install, because a silent install is not something a
 * desktop app can do without an elevated helper.
 *
 * The default is [Check]: checking is one small request to a public API and it is the only
 * way a user learns a fix exists. [Never] exists because that request is still a request to a
 * third party, and some users do not want it.
 */
enum class UpdatePolicy(val label: String, val description: String) {
    Auto(
        label = "自动更新",
        description = "启动时检查，有新版本时在后台下载，完成后提示安装",
    ),
    Check(
        label = "自动检查",
        description = "启动时检查，有新版本时提示",
    ),
    Never(
        label = "永不检查",
        description = "只在关于页手动检查",
    ),
    ;

    companion object {
        val Default: UpdatePolicy = Check

        /** Unknown or absent storage value falls back to [Default] instead of crashing. */
        fun fromKey(key: String?): UpdatePolicy =
            entries.firstOrNull { it.name.equals(key?.trim(), ignoreCase = true) } ?: Default
    }
}

/** A release as the update endpoint reports it. */
data class UpdateRelease(
    /** Version without a leading `v`, e.g. `0.57.0`. */
    val version: String,
    /** Release notes, markdown. Empty when the release has no body. */
    val notes: String,
    /** Direct download for the platform's package, when the release publishes one. */
    val downloadUrl: String?,
    /** Page a human can open when no direct download exists. */
    val pageUrl: String,
    val publishedAtMillis: Long? = null,
    /** Size in bytes when the release asset reports it. */
    val downloadBytes: Long? = null,
)

/** Outcome of one check. */
sealed interface UpdateCheckResult {
    /** The installed build is the newest known one. */
    data class UpToDate(val currentVersion: String) : UpdateCheckResult

    data class Available(val currentVersion: String, val release: UpdateRelease) : UpdateCheckResult

    /** The check could not run; [message] is user-facing. */
    data class Failed(val message: String) : UpdateCheckResult
}

/** Download progress for a package being fetched. */
data class UpdateDownload(
    val version: String,
    val receivedBytes: Long,
    val totalBytes: Long?,
) {
    /** `0f..1f`, or `null` while the server has not reported a length. */
    val fraction: Float?
        get() = totalBytes?.takeIf { it > 0 }?.let { (receivedBytes.toFloat() / it).coerceIn(0f, 1f) }
}

/**
 * Compares two dotted version strings numerically.
 *
 * Numeric comparison per segment, not lexicographic: `0.10.0` is newer than `0.9.0`, and a
 * string comparison gets that backwards. A pre-release suffix (`-beta1`) sorts below its
 * release, which is what makes an installed beta newer than the previous stable.
 */
fun compareVersions(left: String, right: String): Int {
    val a = splitVersion(left)
    val b = splitVersion(right)
    val size = maxOf(a.numbers.size, b.numbers.size)
    for (index in 0 until size) {
        val l = a.numbers.getOrElse(index) { 0 }
        val r = b.numbers.getOrElse(index) { 0 }
        if (l != r) return l.compareTo(r)
    }
    // Equal numbers: a release beats its own pre-releases.
    return when {
        a.preRelease == null && b.preRelease == null -> 0
        a.preRelease == null -> 1
        b.preRelease == null -> -1
        else -> a.preRelease.compareTo(b.preRelease)
    }
}

private data class ParsedVersion(val numbers: List<Long>, val preRelease: String?)

private fun splitVersion(raw: String): ParsedVersion {
    val trimmed = raw.trim().removePrefix("v").removePrefix("V")
    val (core, pre) = trimmed.split('-', limit = 2).let { it.first() to it.getOrNull(1) }
    return ParsedVersion(
        numbers = core.split('.').map { segment ->
            // `0.57.0+build` and `1.0rc1` must not throw: take the leading digits.
            segment.takeWhile(Char::isDigit).toLongOrNull() ?: 0L
        },
        preRelease = pre,
    )
}
