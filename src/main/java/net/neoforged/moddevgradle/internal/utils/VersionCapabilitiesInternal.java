package net.neoforged.moddevgradle.internal.utils;

import java.io.Serializable;
import java.util.regex.Pattern;
import net.neoforged.moddevgradle.dsl.VersionCapabilities;
import net.neoforged.moddevgradle.internal.Log4jConfigurationVersion;
import net.neoforged.moddevgradle.internal.generated.MinecraftVersionList;
import org.gradle.api.logging.Logger;
import org.gradle.api.logging.Logging;
import org.jetbrains.annotations.Nullable;

/**
 * Models the changing capabilities of the modding platform and Vanilla, which we tie to the Minecraft version.
 *
 * @param minecraftVersion            The Minecraft version.
 * @param javaVersion                 Which Java version Vanilla uses to compile and run.
 * @param log4jConfigurationVersion   The Log4j configuration generation and system-property version.
 * @param splitDataRuns               Whether Vanilla has separate main classes for generating client and server data.
 * @param testFixtures                If the NeoForge version for this Minecraft version supports test fixtures.
 * @param needsNeoForgeInMinecraftJar The FML version shipped by NeoForge in this Minecraft version requires NeoForge
 *                                    classes to be merged into the Minecraft jar to work.
 * @param legacyLwjgl2Natives         Vanilla still runs on LWJGL 2, whose natives are published as per-OS artifacts
 *                                    that have to be extracted, and which have no Apple Silicon build in Mojang's
 *                                    repository.
 * @param forgeUserdev3               Forge publishes the userdev archive for this Minecraft version under the
 *                                    {@code userdev3} classifier, built from MCP data instead of NeoForm.
 * @param legacyFmlLaunch             Forge for this Minecraft version launches through legacy FML on LaunchWrapper,
 *                                    which is configured from launch variables instead of userdev run metadata.
 */
public record VersionCapabilitiesInternal(String minecraftVersion, int javaVersion,
        Log4jConfigurationVersion log4jConfigurationVersion, boolean splitDataRuns,
        boolean testFixtures, boolean modLocatorRework, boolean legacyClasspath,
        boolean needsNeoForgeInMinecraftJar, boolean legacyLwjgl2Natives, boolean forgeUserdev3,
        boolean legacyFmlLaunch) implements VersionCapabilities, Serializable {

    private static final Logger LOG = Logging.getLogger(VersionCapabilitiesInternal.class);

    private static final Pattern NEOFORGE_PATTERN = Pattern.compile("^(\\d+\\.\\d+)\\.\\d+(|-.*)$");
    private static final Pattern UNOBF_NEOFORGE_PATTERN = Pattern.compile("^(\\d+\\.\\d+\\.\\d+)\\.\\d+(|-.*)$");
    private static final Pattern UNOBF_NEOFORGE_ALPHA_PATTERN = Pattern.compile("^(\\d+\\.\\d+\\.\\d+)\\.0-alpha\\.\\d+\\+([\\w-]+)(?:\\.[\\d.]+)?$");
    // Strips NeoForm timestamp suffixes OR dynamic version markers OR 26.1+ version suffix
    private static final Pattern NEOFORM_PATTERN = Pattern.compile("^(.*)-(?:\\+|\\d{8}\\.\\d{6}|\\d+)$");

    private static final int MC_1_21_11_INDEX = getReferenceVersionIndex("1.21.11");
    private static final int MC_1_21_9_INDEX = getReferenceVersionIndex("1.21.9");
    private static final int MC_24W45A_INDEX = getReferenceVersionIndex("24w45a");
    private static final int MC_1_20_5_INDEX = getReferenceVersionIndex("1.20.5");
    private static final int MC_24W14A_INDEX = getReferenceVersionIndex("24w14a");
    private static final int MC_1_20_4_INDEX = getReferenceVersionIndex("1.20.4");
    private static final int MC_1_18_PRE2_INDEX = getReferenceVersionIndex("1.18-pre2");
    private static final int MC_1_17_PRE1_INDEX = getReferenceVersionIndex("1.17-pre1");
    private static final int MC_21W19A_INDEX = getReferenceVersionIndex("21w19a");
    private static final int MC_1_12_2_INDEX = getReferenceVersionIndex("1.12.2");

    private static final VersionCapabilitiesInternal LATEST = ofVersionIndex(0);
    public static VersionCapabilitiesInternal latest() {
        return LATEST;
    }

    public static VersionCapabilitiesInternal ofMinecraftVersion(String minecraftVersion) {
        var versionIndex = MinecraftVersionList.VERSIONS.indexOf(minecraftVersion);
        if (versionIndex == -1) {
            LOG.info("Minecraft Version {} is unknown. Assuming latest capabilities.", versionIndex);
            return LATEST.withMinecraftVersion(minecraftVersion);
        }

        return ofVersionIndex(versionIndex);
    }

    public static VersionCapabilitiesInternal ofVersionIndex(int versionIndex) {
        var minecraftVersion = MinecraftVersionList.VERSIONS.get(versionIndex);
        return ofVersionIndex(versionIndex, minecraftVersion);
    }

    public static VersionCapabilitiesInternal ofVersionIndex(int versionIndex, String minecraftVersion) {
        var javaVersion = getJavaVersion(versionIndex);
        var log4jConfigurationVersion = getLog4jConfigurationVersion(versionIndex);
        var splitData = hasSplitDataEntrypoints(versionIndex);
        var testFixtures = hasTestFixtures(versionIndex);
        var modLocatorRework = hasModLocatorRework(versionIndex);
        var legacyClasspath = hasLegacyClasspath(versionIndex);
        var needsNeoForgeInMinecraftJar = needsNeoForgeInMinecraftJar(versionIndex);
        var legacyLwjgl2Natives = hasLegacyLwjgl2Natives(versionIndex);
        var forgeUserdev3 = hasForgeUserdev3(versionIndex);
        var legacyFmlLaunch = hasLegacyFmlLaunch(versionIndex);

        return new VersionCapabilitiesInternal(minecraftVersion, javaVersion, log4jConfigurationVersion, splitData,
                testFixtures, modLocatorRework, legacyClasspath, needsNeoForgeInMinecraftJar, legacyLwjgl2Natives,
                forgeUserdev3, legacyFmlLaunch);
    }

    static Log4jConfigurationVersion getLog4jConfigurationVersion(int versionIndex) {
        return versionIndex <= MC_1_17_PRE1_INDEX
                ? Log4jConfigurationVersion.LOG4J2
                : Log4jConfigurationVersion.LOG4J;
    }

    static int getJavaVersion(int versionIndex) {
        if (versionIndex < MC_1_21_11_INDEX) {
            return 25;
        } else if (versionIndex <= MC_24W14A_INDEX) {
            return 21;
        } else if (versionIndex <= MC_1_18_PRE2_INDEX) {
            return 17;
        } else if (versionIndex <= MC_21W19A_INDEX) {
            return 16;
        } else {
            return 8;
        }
    }

    static boolean hasSplitDataEntrypoints(int versionIndex) {
        return versionIndex <= MC_24W45A_INDEX;
    }

    static boolean hasTestFixtures(int versionIndex) {
        return versionIndex <= MC_1_20_4_INDEX;
    }

    static boolean hasModLocatorRework(int versionIndex) {
        return versionIndex <= MC_1_20_5_INDEX;
    }

    static boolean hasLegacyClasspath(int versionIndex) {
        return versionIndex > MC_1_21_9_INDEX;
    }

    static boolean needsNeoForgeInMinecraftJar(int versionIndex) {
        return versionIndex >= MC_1_21_11_INDEX;
    }

    // 1.12.2 is the only version reached from here that predates LWJGL 3, FG3 userdev and modern FML, so these three
    // compare against a single index instead of a range.

    static boolean hasLegacyLwjgl2Natives(int versionIndex) {
        return versionIndex == MC_1_12_2_INDEX;
    }

    static boolean hasForgeUserdev3(int versionIndex) {
        return versionIndex == MC_1_12_2_INDEX;
    }

    static boolean hasLegacyFmlLaunch(int versionIndex) {
        return versionIndex == MC_1_12_2_INDEX;
    }

    @Nullable
    private static String neoForgeVersionToMinecraftVersion(String version) {
        // NeoForge omits the "1." at the start of the Minecraft version and just adds an incrementing last digit
        var matcher = NEOFORGE_PATTERN.matcher(version);
        if (matcher.matches()) {
            var mcVersion = "1." + matcher.group(1);
            // Versions such as 21.0.0 are for Minecraft 1.21 and NOT 1.21.0, therefore we strip the trailing .0
            if (mcVersion.endsWith(".0")) {
                mcVersion = mcVersion.substring(0, mcVersion.length() - 2);
            }
            return mcVersion;
        }
        // Alpha versions also match the regular unobf pattern, check them first
        matcher = UNOBF_NEOFORGE_ALPHA_PATTERN.matcher(version);
        if (matcher.matches()) {
            var mcVersion = matcher.group(1);
            if (mcVersion.endsWith(".0")) {
                mcVersion = mcVersion.substring(0, mcVersion.length() - 2);
            }
            mcVersion += "-" + matcher.group(2);
            return mcVersion;
        }
        matcher = UNOBF_NEOFORGE_PATTERN.matcher(version);
        if (matcher.matches()) {
            var mcVersion = matcher.group(1);
            if (mcVersion.endsWith(".0")) {
                mcVersion = mcVersion.substring(0, mcVersion.length() - 2);
            }
            return mcVersion;
        }

        return null;
    }

    public static VersionCapabilitiesInternal ofNeoForgeVersion(String version) {
        var mcVersion = neoForgeVersionToMinecraftVersion(version);
        if (mcVersion == null) {
            LOG.info("Failed to parse MC version from NeoForge version {}. Using capabilities of latest known Minecraft version {}.", version, LATEST.minecraftVersion());
            return LATEST;
        }
        var index = MinecraftVersionList.VERSIONS.indexOf(mcVersion);
        if (index == -1) {
            LOG.info("Parsed unknown MC version {} from NeoForge version {}. Using capabilities of latest known Minecraft version {} with an updated Minecraft version.", mcVersion, version, LATEST.minecraftVersion());
            return LATEST.withMinecraftVersion(mcVersion);
        }
        return ofVersionIndex(index);
    }

    @Nullable
    private static String neoFormVersionToMinecraftVersion(String version) {
        var m = NEOFORM_PATTERN.matcher(version);
        if (m.matches()) {
            return m.group(1);
        }
        return null;
    }

    public static VersionCapabilitiesInternal ofNeoFormVersion(String version) {
        // Examples: 1.21-<timestamp>
        var index = MinecraftVersionList.indexOfByPrefix(version, "-");

        if (index == -1) {
            var mcVersion = neoFormVersionToMinecraftVersion(version);
            if (mcVersion == null) {
                LOG.info("Failed to parse MC version from NeoForm version {}. Using capabilities of latest known Minecraft version {}.", version, LATEST.minecraftVersion());
                return LATEST;
            }
            index = MinecraftVersionList.VERSIONS.indexOf(mcVersion);
            if (index == -1) {
                LOG.info("Parsed unknown MC version {} from NeoForm version {}. Using capabilities of latest known Minecraft version {} with an updated Minecraft version.", mcVersion, version, LATEST.minecraftVersion());
                return LATEST.withMinecraftVersion(mcVersion);
            }
        }

        return ofVersionIndex(index);
    }

    static int indexOfForgeVersion(String version) {
        // Forge versions are generally "<mc-version>-<forge-version-and-stuff>"
        return MinecraftVersionList.indexOfByPrefix(version, "-");
    }

    public static VersionCapabilitiesInternal ofForgeVersion(String version) {
        var index = indexOfForgeVersion(version);
        if (index == -1) {
            LOG.info("Failed to parse MC version from Forge version {}. Using capabilities of latest known Minecraft version.", version);
            return LATEST;
        }

        return ofVersionIndex(index);
    }

    private static int getReferenceVersionIndex(String v) {
        var idx = MinecraftVersionList.VERSIONS.indexOf(v);
        if (idx == -1) {
            throw new IllegalArgumentException("Reference version " + v + " is not in version list!");
        }
        return idx;
    }

    public VersionCapabilitiesInternal withMinecraftVersion(String minecraftVersion) {
        return new VersionCapabilitiesInternal(
                minecraftVersion,
                javaVersion,
                log4jConfigurationVersion,
                splitDataRuns,
                testFixtures,
                modLocatorRework,
                legacyClasspath,
                needsNeoForgeInMinecraftJar,
                legacyLwjgl2Natives,
                forgeUserdev3,
                legacyFmlLaunch);
    }
}
