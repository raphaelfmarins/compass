package ai.voxa.compass.repository

import ai.voxa.compass.domain.access.Customer
import ai.voxa.compass.service.Customers
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.stereotype.Component
import org.yaml.snakeyaml.Yaml
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper

/**
 * The customer files (`config/customers/<id>.yml` in the repository), packaged into the image at
 * `classpath:customers/` by the build. Read once at startup; an invalid file fails the startup.
 */
@Component
class ClasspathCustomers(json: JsonMapper, location: String = LOCATION) : Customers {
    /** A misspelt key would silently drop a setting (e.g. every admin group), so unknown keys fail too. */
    private val strict = json.rebuild().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build()

    private val byId: Map<String, Customer> = PathMatchingResourcePatternResolver()
        .getResources(location)
        .map { resource ->
            val values = resource.inputStream.use { Yaml().load<Map<String, Any?>>(it) }
            val customer = runCatching { strict.convertValue(requireNotNull(values) { "Empty file" }, Customer::class.java) }
                .getOrElse { throw IllegalStateException("Invalid customer file ${resource.filename}", it) }
            check(resource.filename == "${customer.id}.yml") { "Customer file ${resource.filename} must be named ${customer.id}.yml" }
            customer
        }
        .associateBy { it.id }
        .also { check(it.isNotEmpty()) { "No customer files at $location: the build packages config/customers" } }

    override fun find(companyId: String): Customer? = byId[companyId]

    override fun all(): List<Customer> = byId.values.toList()

    private companion object {
        const val LOCATION = "classpath*:customers/*.yml"
    }
}
