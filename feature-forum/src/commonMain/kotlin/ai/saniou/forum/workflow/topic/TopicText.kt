package ai.saniou.forum.workflow.topic

import org.jetbrains.compose.resources.getString
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.s_0e055beabc
import thread.feature_forum.generated.resources.s_43b4a10a57

/** Localized copy used by Topic state holders; a port so holders stay JVM-testable. */
interface TopicText {
    suspend fun missingChannelDetail(): String
    suspend fun actionFailed(error: String): String
}

/** Compose-resources implementation of [TopicText]. */
internal object DefaultTopicText : TopicText {
    override suspend fun missingChannelDetail(): String =
        getString(Res.string.s_43b4a10a57)

    override suspend fun actionFailed(error: String): String =
        getString(Res.string.s_0e055beabc, error)
}