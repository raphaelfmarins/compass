package ai.voxa.compass.domain.access

fun members(vararg emails: String): Set<Member> = emails.map { Member(it, it.substringBefore('@')) }.toSet()
