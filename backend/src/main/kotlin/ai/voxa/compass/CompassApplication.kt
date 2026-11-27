package ai.voxa.compass

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class CompassApplication

fun main(args: Array<String>) {
    runApplication<CompassApplication>(*args)
}
