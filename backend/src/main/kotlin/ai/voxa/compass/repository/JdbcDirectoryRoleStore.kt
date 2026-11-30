package ai.voxa.compass.repository

import ai.voxa.compass.service.DirectoryRoleStore
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.sql.Timestamp
import java.time.Instant

/** Directory admins and directory check times in PostgreSQL; emails are stored lowercase. */
@Repository
class JdbcDirectoryRoleStore(private val jdbc: JdbcClient) : DirectoryRoleStore {
    override fun checkedAt(companyId: String, email: String): Instant? =
        jdbc.sql("SELECT checked_at FROM directory_check WHERE company_id = :company AND email = :email")
            .param("company", companyId)
            .param("email", normalize(email))
            .query(Timestamp::class.java)
            .optional()
            .map(Timestamp::toInstant)
            .orElse(null)

    override fun isAdmin(companyId: String, email: String): Boolean =
        jdbc.sql("SELECT count(*) FROM directory_admin WHERE company_id = :company AND email = :email")
            .param("company", companyId)
            .param("email", normalize(email))
            .query(Long::class.java)
            .single() > 0

    @Transactional
    override fun saveCheck(companyId: String, email: String, admin: Boolean, at: Instant) {
        val person = normalize(email)
        if (admin) {
            jdbc.sql("INSERT INTO directory_admin (company_id, email) VALUES (:company, :email) ON CONFLICT DO NOTHING")
                .param("company", companyId).param("email", person).update()
        } else {
            jdbc.sql("DELETE FROM directory_admin WHERE company_id = :company AND email = :email")
                .param("company", companyId).param("email", person).update()
        }
        jdbc.sql(
            """
            INSERT INTO directory_check (company_id, email, checked_at) VALUES (:company, :email, :at)
            ON CONFLICT (company_id, email) DO UPDATE SET checked_at = excluded.checked_at
            """.trimIndent(),
        )
            .param("company", companyId)
            .param("email", person)
            .param("at", Timestamp.from(at))
            .update()
    }

    @Transactional
    override fun replaceAdmins(companyId: String, emails: Set<String>) {
        jdbc.sql("DELETE FROM directory_admin WHERE company_id = :company").param("company", companyId).update()
        emails.map(::normalize).distinct().forEach { email ->
            // A sign-in check may store the same admin meanwhile.
            jdbc.sql("INSERT INTO directory_admin (company_id, email) VALUES (:company, :email) ON CONFLICT DO NOTHING")
                .param("company", companyId).param("email", email).update()
        }
    }

    private fun normalize(email: String) = email.trim().lowercase()
}
