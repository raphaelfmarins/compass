package ai.voxa.compass.repository

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import software.amazon.awssdk.core.SdkBytes
import software.amazon.awssdk.services.kms.KmsClient
import software.amazon.awssdk.services.kms.model.DataKeySpec
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A company data key: the plaintext stays in memory only; the wrapped form is stored. */
class DataKey(val plaintext: ByteArray, val wrapped: ByteArray)

/** Wraps company data keys with a master key: AWS KMS in production, a local key for local runs and tests. */
interface KeyWrapper {
    fun generate(companyId: String): DataKey

    fun unwrap(companyId: String, wrapped: ByteArray): ByteArray
}

/** Envelope encryption with a customer managed KMS key; the company id is the encryption context. */
class KmsKeyWrapper(private val kms: KmsClient, private val keyId: String) : KeyWrapper {
    override fun generate(companyId: String): DataKey {
        val response = kms.generateDataKey { it.keyId(keyId).keySpec(DataKeySpec.AES_256).encryptionContext(context(companyId)) }
        return DataKey(response.plaintext().asByteArray(), response.ciphertextBlob().asByteArray())
    }

    override fun unwrap(companyId: String, wrapped: ByteArray): ByteArray =
        kms.decrypt { it.keyId(keyId).ciphertextBlob(SdkBytes.fromByteArray(wrapped)).encryptionContext(context(companyId)) }
            .plaintext().asByteArray()

    private fun context(companyId: String) = mapOf(ENCRYPTION_CONTEXT_KEY to companyId)

    private companion object {
        const val ENCRYPTION_CONTEXT_KEY = "company_id"
    }
}

/** Local runs only: data keys wrapped with a key from configuration (never used in AWS). */
class LocalKeyWrapper(masterKey: ByteArray) : KeyWrapper {
    private val master = SecretKeySpec(masterKey.also { require(it.size == KEY_BYTES) { "The local key must have 32 bytes" } }, AES)

    override fun generate(companyId: String): DataKey {
        val plaintext = ByteArray(KEY_BYTES).also(RANDOM::nextBytes)
        return DataKey(plaintext, Aead.seal(master, plaintext, companyId))
    }

    override fun unwrap(companyId: String, wrapped: ByteArray): ByteArray = Aead.open(master, wrapped, companyId)
}

/**
 * Encrypts manager history with one data key per company (envelope encryption). Every value is bound to its company
 * and record through the associated data, so a value copied to another record does not decrypt.
 */
@Component
class HistoryCipher(private val wrapper: KeyWrapper, private val jdbc: JdbcClient, transactions: PlatformTransactionManager) {
    private val keys = ConcurrentHashMap<String, SecretKeySpec>()

    /** A new key is committed on its own, so a caller's rollback can never lose a key already used to encrypt. */
    private val ownTransaction = TransactionTemplate(transactions).apply {
        propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
    }

    fun encrypt(companyId: String, record: String, plaintext: String): ByteArray =
        Aead.seal(key(companyId), plaintext.toByteArray(), "$companyId:$record")

    fun decrypt(companyId: String, record: String, ciphertext: ByteArray): String =
        String(Aead.open(key(companyId), ciphertext, "$companyId:$record"))

    private fun key(companyId: String): SecretKeySpec =
        keys.computeIfAbsent(companyId) { SecretKeySpec(ownTransaction.execute { _ -> load(it) }!!, AES) }

    /** The stored data key, created on first use; concurrent creators keep the first one written. */
    private fun load(companyId: String): ByteArray {
        stored(companyId)?.let { return wrapper.unwrap(companyId, it) }
        val created = wrapper.generate(companyId)
        jdbc.sql("INSERT INTO company_data_key (company_id, wrapped_key, created_at) VALUES (:id, :key, now()) ON CONFLICT DO NOTHING")
            .param("id", companyId)
            .param("key", created.wrapped)
            .update()
        val wrapped = checkNotNull(stored(companyId))
        return if (wrapped.contentEquals(created.wrapped)) created.plaintext else wrapper.unwrap(companyId, wrapped)
    }

    private fun stored(companyId: String): ByteArray? =
        jdbc.sql("SELECT wrapped_key FROM company_data_key WHERE company_id = :id")
            .param("id", companyId)
            .query(ByteArray::class.java)
            .optional()
            .orElse(null)
}

/** AES-256-GCM with a random nonce stored in front of the ciphertext. */
internal object Aead {
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun seal(key: SecretKeySpec, plaintext: ByteArray, associatedData: String): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also(RANDOM::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(associatedData.toByteArray())
        return nonce + cipher.doFinal(plaintext)
    }

    fun open(key: SecretKeySpec, sealed: ByteArray, associatedData: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES))
        cipher.updateAAD(associatedData.toByteArray())
        return cipher.doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
    }
}

private const val AES = "AES"
private const val KEY_BYTES = 32
private val RANDOM = SecureRandom()
