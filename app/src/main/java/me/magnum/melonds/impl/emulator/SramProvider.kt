package me.magnum.melonds.impl.emulator

import android.net.Uri
import me.magnum.melonds.common.uridelegates.UriHandler
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.repositories.SettingsRepository

class SramProvider(
    private val settingsRepository: SettingsRepository,
    private val uriHandler: UriHandler,
    private val context: android.content.Context,
) {

    @Throws(SramLoadException::class)
    fun getSramForRom(rom: Rom): Uri {
        return try {
            resolve(rom)
        } catch (e: SramLoadException) {
            throw e
        } catch (_: Exception) {
            throw SramLoadException("Acesso ao save indisponível. Revise as permissões da pasta.")
        }
    }

    internal fun resolve(rom: Rom, existingOnly: Boolean = false): Uri {
        ImportedSram(context, rom.uri).active()?.let { return Uri.fromFile(it) }
        val rootDirUri = settingsRepository.getSaveFileDirectory(rom)

        val rootDocument = uriHandler.getUriTreeDocument(rootDirUri) ?: throw SramLoadException("Cannot create root document: $rootDirUri")
        val romDocument = uriHandler.getUriDocument(rom.uri)

        val romFileName = romDocument?.name ?: throw SramLoadException("Cannot determine SRAM file name: ${romDocument?.uri}")
        val sramFileName = romFileName.replaceAfterLast('.', "sav", "$romFileName.sav")

        if (!rootDocument.isDirectory || !rootDocument.canRead())
            throw SramLoadException("Sem acesso à pasta de saves.")
        val known = context.getSharedPreferences("sram_locations", android.content.Context.MODE_PRIVATE)
        val owner = "rom:" + rom.uri
        val files = rootDocument.listFiles().mapNotNull { doc -> doc.name?.takeIf { it.equals(sramFileName, true) && doc.isFile }?.let { it to doc } }
        val match = me.magnum.melonds.matchingSave(sramFileName, files.map { it.first })
        val sramDocument = files.firstOrNull { it.first == match }?.second
        val resolved = if (sramDocument != null) {
            sramDocument.uri
        } else {
            if (existingOnly) throw SramLoadException("Salve uma vez dentro do jogo e saia.")
            if (known.contains(owner)) {
                throw SramLoadException("Save anterior indisponível. Restaure o acesso ou importe uma cópia.")
            }
            val newSramUri = rootDocument.createFile("application/*", sramFileName)?.uri
            if (newSramUri == null) {
                // It looks like some devices create the file just fine but return null. As a fallback, check if the SRAM file was actually created or not
                // Reference: https://www.ghisler.ch/board/viewtopic.php?p=370089#p370089
                rootDocument.findFile(sramFileName)?.uri ?: throw SramLoadException("Could not create temporary SRAM file at ${rootDocument.uri}")
            } else {
                newSramUri
            }
        }
        val document = "file:" + resolved
        if (known.getString(document, null)?.let { it != owner } == true)
            throw SramLoadException("Outra ROM já usa esse save. Importe uma cópia independente.")
        if (known.getString(owner, null) != document) {
            check(known.edit().putString(owner, document).putString(document, owner).commit())
        }
        return resolved
    }
}
