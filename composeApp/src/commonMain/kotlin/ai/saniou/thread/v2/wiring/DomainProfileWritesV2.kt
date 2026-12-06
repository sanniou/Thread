package ai.saniou.thread.v2.wiring

import ai.saniou.forum.workflow.post.AttachmentPicker
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserRelationConnector
import ai.saniou.thread.v2.profile.PROFILE_AVATAR_MAX_BYTES_V2
import ai.saniou.thread.v2.profile.PROFILE_INTRO_MAX_V2
import ai.saniou.thread.v2.profile.PROFILE_NICKNAME_MAX_V2
import ai.saniou.thread.v2.profile.ProfileUnsupportedExceptionV2
import kotlinx.coroutines.CancellationException

/** Profile writes: the validation the server would otherwise reject, before the request. */

internal suspend fun profileUpdateProfile(
    relation: UserRelationConnector,
    nickname: String,
    intro: String,
    sex: Int?,
    birthdayTimeSec: Long?,
): Result<Unit> {
    val trimmedNickname = nickname.trim()
    if (trimmedNickname.isEmpty()) {
        return Result.failure(IllegalArgumentException("昵称不能为空"))
    }
    if (trimmedNickname.length > PROFILE_NICKNAME_MAX_V2) {
        return Result.failure(
            IllegalArgumentException("昵称最多 $PROFILE_NICKNAME_MAX_V2 个字符"),
        )
    }
    val trimmedIntro = intro.trim()
    if (trimmedIntro.length > PROFILE_INTRO_MAX_V2) {
        return Result.failure(
            IllegalArgumentException("简介最多 $PROFILE_INTRO_MAX_V2 个字符"),
        )
    }
    if (sex != null && sex !in 0..2) {
        return Result.failure(IllegalArgumentException("性别取值无效"))
    }
    if (birthdayTimeSec != null && birthdayTimeSec < 0L) {
        return Result.failure(IllegalArgumentException("生日时间无效"))
    }
    val request = ProfileEditRequest(
        nickName = trimmedNickname,
        intro = trimmedIntro,
        sex = sex ?: 0,
        birthdayTimeSec = birthdayTimeSec ?: 0L,
    )
    return try {
        relation.updateProfile(request).map { Unit }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }
}

internal suspend fun profileUploadAvatar(
    relation: UserRelationConnector,
    attachmentPicker: AttachmentPicker?,
): Result<String?> {
    val picker = attachmentPicker
        ?: return Result.failure(ProfileUnsupportedExceptionV2("当前平台未提供图片选择器"))
    val attachment = try {
        picker.pickImage()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        return Result.failure(error)
    } ?: return Result.success(null)

    if (attachment.bytes.isEmpty()) {
        return Result.failure(IllegalArgumentException("选择的图片为空"))
    }
    if (attachment.bytes.size > PROFILE_AVATAR_MAX_BYTES_V2) {
        return Result.failure(IllegalArgumentException("头像图片不能超过 10 MiB"))
    }
    return try {
        relation.uploadPortrait(
            fileName = attachment.fileName,
            bytes = attachment.bytes,
            contentType = attachment.contentType,
        ).map { url -> url.takeIf { it.isNotBlank() } }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }
}
