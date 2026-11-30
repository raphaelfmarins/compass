package ai.voxa.compass.repository

import ai.voxa.compass.domain.access.Customer
import ai.voxa.compass.service.Customers
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.stereotype.Component
import org.yaml.snakeyaml.Yaml
import tools.jackson.databind.json.JsonMapper

/**
 * The customer files (`config/customers/<id>.yml` in the repository), packaged into the image at
 * `classpath:customers/` by the build. Read once at startup; an invalid file fails the startup.
 */
@Component
class ClasspathCustomers(json: JsonMapper) : Customers {
    private val byId: Map<String, Customer> = PathMatchingResourcePatternResolver()
        .getResources(LOCATION)
        .map { resource ->
            val values = resource.inputStream.use { Yaml().load<Map<String, Any?>>(it) }
            runCatching { json.convertValue(values, Customer::class.java) }
                .getOrElse { throw IllegalStateException("Invalid customer file ${resource.filename}", it) }
                .also { check(resource.filename == "${it.id}.yml") { "Customer file ${resource.filename} must be named ${it.id}.yml" } }
        }
        .associateBy { it.id }

    override fun find(companyId: String): Customer? = byId[companyId]

    override fun all(): List<Customer> = byId.values.toList()

    private companion object {
        const val LOCATION = "classpath*:customers/*.yml"
    }
}
