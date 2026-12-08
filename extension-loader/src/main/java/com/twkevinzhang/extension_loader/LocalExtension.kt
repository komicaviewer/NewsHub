package com.twkevinzhang.extension_loader

/**
 * An extension package installed on this device, whether it loaded or was quarantined. A package
 * whose Services only partly loaded is one entry carrying both its loaded Sources and the reasons
 * the rest were quarantined.
 */
data class LocalExtension(
    val pkgName: String,
    val name: String,
    val versionName: String,
    val sourceNames: List<String>,
    val quarantineReasons: List<String>,
) {
    val isQuarantined: Boolean get() = quarantineReasons.isNotEmpty()
}

/** The label and version the package manager reports for an installed package. */
data class PackageLabel(val name: String, val versionName: String)

internal fun mergeLocalExtensions(
    installed: List<InstalledExtension>,
    quarantined: List<QuarantinedExtension>,
    labelOf: (String) -> PackageLabel?,
): List<LocalExtension> {
    val installedByPackage = installed.associateBy(InstalledExtension::pkgName)
    val reasonsByPackage = quarantined.groupBy(QuarantinedExtension::packageName)
        .mapValues { (_, entries) -> entries.map(QuarantinedExtension::reason).distinct() }
    return (installedByPackage.keys + reasonsByPackage.keys).map { pkg ->
        val loaded = installedByPackage[pkg]
        // InstalledExtension.name holds the package name, so the package label is the display name.
        val label = labelOf(pkg)
        LocalExtension(
            pkgName = pkg,
            name = label?.name ?: loaded?.name ?: pkg,
            versionName = loaded?.versionName ?: label?.versionName ?: "",
            sourceNames = loaded?.sources?.map { it.name }.orEmpty(),
            quarantineReasons = reasonsByPackage[pkg].orEmpty(),
        )
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, LocalExtension::name))
}
