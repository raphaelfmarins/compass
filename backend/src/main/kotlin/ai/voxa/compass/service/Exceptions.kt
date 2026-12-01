package ai.voxa.compass.service

import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.domain.policy.RejectionReason

class NotFoundException(message: String) : RuntimeException(message)

/** An upload failed the file checks; it was not stored. */
class FileRejectedException(val reason: RejectionReason) : RuntimeException("The file was not accepted: $reason")

/** The file cannot be processed however often it is retried. */
class UnprocessableFileException(val reason: FailureReason, cause: Throwable? = null) : RuntimeException(reason.name, cause)

/** The publish workflow could not be started (Temporal unreachable); the draft is left as it was, so publishing can be retried. */
class PublishUnavailableException(cause: Throwable) : RuntimeException("The publish could not start", cause)

/** The caller is signed in but may not use this part of the product (e.g. not a manager of the company). */
class ForbiddenException(message: String) : RuntimeException(message)

/** The company's directory could not be read (Google unreachable, key or admin subject not set or rejected). */
class DirectoryUnavailableException(val companyId: String, cause: Throwable) : RuntimeException("The directory is unavailable", cause) {
    /** Why the directory secret was rejected, safe to log; null for other causes, whose messages may carry data. */
    val secretProblem: String? get() = (cause as? InvalidDirectorySecretException)?.message
}

/** The customer's directory secret is malformed; the message names the problem, never the secret's content. */
class InvalidDirectorySecretException(problem: String) : IllegalStateException("The directory secret $problem")
