package io.github.blackrelaxoo.foyarr.buildlogic

/**
 * The app version as written in `version.properties`, for example `0.1.0-alpha.2`.
 *
 * `versionCode = major * 1_000_000 + minor * 10_000 + patch * 100 + stage`, where stage is
 * `n` for `alpha.n`, `30 + n` for `beta.n`, `60 + n` for `rc.n` (n from 1 to 29) and 99 for a
 * final release. Minor and patch stay below 100, so codes always grow with the version.
 */
data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: PreRelease?,
) : Comparable<AppVersion> {

    enum class Stage(val label: String, val offset: Int) {
        ALPHA("alpha", 0),
        BETA("beta", 30),
        RC("rc", 60),
    }

    data class PreRelease(val stage: Stage, val number: Int)

    val name: String
        get() = buildString {
            append("$major.$minor.$patch")
            preRelease?.let { append("-${it.stage.label}.${it.number}") }
        }

    val isPreRelease: Boolean get() = preRelease != null

    val versionCode: Int
        get() {
            val stage = preRelease?.let { it.stage.offset + it.number } ?: FINAL_STAGE
            return major * 1_000_000 + minor * 10_000 + patch * 100 + stage
        }

    override fun compareTo(other: AppVersion): Int = versionCode.compareTo(other.versionCode)

    override fun toString(): String = name

    companion object {
        const val FINAL_STAGE = 99
        private const val MAX_MAJOR = 2_000
        private val PATTERN = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(?:-(alpha|beta|rc)\.([1-9]\d*))?""")

        /** Parses a version such as `0.1.0` or `0.1.0-rc.3`. Throws with a readable message if invalid. */
        fun parse(text: String): AppVersion {
            val match = PATTERN.matchEntire(text.trim())
                ?: throw IllegalArgumentException(
                    "Invalid version '$text'. Expected MAJOR.MINOR.PATCH with an optional -alpha.N, -beta.N or -rc.N, " +
                        "without a leading 'v'.",
                )
            val (majorText, minorText, patchText, stageText, numberText) = match.destructured
            val major = majorText.toInt()
            val minor = minorText.toInt()
            val patch = patchText.toInt()
            require(major < MAX_MAJOR) { "Major version must be below $MAX_MAJOR in '$text'." }
            require(minor < 100) { "Minor version must be below 100 in '$text'." }
            require(patch < 100) { "Patch version must be below 100 in '$text'." }
            val preRelease = if (stageText.isEmpty()) {
                null
            } else {
                val number = numberText.toInt()
                require(number in 1..29) { "Pre-release number must be between 1 and 29 in '$text'." }
                PreRelease(Stage.entries.first { it.label == stageText }, number)
            }
            return AppVersion(major, minor, patch, preRelease)
        }

        /** Reads the `version` key from the contents of `version.properties`. */
        fun fromProperties(contents: String): AppVersion {
            val properties = java.util.Properties().apply { load(contents.reader()) }
            val value = properties.getProperty("version")
                ?: throw IllegalArgumentException("version.properties has no 'version' key.")
            return parse(value)
        }
    }
}
