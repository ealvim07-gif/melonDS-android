package me.magnum.melonds.ui.romdetails.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.*
import me.magnum.melonds.GbaSaves
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.model.rom.config.RomGbaSlotConfig
import me.magnum.melonds.ui.common.preference.ActionLauncherItem
import me.magnum.melonds.ui.romdetails.model.RomConfigUpdateEvent
import me.magnum.melonds.ui.romdetails.model.RomGbaSlotConfigUiModel
import java.io.DataInputStream
import java.text.DateFormat
import java.util.Date

private fun Context.cartCode(uri: Uri): String {
    val doc = requireNotNull(DocumentFile.fromSingleUri(this, uri))
    require(doc.name?.endsWith(".gba", true) == true && doc.length() in 192L..33554432L)
    val header = ByteArray(192)
    DataInputStream(requireNotNull(contentResolver.openInputStream(uri))).use { it.readFully(header) }
    require(header[0xb2] == 0x96.toByte())
    return String(header, 0xac, 4, Charsets.US_ASCII)
}

@Composable
internal fun GbaSlotItems(rom: Rom, model: RomGbaSlotConfigUiModel, update: (RomConfigUpdateEvent) -> Unit) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val config = rom.config.gbaSlotConfig as? RomGbaSlotConfig.GbaRom
    val cart = config?.romPath
    val save = config?.savePath
    val store = remember(cart, rom.uri) { cart?.let { GbaSaves(context, rom.uri, it) } }
    var busy by remember { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun task(error: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { message(error) }
            finally { busy = false }
        }
    }
    val pickCart = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) task("Escolha uma ROM .gba descompactada e acessível, de até 32 MiB.") {
            val code = withContext(Dispatchers.IO) {
                val value = context.cartCode(uri)
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                value
            }
            AlertDialog.Builder(context).setTitle("Inserir GBA · $code?")
                .setMessage("O próximo início usará o modo DS. Para encontros especiais, basta o cartucho. Para o Pal Park, associe também o save de GBA. Trocar o cartucho desvincula o save anterior sem apagá-lo.")
                .setPositiveButton("Inserir") { _, _ -> update(RomConfigUpdateEvent.GbaRomPathUpdate(uri)) }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }
    val pickSave = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && cart != null && store != null) {
            val name = DocumentFile.fromSingleUri(context, uri)?.name.orEmpty()
            if (!me.magnum.melonds.VerifiedBackup.accepts(name)) message("Escolha o .sav, .srm ou ZIP de GBA.")
            else AlertDialog.Builder(context).setTitle("Importar $name?")
                .setMessage("Confira se pertence a ${model.gbaRomPath}. A migração altera a cópia interna. O arquivo de origem fica intacto. Use o save normal do jogo, sem carregar estados antigos durante a transferência.")
                .setPositiveButton("Criar cópia") { _, _ ->
                    task("Falha ao importar. Pokémon de GBA requer save de 128 KiB, com ou sem 16 bytes de relógio.") {
                        val copy = withContext(Dispatchers.IO) {
                            val code = context.cartCode(cart)
                            me.magnum.melonds.VerifiedBackup.open(context, uri, name, "GBA.sav", 0).use { store.importCopy(code, it) }
                        }
                        update(RomConfigUpdateEvent.GbaSavePathUpdate(copy))
                        message("Cópia pronta para o próximo início em modo DS.")
                    }
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && store != null && save != null) task("Falha ao exportar a cópia.") {
            withContext(Dispatchers.IO) {
                check(store.owns(save))
                val bytes = requireNotNull(resolver.openInputStream(save)).use { it.readBytes() }
                check(bytes.size in 512..131088)
                me.magnum.melonds.VerifiedBackup.write(resolver, uri, mapOf("GBA.sav" to bytes), false)
            }
            message("Save de GBA exportado.")
        }
    }
    ActionLauncherItem(name = "Cartucho GBA · encontros especiais", value = model.gbaRomPath ?: "Selecionar .gba", enabled = !busy,
        onLaunchAction = { pickCart.launch(arrayOf("*/*")) })
    if (store != null) {
        ActionLauncherItem(name = "Pal Park · save de GBA", value = model.gbaSavePath ?: "Somente cartucho · importar .sav, .srm ou ZIP", enabled = !busy,
            onLaunchAction = {
                task("Não foi possível listar as cópias.") {
                    val files = withContext(Dispatchers.IO) { store.copies() }
                    val choices = listOf("Importar uma cópia", "Usar somente a ROM") + files.map {
                        "${it.name.take(8)} · ${DateFormat.getDateTimeInstance().format(Date(it.lastModified()))}"
                    }
                    AlertDialog.Builder(context).setTitle("Save do cartucho GBA")
                        .setItems(choices.toTypedArray()) { _, i ->
                            when (i) {
                                0 -> pickSave.launch(arrayOf("*/*"))
                                1 -> update(RomConfigUpdateEvent.GbaSavePathUpdate(null))
                                else -> update(RomConfigUpdateEvent.GbaSavePathUpdate(Uri.fromFile(files[i-2])))
                            }
                        }.show()
                }
            })
        if (save != null && save.scheme == "file") {
            ActionLauncherItem(name = "Exportar cópia de GBA", value = "Após fechar o jogo · salvar em novo arquivo", enabled = !busy,
                onLaunchAction = { export.launch("GBA-PalPark.sav") })
        }
    }
}
