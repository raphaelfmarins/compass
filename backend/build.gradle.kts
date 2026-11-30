plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
    kotlin("plugin.jpa") version "2.4.21"
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    id("org.jetbrains.kotlinx.kover") version "0.9.11"
}

group = "ai.voxa"
version = "0.8.0"

kotlin {
    jvmToolchain(25)
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

allOpen {
    annotation("jakarta.persistence.Entity")
}

repositories {
    mavenCentral()
}

dependencyManagement {
    imports {
        mavenBom("software.amazon.awssdk:bom:2.59.10")
        mavenBom("org.springframework.ai:spring-ai-bom:2.1.0")
        mavenBom("org.apache.tika:tika-bom:4.2.0")
        // Imported last so Spring Boot's versions (e.g. Micrometer) win over those of the BOMs above.
        mavenBom(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES)
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("software.amazon.awssdk:s3")
    implementation("software.amazon.awssdk:bedrockruntime")
    implementation("software.amazon.awssdk:kms")
    implementation("software.amazon.awssdk:secretsmanager")
    implementation("io.temporal:temporal-sdk:1.41.1")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("org.springframework.ai:spring-ai-starter-model-bedrock-converse")
    implementation("org.springframework.ai:spring-ai-anthropic")
    implementation("dev.openfeature:sdk:1.23.0")
    implementation("org.apache.tika:tika-core")
    implementation("org.apache.tika:tika-parser-pdf-module")
    implementation("org.apache.tika:tika-parser-microsoft-module")
    implementation("org.apache.tika:tika-parser-text-module")
    implementation("com.google.auth:google-auth-library-oauth2-http:1.58.0")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testImplementation("io.mockk:mockk:1.14.12")
    testImplementation("io.temporal:temporal-testing:1.41.1")
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
}

// The customer files (repository root, config/customers) are packaged at classpath:customers/. The image build gets
// them as the named build context `customers`, copied to the same relative path (backend/Dockerfile).
tasks.processResources {
    from("../config/customers") { into("customers") }
}

kover {
    reports {
        filters {
            excludes {
                classes("ai.voxa.compass.CompassApplicationKt")
            }
        }
        verify {
            rule {
                minBound(85)
            }
        }
    }
}

// Golden cases (evals/cases) against the real pipeline: Bedrock (AWS credentials) and the embeddings service
// (EMBEDDINGS_URL, default http://localhost:8090). Filter with -Pcases=SE-03,AC-01 or -Pcategory=conflicts;
// -Ptopics=true runs the rule-topic cases (evals/cases/extraction) instead.
tasks.register<JavaExec>("eval") {
    group = "verification"
    description = "Runs the eval golden cases against Claude Haiku on Bedrock and the embeddings service"
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("ai.voxa.compass.eval.EvalRunner")
    systemProperty("eval.cases", findProperty("cases")?.toString().orEmpty())
    systemProperty("eval.category", findProperty("category")?.toString().orEmpty())
    systemProperty("eval.topics", findProperty("topics")?.toString().orEmpty())
}
