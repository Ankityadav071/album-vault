package com.personal.albumvault.core.storage

import com.personal.albumvault.core.model.VaultHeader
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.FileNotFoundException

class HeaderStore(private val vaultDir: File) {
    val headerFile: File = File(vaultDir, "header.json")

    fun exists(): Boolean = headerFile.isFile

    fun load(): VaultHeader {
        if (!headerFile.isFile) {
            throw FileNotFoundException("Vault header not found: ${headerFile.absolutePath}")
        }
        val text = headerFile.readText(Charsets.UTF_8)
        return VaultJson.decodeFromString<VaultHeader>(text)
    }

    fun saveAtomic(header: VaultHeader) {
        val bytes = VaultJson.encodeToString(header).toByteArray(Charsets.UTF_8)
        writeFileAtomic(target = headerFile, bytes = bytes, keepBackupPrev = false)
    }
}
