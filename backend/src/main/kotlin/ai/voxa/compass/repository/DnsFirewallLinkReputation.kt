package ai.voxa.compass.repository

import ai.voxa.compass.domain.policy.TextScreening
import ai.voxa.compass.service.LinkReputation
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.Hashtable
import javax.naming.CommunicationException
import javax.naming.Context
import javax.naming.NameNotFoundException
import javax.naming.ServiceUnavailableException
import javax.naming.directory.InitialDirContext

/** The CNAME the VPC resolver answers for a host; null when there is none. Throws [DnsTimeoutException] on timeout. */
fun interface CnameLookup {
    fun cname(host: String): String?
}

class DnsTimeoutException(cause: Throwable) : RuntimeException("DNS lookup timed out", cause)

/**
 * Link reputation from Route 53 Resolver DNS Firewall: the VPC's rule group answers domains on the AWS managed
 * threat lists with a CNAME to [blockedSentinel]. Only the domain is resolved; the link is never fetched, and no
 * data leaves AWS. A lookup that times out counts as unknown, not unsafe.
 */
class DnsFirewallLinkReputation(private val lookup: CnameLookup, private val blockedSentinel: String) : LinkReputation {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun unsafe(links: List<String>): Set<String> {
        val hosts = links.associateWith(TextScreening::host).filterValues { it != null && !isIpLiteral(it) }
        var unknown = 0
        val blocked = hosts.values.toSet().filterNotNull().filter { host ->
            try {
                lookup.cname(host)?.trimEnd('.')?.equals(blockedSentinel, ignoreCase = true) == true
            } catch (e: DnsTimeoutException) {
                unknown++
                false
            }
        }.toSet()
        if (unknown > 0) log.warn("Could not check the reputation of {} link domains (DNS timeout)", unknown)
        return hosts.filterValues { it in blocked }.keys
    }

    private fun isIpLiteral(host: String) = host.startsWith("[") || host.all { it.isDigit() || it == '.' }
}

/** CNAME lookup through the system resolver (the VPC resolver in AWS) with JNDI DNS. */
class JndiCnameLookup(private val timeout: Duration) : CnameLookup {
    override fun cname(host: String): String? {
        val env = Hashtable<String, String>().apply {
            put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory")
            put(Context.PROVIDER_URL, "dns:")
            put("com.sun.jndi.dns.timeout.initial", timeout.toMillis().toString())
            put("com.sun.jndi.dns.timeout.retries", "1")
        }
        val context = InitialDirContext(env)
        return try {
            context.getAttributes(host, arrayOf("CNAME")).get("CNAME")?.get()?.toString()
        } catch (e: NameNotFoundException) {
            null
        } catch (e: CommunicationException) {
            throw DnsTimeoutException(e)
        } catch (e: ServiceUnavailableException) {
            throw DnsTimeoutException(e)
        } finally {
            context.close()
        }
    }
}
