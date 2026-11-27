package ai.voxa.compass.domain.policy

import java.time.Instant
import java.util.UUID

fun file(name: String) = PolicyFile(UUID.randomUUID(), name, 1024, Instant.parse("2026-01-01T00:00:00Z"))

fun files(vararg names: String) = names.map(::file)
