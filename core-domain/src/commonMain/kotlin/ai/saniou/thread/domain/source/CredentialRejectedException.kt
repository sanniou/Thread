package ai.saniou.thread.domain.source

/**
 * The server that issued a stored credential refused it.
 *
 * Deliberately its own type: a login repository also fails on network and parse errors, and
 * callers must be able to tell "the server says this credential is dead" (mark the account
 * expired, ask for a re-login) from "the request never landed" (retry later, leave the account
 * alone). Message is the source's own words when it has any.
 */
class CredentialRejectedException(
    val sourceId: String,
    message: String,
) : IllegalStateException(message)
