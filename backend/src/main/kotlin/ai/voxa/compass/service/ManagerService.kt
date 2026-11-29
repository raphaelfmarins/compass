package ai.voxa.compass.service

import ai.voxa.compass.domain.StateConflict
import ai.voxa.compass.domain.checkState
import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.access.Manager
import ai.voxa.compass.repository.ManagerAccessRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.security.MessageDigest

/** The signed-in manager: profile, Welcome and Preferences. Access follows the enabled manager groups. */
@Service
class ManagerService(private val repository: ManagerAccessRepository) {
    @Transactional(readOnly = true)
    fun me(companyId: String, email: String): Manager =
        repository.load(companyId).manager(email)?.takeIf { it.canSignIn } ?: throw ForbiddenException("Not a manager of this company")

    /** Saves language and location; the first save completes Welcome (INVITED becomes ACTIVE). */
    @Transactional
    fun updatePreferences(companyId: String, email: String, language: Language, location: HomeLocation): Manager {
        val access = repository.loadForUpdate(companyId)
        val manager = access.manager(email)?.takeIf { it.canSignIn } ?: throw ForbiddenException("Not a manager of this company")
        manager.updatePreferences(language, location)
        repository.save(access)
        return manager
    }

    /** A manager who finished Welcome, as the answer pipeline needs their language and location. */
    @Transactional(readOnly = true)
    fun onboarded(companyId: String, email: String): Manager =
        me(companyId, email).also { checkState(it.language != null && it.homeLocation != null, StateConflict.Code.SETUP_REQUIRED) { "Set your language and location first" } }

    companion object {
        /** The opaque owner of a manager's situations, also used to count distinct managers in Insights. */
        fun ownerHash(companyId: String, email: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest("$companyId:${email.trim().lowercase()}".toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}
