package ai.voxa.compass.service

import ai.voxa.compass.domain.policy.RejectionReason

class NotFoundException(message: String) : RuntimeException(message)

/** An upload failed the file checks; it was not stored. */
class FileRejectedException(val reason: RejectionReason) : RuntimeException("The file was not accepted: $reason")

/** The file cannot be processed however often it is retried; the message is shown to Admin. */
class UnprocessableFileException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** The caller is signed in but may not use this part of the product (e.g. not a manager of the company). */
class ForbiddenException(message: String) : RuntimeException(message)
