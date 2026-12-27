package app.anizero.mac

import app.cash.quickjs.QuickJs
import app.cash.quickjs.QuickJsException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class QuickJsTest {
    interface Texts {
        fun join(first: String, second: Int): String
    }

    @Test
    fun `scripts give the same results as on Android`() = QuickJs.create().use {
        it.evaluate("1 + 1") shouldBe 2
        it.evaluate("0.5") shouldBe 0.5
        it.evaluate("'a' + 1") shouldBe "a1"
        it.evaluate("let f = (a, ...b) => `\${a}-\${b.length}`; f('x', 1, 2)") shouldBe "x-2"
        it.evaluate("({a: 1})") shouldBe null
        (it.evaluate("[1, 'b', true]") as Array<*>).toList() shouldBe listOf(1, "b", true)
        it.execute(it.compile("JSON.stringify({a: [1]})", "a.js")) shouldBe """{"a":[1]}"""
        shouldThrow<QuickJsException> { it.evaluate("missing()") }
        shouldThrow<QuickJsException> { it.evaluate("java.lang.System.exit(1)") }
    }

    @Test
    fun `scripts and the app call each other`() = QuickJs.create().use {
        it.set(
            "app",
            Texts::class.java,
            object : Texts {
                override fun join(first: String, second: Int) = "$first/$second"
            },
        )
        it.evaluate("app.join('a', 2)") shouldBe "a/2"
        it.evaluate("var other = { join: (a, b) => a + b * 2 }")
        it.get("other", Texts::class.java).join("n", 4) shouldBe "n8"
    }
}
