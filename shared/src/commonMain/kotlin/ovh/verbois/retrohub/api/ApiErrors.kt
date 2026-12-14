package ovh.verbois.retrohub.api

/**
 * API errors, already turned into situations the app knows how to handle.
 * Messages are either the server's (localized through `Accept-Language`, ready to display) or app texts
 * resolved from the string resources where the error is raised; the English defaults below only cover
 * errors created outside a coroutine, such as tests.
 */
sealed class ApiException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** Missing, invalid or revoked token, or wrong credentials. */
    class Unauthorized(message: String) : ApiException(message)

    /** Server under maintenance (503): try again after [retryAfterSeconds]. */
    class Maintenance(val retryAfterSeconds: Long, message: String = "The server is under maintenance. Syncing will resume on its own.") :
        ApiException(message)

    /** Save revision conflict (409 with current_revision). */
    class SaveConflict(val currentRevision: Int, message: String) : ApiException(message)

    /** Network unavailable, server unreachable or response cut short. */
    class Offline(cause: Throwable? = null, message: String = "Server unreachable. Check your connection; your games stay playable offline.") :
        ApiException(message, cause)

    /** A server was found, but its API version is unknown or it is not RetroHub. */
    class UnsupportedServer(message: String) : ApiException(message)

    /** Any other error response, with the server's message. */
    class Http(val status: Int, message: String, val retryAfterSeconds: Long? = null) : ApiException(message)
}

val ApiException.isNotFound: Boolean get() = this is ApiException.Http && status == 404
