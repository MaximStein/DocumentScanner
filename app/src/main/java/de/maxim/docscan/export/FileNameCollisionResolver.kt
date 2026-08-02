package de.maxim.docscan.export

internal fun createUniqueFileName(
    requestedFileName: String,
    existingFileNames: Collection<String>
): String {
    val existingLowercase = existingFileNames.mapTo(mutableSetOf()) { it.lowercase() }
    if (requestedFileName.lowercase() !in existingLowercase) return requestedFileName

    val extensionIndex = requestedFileName.lastIndexOf('.')
    val hasExtension = extensionIndex > 0
    val baseName = if (hasExtension) {
        requestedFileName.substring(0, extensionIndex)
    } else {
        requestedFileName
    }
    val extension = if (hasExtension) requestedFileName.substring(extensionIndex) else ""

    var copyNumber = 2
    while (true) {
        val candidate = "$baseName ($copyNumber)$extension"
        if (candidate.lowercase() !in existingLowercase) return candidate
        copyNumber++
    }
}
