package ai.voxa.compass.repository

import ai.voxa.compass.domain.access.isEmail
import ai.voxa.compass.service.InvalidDirectorySecretException
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/**
 * A customer's Google directory secret: the Workspace admin the service account acts as ([adminSubject]) and the
 * service-account key JSON ([serviceAccountKey]). Stored as `{"adminSubject": "...", "serviceAccountKey": {...}}`; a
 * plain service-account key (optionally with a top-level `adminSubject`) is still accepted. Either way, a missing admin
 * subject falls back to the customer file's.
 */
class DirectorySecret private constructor(val adminSubject: String, val serviceAccountKey: String) {
    companion object {
        fun parse(secret: String, fileAdminSubject: String, json: JsonMapper): DirectorySecret {
            val root = readObject(secret, json)
            val plainKey = root.isServiceAccountKey()
            val key = if (plainKey) root else root.get("serviceAccountKey")
            if (key == null || !key.isServiceAccountKey()) throw InvalidDirectorySecretException("has no service-account key")
            val fromSecret = root.adminSubject()
            if (fromSecret != null && !isEmail(fromSecret)) throw InvalidDirectorySecretException("has an adminSubject that is not an email")
            val adminSubject = fromSecret ?: fileAdminSubject
            if (!isEmail(adminSubject)) throw InvalidDirectorySecretException("has no adminSubject, nor has the customer file")
            return DirectorySecret(adminSubject, if (plainKey) secret else json.writeValueAsString(key))
        }

        /** The parser's message may quote the secret, so it is dropped: the exception says only what is wrong. */
        private fun readObject(secret: String, json: JsonMapper): JsonNode {
            val root = try {
                json.readTree(secret)
            } catch (_: JacksonException) {
                throw InvalidDirectorySecretException("is not JSON")
            }
            return root?.takeIf { it.isObject } ?: throw InvalidDirectorySecretException("is not a JSON object")
        }

        private fun JsonNode.isServiceAccountKey() = isObject && text("type") == "service_account"

        private fun JsonNode.adminSubject(): String? {
            val field = get("adminSubject")
            if (field == null || field.isNull) return null
            if (!field.isString) throw InvalidDirectorySecretException("has an adminSubject that is not a string")
            return field.asString().trim().ifEmpty { null }
        }

        /** A string field's value; a missing, null or non-string field (which `asString` would reject) is absent. */
        private fun JsonNode.text(field: String): String? = get(field)?.takeIf { it.isString }?.asString()
    }
}
