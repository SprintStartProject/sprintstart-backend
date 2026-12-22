package com.sprintstart.sprintstartbackend.offboarding.scoring

import com.sprintstart.sprintstartbackend.shared.ids.UserId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.util.UUID

class SharedKnowledgeCalculatorTest {
    private val ann = UserId(UUID.fromString("00000000-0000-0000-0000-00000000000a"))
    private val bob = UserId(UUID.fromString("00000000-0000-0000-0000-00000000000b"))
    private val owners = mapOf(PersonKey.ofEmail("ann@x.io") to ann, PersonKey.ofEmail("bob@x.io") to bob)

    /** Every listed person knows the file with the given share; the first one authors it. */
    private fun knowledge(vararg shares: Pair<String, Double>) = object : Knowledge {

        override fun weight(touch: Touch): Double = 1.0


        override fun knowledgeOf(history: FileHistory): Map<PersonKey, Double> =
            shares.associate { (email, share) -> PersonKey.ofEmail(email) to share }

        override fun authorsOf(history: FileHistory): Set<PersonKey> =
            setOf(PersonKey.ofEmail(shares.first().first))
    }

    private fun file(path: String) = history(path, "ann@x.io" to 5L)

    @Test
    fun `a file two members know adds the smaller share to their link`() {
        val result = SharedKnowledgeCalculator.calculate(
            listOf(file("a.kt"), file("b.kt")),
            knowledge("ann@x.io" to 3.0, "bob@x.io" to 1.0),
            owners::get,
        )

        assertThat(result.links).hasSize(2 - 1)
        assertThat(result.links.single().sharedFiles).isEqualTo(2)
        assertThat(result.links.single().weight).isEqualTo(0.5)
        assertThat(result.members.getValue(ann).files).isEqualTo(2)
        assertThat(result.members.getValue(bob).soleKnowerFiles).isEqualTo(0)
    }

    @Test
    fun `a file only one member authors counts as sole knowledge and makes no link`() {
        val result = SharedKnowledgeCalculator.calculate(
            listOf(file("a.kt")),
            knowledge("ann@x.io" to 1.0),
            owners::get,
        )

        assertThat(result.links).isEmpty()
        assertThat(result.members.getValue(ann).soleKnowerFiles).isEqualTo(1)
    }

    @Test
    fun `an identity without an owner is reported and keeps the file from being sole`() {
        val result = SharedKnowledgeCalculator.calculate(
            listOf(file("a.kt")),
            knowledge("ann@x.io" to 1.0, "ghost@x.io" to 1.0),
            owners::get,
        )

        assertThat(result.strangers).containsExactly(PersonKey.ofEmail("ghost@x.io"))
        assertThat(result.links).isEmpty()
    }

    @Test
    fun `no history gives an empty result`() {
        val result = SharedKnowledgeCalculator.calculate(emptyList(), knowledge("ann@x.io" to 1.0), owners::get)

        assertThat(result.members).isEmpty()
        assertThat(result.links).isEmpty()
    }
}
