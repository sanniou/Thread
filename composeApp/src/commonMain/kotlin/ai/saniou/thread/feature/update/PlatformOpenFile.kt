package ai.saniou.thread.feature.update

/**
 * The platform's "open this file with the system handler" action, or `null` where there is
 * none.
 *
 * `null` is a real answer, not a failure: the update sheet hides 打开安装包 on a platform that
 * cannot open one, instead of showing a button that always errors. Desktop implements it with
 * `Desktop.getDesktop().open`; a target without a file manager keeps `null`.
 */
expect fun platformOpenFile(): (suspend (String) -> Result<String>)?
