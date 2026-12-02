package ai.saniou.forum.workflow.user

/**
 * Resolves the logical [UserDetailMessage] to the copy the snackbar shows.
 *
 * The literals are the exact strings the pre-refactor ViewModel produced; they were not part
 * of the resource catalogue before and are kept verbatim so behavior does not change.
 */
fun UserDetailMessage.text(): String = when (this) {
    is UserDetailMessage.Text -> text
    UserDetailMessage.NickNameRequired -> "昵称不能为空"
    UserDetailMessage.PortraitEmpty -> "头像图片不能为空"
    UserDetailMessage.PortraitTooLarge -> "头像不能超过 5 MB"
    UserDetailMessage.PortraitNotSelected -> "请先选择头像图片"
}
