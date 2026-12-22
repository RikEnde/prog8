package prog8.code.target

import prog8.code.core.*
import prog8.code.source.ImportFileSystem.expandTilde
import prog8.code.target.encodings.Encoder
import prog8.code.target.zp.ConfigurableZeropage
import prog8.code.target.zp.M68kZeropage
import java.io.IOException
import java.nio.file.Path
import java.util.*
import kotlin.io.path.Path
import kotlin.io.path.inputStream
import kotlin.io.path.isDirectory
import kotlin.io.path.nameWithoutExtension


class ConfigFileTarget(
    override val name: String,
    override val supportsBankedCalls: Boolean,
    override val defaultEncoding: Encoding,
    override val cpu: CpuType,
    override val supportsStackFrames: Boolean,
    override val PROGRAM_LOAD_ADDRESS: UInt,
    override val PROGRAM_MEMTOP_ADDRESS: UInt,
    override val BSSHIGHRAM_START: UInt,
    override val BSSHIGHRAM_END: UInt,
    override val BSSGOLDENRAM_START: UInt,
    override val BSSGOLDENRAM_END: UInt,
    override val defaultOutputType: OutputType,
    override val defaultLauncherType: CbmPrgLauncherType,
    override val libraryPath: Path,
    override val customLauncher: List<String>,
    override val additionalAssemblerOptions: List<String>,
    val varsAddress: UInt? = null,
    val ioAddresses: List<UIntRange>,
    val zpScratchB1: UInt,
    val zpScratchReg: UInt,
    val zpScratchW1: UInt,
    val zpScratchW2: UInt,
    val zpScratchPtr: UInt,
    val virtualregistersStart: UInt,
    val zpFullsafe: List<UIntRange>,
    val zpKernalsafe: List<UIntRange>,
    val zpBasicsafe: List<UIntRange>,
    val pointerSize: Int = 2,
    val cbmFloats: Boolean = false
): ICompilationTarget, IStringEncoding by Encoder(true), IMemSizer by NormalMemSizer(if(cbmFloats) Mflpt5.FLOAT_MEM_SIZE else 8u, pointerSize.toUInt()) {

    init {
        require(pointerSize == 2 || pointerSize == 4) { "unsupported pointer size: $pointerSize" }
        require(!cbmFloats || !cpu.is68k) { "cbm float format is only available for 6502 targets" }
    }

    companion object {

        private fun Properties.getString(property: String): String {
            val value = this.getProperty(property, null)
            if(value!=null)
                return value
            throw NoSuchElementException("string property '$property' not found in config file")
        }

        private fun Properties.getInteger(property: String): UInt {
            val value = this.getProperty(property, null)
            if(value!=null) return parseInt(value)
            throw NoSuchElementException("integer property '$property' not found in config file")
        }

        private fun parseInt(value: String): UInt {
            if(value.startsWith("0x"))
                return value.drop(2).toUInt(16)
            if(value.startsWith("$"))
                return value.drop(1).toUInt(16)
            if(value.startsWith("%"))
                return value.drop(1).toUInt(2)
            return value.toUInt()
        }

        private fun parsePointerSize(props: Properties): Int {
            val pointerSize = parseInt(props.getProperty("pointer_size", "2")).toInt()
            require(pointerSize == 2 || pointerSize == 4) { "unsupported pointer size: $pointerSize" }
            return pointerSize
        }

        private fun parseCbmFloats(props: Properties): Boolean =
            when(val format = props.getProperty("float_format", "none").trim().lowercase()) {
                "none" -> false
                "cbm" -> true
                else -> throw IllegalArgumentException("unsupported float format: $format")
            }

        private fun parseAddressRanges(key: String, props: Properties): List<UIntRange> {
            val rangesStr = props.getString(key)
            if(rangesStr.isBlank())
                return emptyList()
            val result = mutableListOf<UIntRange>()
            val ranges = rangesStr.split(",").map { it.trim() }
            for(r in ranges) {
                if ('-' in r) {
                    val (fromStr, toStr) = r.split("-")
                    val from = parseInt(fromStr.trim())
                    val to = parseInt(toStr.trim())
                    result.add(from..to)
                } else {
                    val address = parseInt(r)
                    result.add(address..address)
                }
            }
            return result
        }

        fun fromConfigFile(configfile: Path): ConfigFileTarget {
            val props = Properties()
            props.load(configfile.inputStream())

            val cpuString = props.getString("cpu").uppercase()
            val cpuType = try {
                CpuType.valueOf(cpuString)
            } catch (_: IllegalArgumentException) {
                CpuType.valueOf("CPU$cpuString")
            }
            val ioAddresses = parseAddressRanges("io_regions", props)
            // The m68k has no zero page, so the zeropage settings below don't apply to an m68k
            // target and are not required in its config file.
            fun zpSetting(name: String) = if(cpuType.is68k) 0u else props.getInteger(name)
            val zpFullsafe = if(cpuType.is68k) emptyList() else parseAddressRanges("zp_fullsafe", props)
            val zpKernalsafe = if(cpuType.is68k) emptyList() else parseAddressRanges("zp_kernalsafe", props)
            val zpBasicsafe = if(cpuType.is68k) emptyList() else parseAddressRanges("zp_basicsafe", props)

            val libraryPath = expandTilde(Path(props.getString("library")))
            if(!libraryPath.isDirectory())
                throw IOException("invalid library path: $libraryPath")

            val customLauncherStr = props.getProperty("custom_launcher_code", null)
            val customLauncher =
                if(customLauncherStr?.isNotBlank()==true)
                    (customLauncherStr+"\n").lines().map { it.trimEnd() }
                else emptyList()
            val assemblerOptionsStr = props.getProperty("assembler_options", "").trim()
            val pointerSize = parsePointerSize(props)
            val outputTypeString = props.getProperty("output_type", "PRG")
            val defaultOutputType = OutputType.valueOf(outputTypeString.uppercase())
            val launcherString = props.getProperty("launcher", "BASIC")
            val defaultLauncherType = try {
                CbmPrgLauncherType.valueOf(launcherString.uppercase())
            } catch (_: IllegalArgumentException) {
                CbmPrgLauncherType.BASIC
            }

            val varsAddress = props.getProperty("vars_address")?.let { parseInt(it) }

            return ConfigFileTarget(
                configfile.nameWithoutExtension,
                props.getProperty("supports_banked_calls", "false").toBoolean(),
                Encoding.entries.first { it.prefix==props.getString("encoding") },
                cpuType,
                props.getProperty("supports_stack_frames", cpuType.is68k.toString()).toBoolean(),
                props.getInteger("load_address"),
                props.getInteger("memtop"),
                props.getInteger("bss_highram_start"),
                props.getInteger("bss_highram_end"),
                props.getInteger("bss_goldenram_start"),
                props.getInteger("bss_goldenram_end"),
                defaultOutputType,
                defaultLauncherType,
                libraryPath,
                customLauncher,
                if(assemblerOptionsStr=="") emptyList() else assemblerOptionsStr.split(" "),
                varsAddress,
                ioAddresses,
                zpSetting("zp_scratch_b1"),
                zpSetting("zp_scratch_reg"),
                zpSetting("zp_scratch_w1"),
                zpSetting("zp_scratch_w2"),
                zpSetting("zp_scratch_ptr"),
                zpSetting("virtual_registers"),
                zpFullsafe,
                zpKernalsafe,
                zpBasicsafe,
                pointerSize,
                parseCbmFloats(props),
            )
        }
    }

    // TODO only the cbm float format is supported here, otherwise just enter some values
    override val FLOAT_MAX_POSITIVE = if(cbmFloats) Mflpt5.FLOAT_MAX_POSITIVE else 9.999999999e97
    override val FLOAT_MAX_NEGATIVE = if(cbmFloats) Mflpt5.FLOAT_MAX_NEGATIVE else -9.999999999e97
    override val FLOAT_MEM_SIZE = if(cbmFloats) Mflpt5.FLOAT_MEM_SIZE else 8u
    override val POINTER_MEM_SIZE = pointerSize.toUInt()
    override val ARRAY_SIZE_LIMIT = 256u
    override lateinit var zeropage: Zeropage

    override fun getFloatAsmBytes(num: Number): String {
        if(!cbmFloats) TODO("floats")
        return Mflpt5.fromNumber(num).makeFloatFillAsm()
    }

    override fun convertFloatToBytes(num: Double): List<UByte> {
        if(!cbmFloats) TODO("floats")
        val m5 = Mflpt5.fromNumber(num)
        return listOf(m5.b0, m5.b1, m5.b2, m5.b3, m5.b4)
    }

    override fun convertBytesToFloat(bytes: List<UByte>): Double {
        if(!cbmFloats) TODO("floats")
        require(bytes.size==5) { "need 5 bytes" }
        val m5 = Mflpt5(bytes[0], bytes[1], bytes[2], bytes[3], bytes[4])
        return m5.toDouble()
    }

    override fun launchEmulator(selectedEmulator: Int, programFile: Path, quiet: Boolean) {
        throw IllegalArgumentException("Custom compiler target cannot automatically launch an emulator. Do this manually.")
    }

    override fun isIOAddress(address: UInt): Boolean = ioAddresses.any { address in it }

    override fun initializeMemoryAreas(compilerOptions: CompilationOptions) {
        if(compilerOptions.floats && !cbmFloats && !cpu.is68k)
            throw InternalCompilerException("target '$name' has no floating point support (no float_format in its configuration file)")

        // the m68k has no zero page, so the zp scratch addresses in the config file don't apply there
        zeropage = if(cpu.is68k) M68kZeropage(compilerOptions) else ConfigurableZeropage(
            zpScratchB1, zpScratchReg, zpScratchW1, zpScratchW2, zpScratchPtr,
            virtualregistersStart,
            zpBasicsafe,
            zpKernalsafe,
            zpFullsafe,
            compilerOptions
        )
    }
}
