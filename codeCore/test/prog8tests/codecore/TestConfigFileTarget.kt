package prog8tests.codecore

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import prog8.code.core.BaseDataType
import prog8.code.core.CompilationOptions
import prog8.code.core.InternalCompilerException
import prog8.code.core.ZeropageType
import prog8.code.target.ConfigFileTarget
import java.nio.file.Files
import kotlin.io.path.writeText

class TestConfigFileTarget: FunSpec({
    fun loadTarget(extraProperties: String = ""): ConfigFileTarget {
        val directory = Files.createTempDirectory("prog8-config-target")
        val library = Files.createDirectories(directory.resolve("library"))
        val libraryPath = library.toString().replace('\\', '/')
        val config = directory.resolve("target.properties")
        config.writeText(
            """
            cpu = 65C02
            encoding = iso
            load_address = 2048
            memtop = 65535
            bss_highram_start = 0
            bss_highram_end = 0
            bss_goldenram_start = 0
            bss_goldenram_end = 0
            zp_scratch_b1 = 240
            zp_scratch_reg = 241
            zp_scratch_w1 = 242
            zp_scratch_w2 = 244
            zp_scratch_ptr = 246
            virtual_registers = 2
            zp_fullsafe = 34-239
            zp_kernalsafe = 34-239
            zp_basicsafe = 34-239
            io_regions =
            """.trimIndent() + "\nlibrary = $libraryPath\n$extraProperties"
        )
        return try {
            ConfigFileTarget.fromConfigFile(config)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    test("legacy config defaults to 2-byte pointers and 256 element arrays") {
        val target = loadTarget()

        target.POINTER_MEM_SIZE shouldBe 2u
        target.memorySize(BaseDataType.POINTER) shouldBe 2
        target.ARRAY_SIZE_LIMIT shouldBe 256u
    }

    test("config supports 4-byte pointers") {
        val target = loadTarget("pointer_size = 4")

        target.POINTER_MEM_SIZE shouldBe 4u
        target.memorySize(BaseDataType.POINTER) shouldBe 4
        target.ARRAY_SIZE_LIMIT shouldBe 256u
    }

    test("config rejects unsupported pointer sizes") {
        shouldThrow<IllegalArgumentException> {
            loadTarget("pointer_size = 3")
        }
    }

    fun options(target: ConfigFileTarget, zeropage: ZeropageType) =
        CompilationOptions.builder(target).floats(true).zeropage(zeropage).build()

    test("config supports cbm floats") {
        val target = loadTarget("float_format = cbm")

        target.FLOAT_MEM_SIZE shouldBe 5u
        target.memorySize(BaseDataType.FLOAT) shouldBe 5
        target.getFloatAsmBytes(1.5) shouldBe $$"$81, $40, $00, $00, $00"
        target.convertFloatToBytes(-1.0) shouldBe listOf<UByte>(0x81u, 0x80u, 0u, 0u, 0u)
        target.convertBytesToFloat(listOf(0x81u, 0x80u, 0u, 0u, 0u)) shouldBe -1.0
    }

    test("cbm floats only use the basicsafe zeropage") {
        for(zp in listOf(ZeropageType.FLOATSAFE, ZeropageType.BASICSAFE)) {
            val target = loadTarget("float_format = cbm\nzp_basicsafe = 100-109")
            options(target, zp)
            target.zeropage.free.toSet() shouldBe (100u..109u).toSet()
        }
        for(zp in listOf(ZeropageType.FULL, ZeropageType.KERNALSAFE)) {
            shouldThrow<InternalCompilerException> {
                options(loadTarget("float_format = cbm"), zp)
            }
        }
    }

    test("floats are rejected without a float format") {
        shouldThrow<InternalCompilerException> {
            options(loadTarget(), ZeropageType.BASICSAFE)
        }
    }

    test("config rejects unsupported float formats") {
        shouldThrow<IllegalArgumentException> {
            loadTarget("float_format = ieee")
        }
    }
})
