package compass.domain

/** A rule of the current state forbids the request; clients tell the cases apart by [code]. */
class StateConflict(val code: Code, message: String) : IllegalStateException(message) {
    enum class Code {
        ROLLOUT_IN_PROGRESS,
        PUBLISH_IN_PROGRESS,
        NO_DRAFT,
        DRAFT_CHANGED,
        BLOCKED_FILES,
        FILES_NOT_PROCESSED,
        GAP_FIX_REQUIRED,
        NO_PREVIOUS_CONTACT,
        SITUATION_DONE,
        SITUATION_OPEN,
        SETUP_REQUIRED,
    }
}

/** Like [check], for rules a client can break: fails with a [StateConflict] carrying [code]. */
inline fun checkState(value: Boolean, code: StateConflict.Code, message: () -> String) {
    if (!value) throw StateConflict(code, message())
}
