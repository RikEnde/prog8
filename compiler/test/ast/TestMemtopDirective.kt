package prog8tests.ast

import io.kotest.core.spec.style.FunSpec
import io.kotest.engine.spec.tempdir
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import prog8.code.target.Cx16Target
import prog8tests.helpers.ErrorReporterForTests
import prog8tests.helpers.compileText


class TestMemtopDirective: FunSpec({

    val outputDir = tempdir().toPath()

    fun source(memtop: String) = """
        %memtop $memtop
        main {
            const uword LIMIT = ${'$'}8000
            uword @shared variable = 5
            sub start() {
            }
        }
    """

    test("memtop with a number") {
        val result = compileText(Cx16Target(), true, source("${'$'}7000"), outputDir, writeAssembly = false)
        result shouldNotBe null
        result!!.compilationOptions.memtopAddress shouldBe 0x7000u
    }

    test("memtop with a constant that is used nowhere else") {
        for(optimize in listOf(false, true)) {
            val result = compileText(Cx16Target(), optimize, source("main.LIMIT"), outputDir, writeAssembly = false)
            result shouldNotBe null
            result!!.compilationOptions.memtopAddress shouldBe 0x8000u
        }
    }

    test("memtop with a constant expression") {
        val result = compileText(Cx16Target(), true, source("main.LIMIT - 256"), outputDir, writeAssembly = false)
        result shouldNotBe null
        result!!.compilationOptions.memtopAddress shouldBe 0x7f00u
    }

    test("memtop that is not a constant address is an error") {
        for(memtop in listOf("main.variable", "\"text\"", "1.5 + 1", "5 - 10")) {
            val errors = ErrorReporterForTests()
            compileText(Cx16Target(), false, source(memtop), outputDir, writeAssembly = false, errors=errors) shouldBe null
            errors.errors.single() shouldContain "expected constant address argument"
        }
    }

    test("memtop with an unknown name is an error") {
        val errors = ErrorReporterForTests()
        compileText(Cx16Target(), false, source("main.NOPE"), outputDir, writeAssembly = false, errors=errors) shouldBe null
        errors.errors.joinToString() shouldContain "undefined symbol"
    }
})
