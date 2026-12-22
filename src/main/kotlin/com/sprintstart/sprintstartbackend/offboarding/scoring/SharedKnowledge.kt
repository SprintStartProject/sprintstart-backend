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
        val tally = Tally(knowledge, ownerOf)
        histories.forEach(tally::add)
        return tally.result()
    }

    /** What has been counted over the files read so far. */
    private class Tally(
        private val knowledge: Knowledge,
        private val ownerOf: (PersonKey) -> UserId?,
    ) {
        private val files = mutableMapOf<UserId, Int>()
        private val sole = mutableMapOf<UserId, Int>()
        private val weights = mutableMapOf<Pair<UserId, UserId>, Double>()
        private val counts = mutableMapOf<Pair<UserId, UserId>, Int>()
        private val strangers = mutableSetOf<PersonKey>()

        fun add(history: FileHistory) {
            val known = knowledge.knowledgeOf(history).filterValues { it > 0.0 }
            if (known.values.sum() <= 0.0) return
            val shares = memberShares(known)
            shares.keys.forEach { files.merge(it, 1, Int::plus) }
            countSoleKnower(history)
            countPairs(shares)
        }

        /** Each member's part of the file's knowledge; identities without a member are set aside. */
        private fun memberShares(known: Map<PersonKey, Double>): Map<UserId, Double> {
            val total = known.values.sum()
            val shares = mutableMapOf<UserId, Double>()
            known.forEach { (person, amount) ->
                val owner = ownerOf(person)
                if (owner == null) strangers += person else shares.merge(owner, amount / total, Double::plus)
            }
            return shares
        }

        private fun countSoleKnower(history: FileHistory) {
            val authors = knowledge.authorsOf(history)
            val owners = authors.mapNotNull(ownerOf).toSet()
            if (owners.size == 1 && authors.all { ownerOf(it) != null }) sole.merge(owners.first(), 1, Int::plus)
        }

        private fun countPairs(shares: Map<UserId, Double>) {
            val ordered = shares.entries.sortedBy { it.key.value }
            ordered.forEachIndexed { i, first ->
                ordered.drop(i + 1).forEach { second ->
                    val key = first.key to second.key
                    weights.merge(key, minOf(first.value, second.value), Double::plus)
                    counts.merge(key, 1, Int::plus)
                }
            }
        }

        fun result() =
            SharedKnowledge(
                members = files.mapValues { (member, count) -> MemberShare(member, count, sole[member] ?: 0) },
                links = weights.map { (pair, weight) ->
                    SharedLink(pair.first, pair.second, counts.getValue(pair), weight)
                },
                strangers = strangers,
            )
    }
}
