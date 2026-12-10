package ai.saniou.thread.feature.wiring

import ai.saniou.thread.domain.channels.ChannelAutoSignSettings
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.source.ChannelTopicSort
import ai.saniou.thread.feature.channels.ChannelPreferences

/**
 * The channel page's local pin/sort store.
 *
 * Kept out of [DomainChannelDependencies] because the write contract is the whole point of
 * D1: a pin that flips on screen and is silently lost on restart is a lie, so both writes
 * answer a [Result] that says whether the value really landed.
 *
 * Serialization is one line per entry, so a preference is greppable in the settings file and a
 * corrupt line is skipped instead of discarding the whole set.
 */
internal object ChannelPreferencesStore {

    suspend fun read(store: SettingsRepository?, sourceId: String): ChannelPreferences {
        if (store == null) return ChannelPreferences()
        val sorts = runCatching { store.getValue<String>(sortsKey(sourceId)) }.getOrNull()
        val pins = runCatching { store.getValue<String>(pinsKey(sourceId)) }.getOrNull()
        val favorites = runCatching { store.getValue<String>(favoritesKey(sourceId)) }.getOrNull()
        val autoSign = runCatching {
            store.getValue<Boolean>(ChannelAutoSignSettings.ENABLED_KEY)
        }.getOrNull() == true
        return ChannelPreferences(
            pinnedChannelIds = pins.decodeLines().filter(String::isNotBlank).toSet(),
            favoriteChannelIds = favorites.decodeLines().filter(String::isNotBlank).distinct(),
            sorts = sorts.decodeLines().mapNotNull { line ->
                val separator = line.indexOf('\t')
                if (separator <= 0) return@mapNotNull null
                val channelId = line.substring(0, separator)
                val name = line.substring(separator + 1)
                val sort = ChannelTopicSort.entries.firstOrNull { it.name == name }
                    ?: return@mapNotNull null
                channelId to sort
            }.toMap(),
            autoSignEnabled = autoSign,
        )
    }

    /** Rewrites one forum's ordering; a failure is reported, never swallowed. */
    suspend fun saveSort(
        store: SettingsRepository?,
        sourceId: String,
        channelId: String,
        sort: ChannelTopicSort,
    ): Result<Unit> {
        if (store == null) {
            return Result.failure(IllegalStateException("当前宿主没有设置存储，排序未保存"))
        }
        return write("排序未保存") {
            val current = runCatching { store.getValue<String>(sortsKey(sourceId)) }
                .getOrNull().decodeLines().filter(String::isNotBlank).toMutableList()
            current.removeAll { it.substringBefore('\t') == channelId }
            current.add("$channelId\t${sort.name}")
            store.saveValue(sortsKey(sourceId), current.joinToString("\n"))
        }
    }

    /** Adds/removes one forum's pin; a failure is reported, never swallowed. */
    suspend fun savePin(
        store: SettingsRepository?,
        sourceId: String,
        channelId: String,
        pinned: Boolean,
    ): Result<Unit> {
        if (store == null) {
            return Result.failure(IllegalStateException("当前宿主没有设置存储，置顶未保存"))
        }
        return write("置顶未保存") {
            val current = runCatching { store.getValue<String>(pinsKey(sourceId)) }
                .getOrNull().decodeLines().filter(String::isNotBlank).toMutableSet()
            if (pinned) current.add(channelId) else current.remove(channelId)
            store.saveValue(pinsKey(sourceId), current.joinToString("\n"))
        }
    }

    /** Writes the same key the background `ChannelAutoSign` worker reads. */
    suspend fun saveAutoSign(
        store: SettingsRepository?,
        enabled: Boolean,
    ): Result<Unit> {
        if (store == null) {
            return Result.failure(IllegalStateException("当前宿主没有设置存储，自动签到未保存"))
        }
        return write("自动签到未保存") {
            store.saveValue(ChannelAutoSignSettings.ENABLED_KEY, enabled)
        }
    }

    /** Adds/removes one locally favorite board; a failure is reported, never swallowed. */
    suspend fun saveFavorite(
        store: SettingsRepository?,
        sourceId: String,
        channelId: String,
        favorite: Boolean,
    ): Result<Unit> {
        if (store == null) {
            return Result.failure(IllegalStateException("当前宿主没有设置存储，关注未保存"))
        }
        return write("关注未保存") {
            val current = runCatching { store.getValue<String>(favoritesKey(sourceId)) }
                .getOrNull().decodeLines().filter(String::isNotBlank).distinct().toMutableList()
            if (favorite) {
                if (channelId !in current) current.add(channelId)
            } else {
                current.remove(channelId)
            }
            store.saveValue(favoritesKey(sourceId), current.joinToString("\n"))
        }
    }

    /** Moves one favorite one step inside the reader's own order. */
    suspend fun moveFavorite(
        store: SettingsRepository?,
        sourceId: String,
        channelId: String,
        up: Boolean,
    ): Result<Unit> {
        if (store == null) {
            return Result.failure(IllegalStateException("当前宿主没有设置存储，关注顺序未保存"))
        }
        return write("关注顺序未保存") {
            val current = runCatching { store.getValue<String>(favoritesKey(sourceId)) }
                .getOrNull().decodeLines().filter(String::isNotBlank).distinct().toMutableList()
            val index = current.indexOf(channelId)
            require(index >= 0) { "该板块不在我的关注里" }
            val target = if (up) index - 1 else index + 1
            require(target in current.indices) { "已经到边界" }
            val moved = current.removeAt(index)
            current.add(target, moved)
            store.saveValue(favoritesKey(sourceId), current.joinToString("\n"))
        }
    }

    fun sortsKey(sourceId: String): String = "v2.channel.sorts.$sourceId"

    fun pinsKey(sourceId: String): String = "v2.channel.pinned.$sourceId"

    fun favoritesKey(sourceId: String): String = "v2.channel.favorites.$sourceId"

    /** One write, one message: the label says which preference and the cause is kept. */
    private inline fun write(label: String, block: () -> Unit): Result<Unit> = runCatching {
        block()
    }.fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { error ->
            Result.failure(IllegalStateException("$label：${error.message ?: "写入失败"}", error))
        },
    )
}

internal fun String?.decodeLines(): List<String> =
    this?.takeIf(String::isNotBlank)?.split('\n') ?: emptyList()
