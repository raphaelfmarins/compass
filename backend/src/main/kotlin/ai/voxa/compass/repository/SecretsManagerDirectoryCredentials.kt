package ai.voxa.compass.repository

import ai.voxa.compass.service.DirectoryCredentials
import ai.voxa.compass.service.InvalidDirectorySecretException
import org.springframework.stereotype.Component
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient

/**
 * Reads a customer's directory secret ([DirectorySecret]) from AWS Secrets Manager with the task role, which may read only
 * the customers' directory secrets (Terraform). The client (default region and credentials chain) is created on first
 * use, so local runs without AWS start normally as long as no company uses a Google directory.
 */
@Component
class SecretsManagerDirectoryCredentials : DirectoryCredentials {
    private val client by lazy { SecretsManagerClient.create() }

    override fun secret(secretName: String): String =
        client.getSecretValue { it.secretId(secretName) }.secretString()
            ?: throw InvalidDirectorySecretException("has no string value")
}
