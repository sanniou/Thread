package ai.saniou.thread.data.mapper

import ai.saniou.thread.data.source.discourse.remote.dto.DiscourseCategory
import ai.saniou.thread.db.table.forum.ChannelQueries
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.db.table.forum.Channel as EntityChannel

fun EntityChannel.toDomain(channelQueries: ChannelQueries): Channel {
    return Channel(
        id = id,
        name = name,
        displayName = displayName,
        description = description,
        descriptionText = descriptionText,
        groupId = fGroup,
        groupName = channelQueries.getChannelCategory(sourceId, fGroup).executeAsOneOrNull()?.name
            ?: fGroup,
        sourceName = sourceId,
        sourceId = sourceId,
        sort = sort,
        tag = null, // Not in DB
        topicCount = topicCount,
        postCount = postCount,
        autoDelete = autoDelete,
        interval = interval,
        safeMode = safeMode,
        parentId = parentId,
        color = color,
        textColor = textColor,
        icon = icon,
        emoji = emoji,
        styleType = styleType,
        listViewStyle = listViewStyle,
        logoUrl = logoUrl,
        bannerUrl = bannerUrl,
        slug = slug,
        canCreateTopic = canCreateTopic?.let { it == 1L }, // Correct mapping
        children = emptyList() // Database entities are flat
    )
}

fun Channel.toEntity(): EntityChannel {
    return EntityChannel(
        id = id,
        sourceId = sourceId,
        fGroup = groupId,
        sort = sort,
        name = name,
        displayName = displayName,
        description = description,
        descriptionText = descriptionText,
        interval = interval,
        safeMode = safeMode,
        autoDelete = autoDelete,
        topicCount = topicCount,
        postCount = postCount,
        permissionLevel = null, // Not in Domain
        forumFuseId = null, // Not in Domain
        status = "active", // Default
        parentId = parentId,
        color = color,
        textColor = textColor,
        icon = icon,
        emoji = emoji,
        styleType = styleType,
        listViewStyle = listViewStyle,
        logoUrl = logoUrl,
        bannerUrl = bannerUrl,
        slug = slug,
        canCreateTopic = if (canCreateTopic == true) 1L else 0L
    )
}

fun DiscourseCategory.toDomainTree(sourceId: String, groupLabel: String = "Discourse"): Channel {
    val children = subcategoryList?.map { it.toDomainTree(sourceId, groupLabel) } ?: emptyList()

    return Channel(
        id = id.toString(),
        name = name,
        displayName = name,
        description = description ?: "",
        descriptionText = descriptionText,
        groupId = "discourse_group", // Unified group ID for Discourse
        groupName = groupLabel,
        sourceName = groupLabel,
        sourceId = sourceId,
        sort = position?.toLong(),
        tag = null,
        topicCount = topicCount.toLong(),
        postCount = postCount.toLong(),
        autoDelete = null,
        interval = null,
        safeMode = if (readRestricted) "restricted" else "public",
        parentId = parentCategoryId?.toString(),
        color = color,
        textColor = textColor,
        icon = icon,
        emoji = emoji,
        styleType = styleType,
        listViewStyle = subcategoryListStyle,
        logoUrl = uploadedLogo?.url ?: uploadedLogoDark?.url,
        bannerUrl = uploadedBackground?.url ?: uploadedBackgroundDark?.url,
        slug = slug,
        canCreateTopic = null, // From API response (needed to pass down?)
        children = children,
        // Discourse category notification level: >= 2 means tracking/watching.
        isFollowed = notificationLevel?.let { it >= 2 },
    )
}

fun Channel.flatten(): List<Channel> {
    return listOf(this) + children.flatMap { it.flatten() }
}
