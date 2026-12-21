package com.sprintstart.sprintstartbackend.offboarding.scoring

import com.sprintstart.sprintstartbackend.shared.ids.UserId

/** How many files one member knows, and how many of those nobody else on record knows. */
data class MemberShare(
    val member: UserId,
    val files: Int,
    val soleKnowerFiles: Int,
)

/**
 * What two members both know.
 *
 * @property sharedFiles In how many files both carry knowledge.
 * @property weight The sum over those files of the smaller of the two shares of the file's knowledge; every file
 *           adds at most one half, so large and heavily edited files do not drown the rest.
 */
data class SharedLink(
    val a: UserId,
    val b: UserId,
    val sharedFiles: Int,
    val weight: Double,
)

/**
 * The knowledge shared between members, and the people the evidence names who are no member.
 *
 * @property strangers Identities that carry knowledge but belong to no member.
 */
data class SharedKnowledge(
    val members: Map<UserId, MemberShare>,
    val links: List<SharedLink>,
    val strangers: Set<PersonKey>,
)

/** Reads who knows what together from the files' histories. */
object SharedKnowledgeCalculator {
    /**
     * @param histories The files' histories, identities already resolved.
     * @param knowledge The model that says how much each person knows of a file.
     * @param ownerOf The member an identity belongs to; `null` when it belongs to none.
     */
    fun calculate(
        histories: List<FileHistory>,
        knowledge: Knowledge,
        ownerOf: (PersonKey) -> UserId?,
    ): SharedKnowledge {
        val files = mutableMapOf<UserId, Int>()
        val sole = mutableMapOf<UserId, Int>()
        val weights = mutableMapOf<Pair<UserId, UserId>, Double>()
        val counts = mutableMapOf<Pair<UserId, UserId>, Int>()
        val strangers = mutableSetOf<PersonKey>()

        histories.forEach { history ->
            val known = knowledge.knowledgeOf(history).filterValues { it > 0.0 }
            val total = known.values.sum()
            if (total <= 0.0) return@forEach
            val shares = mutableMapOf<UserId, Double>()
            known.forEach { (person, amount) ->
                val owner = ownerOf(person)
                if (owner == null) strangers += person else shares.merge(owner, amount / total, Double::plus)
            }
            shares.keys.forEach { files.merge(it, 1, Int::plus) }

            val authors = knowledge.authorsOf(history)
            val owners = authors.mapNotNull(ownerOf).toSet()
            if (owners.size == 1 && authors.all { ownerOf(it) != null }) sole.merge(owners.first(), 1, Int::plus)

            val ordered = shares.entries.sortedBy { it.key.value }
            ordered.forEachIndexed { i, first ->
                ordered.drop(i + 1).forEach { second ->
                    val key = first.key to second.key
                    weights.merge(key, minOf(first.value, second.value), Double::plus)
                    counts.merge(key, 1, Int::plus)
                }
            }
        }

        return SharedKnowledge(
            members = files.mapValues { (member, count) -> MemberShare(member, count, sole[member] ?: 0) },
            links = weights.map { (pair, weight) -> SharedLink(pair.first, pair.second, counts.getValue(pair), weight) },
            strangers = strangers,
        )
    }
}
