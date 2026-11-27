package ai.voxa.compass.service

class NotFoundException(message: String) : RuntimeException(message)

class UnsupportedFileTypeException(message: String) : RuntimeException(message)

/** The file cannot be processed however often it is retried; the message is shown to Admin. */
class UnprocessableFileException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
