package com.naituw.humaninloop.markdown

import java.io.File

internal object FixtureLoader {
    fun fixturesDir(): File {
        val prop = System.getProperty("askhuman.fixtures.dir")
        if (!prop.isNullOrBlank()) {
            val dir = File(prop)
            if (dir.isDirectory) return dir
        }
        val repoProp = System.getProperty("askhuman.repo.root")
        if (!repoProp.isNullOrBlank()) {
            val dir = File(repoProp, "ios/Fixtures")
            if (dir.isDirectory) return dir
        }
        // Fallback when invoked from IDE without Gradle system properties.
        val candidates = listOf(
            File("../ios/Fixtures"),
            File("../../ios/Fixtures"),
            File("ios/Fixtures"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate ios/Fixtures directory (set -Daskhuman.fixtures.dir)")
    }

    fun readText(relativePath: String): String {
        val file = File(fixturesDir(), relativePath)
        require(file.isFile) { "Missing fixture file: ${file.absolutePath}" }
        return file.readText(Charsets.UTF_8)
    }
}
