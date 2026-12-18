package me.magnum.melonds.ui.romdetails.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.*
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.impl.emulator.ImportedSram
import me.magnum.melonds.ui.common.preference.ActionLauncherItem
import java.text.DateFormat
import java.util.Date

@Composable
internal fun SaveImportItem(rom: Rom) {
    val context = LocalContext.current
    val store = remember(rom.uri) { ImportedSram(context, rom.uri) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember(store) { mutableStateOf("") }
    fun refresh() {
        status = runCatching { if (store.active() == null) "Pasta padrão" else "Cópia interna · ${store.active()?.length()} bytes" }
            .getOrDefault("Cópia indisponível")
    }
    LaunchedEffect(store) { refresh() }
    fun notifyUser(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    fun update(action: () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                notifyUser("Save selecionado para a próxima abertura do jogo.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notifyUser(if (e is IllegalArgumentException && e.message?.startsWith("Save") == true ||
                    e.message?.startsWith("Não foi possível confirmar") == true) e.message.orEmpty()
                    else "Falha ao acessar o arquivo. Verifique as permissões e o espaço livre.")
            } finally {
                refresh()
                busy = false
            }
        }
    }

    fun recover() {
        scope.launch {
            val files = withContext(Dispatchers.IO) { runCatching { store.previousCopies() }.getOrNull() }
            if (files.isNullOrEmpty()) {
                notifyUser(if (files == null) "Confira a ROM .nds e as permissões." else "Nenhuma outra cópia interna deste tamanho.")
                return@launch
            }
            val labels = files.map { file ->
                val date = DateFormat.getDateTimeInstance().format(Date(file.lastModified()))
                "$date · ${file.length()} bytes · ${file.name.take(8)}"
            }
            AlertDialog.Builder(context).setTitle("Outras cópias do P1 por tamanho")
                .setItems(labels.toTypedArray()) { _, index ->
                    val file = files[index]
                    AlertDialog.Builder(context).setTitle("Copiar para ${rom.fileName}?")
                        .setMessage("${labels[index]}\nPode ser de outro jogo. Confirme apenas se reconhecer o progresso. A origem e as cópias atuais serão preservadas.")
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton("Copiar") { _, _ ->
                            update { store.importCopy(android.net.Uri.fromFile(file), file.name) }
                        }.show()
                }.show()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
            }
            if (name == null || !me.magnum.melonds.VerifiedBackup.accepts(name)) {
                notifyUser("Escolha um arquivo .sav, .srm ou ZIP, não um estado do emulador.")
                return@launch
            }
            AlertDialog.Builder(context)
                .setTitle("Usar $name em ${rom.fileName}?")
                .setMessage("Confira a versão do jogo. O tamanho sozinho não garante compatibilidade. O progresso ficará numa cópia interna deste aplicativo. O arquivo original e as cópias anteriores serão preservados.")
                .setPositiveButton("Importar cópia") { _, _ -> update { store.importCopy(uri, name) } }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val source = checkNotNull(store.active())
                        require(source.length() in 1L..67108864L)
                        me.magnum.melonds.VerifiedBackup.write(context.contentResolver, uri,
                            mapOf("Player1.sav" to source.readBytes()), false)
                    }
                    notifyUser("Cópia de P1 exportada e verificada.")
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { notifyUser("Exportação não confirmada. Mantenha o original.") }
                finally { busy = false }
            }
        }
    }
    ActionLauncherItem(name = "Dream World · WFC Reborn", value = "White 2 / Black 2 · visita local com P1", enabled = !busy, onLaunchAction = {
        generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<me.magnum.melonds.ui.romdetails.RomDetailsActivity>().firstOrNull()?.openIsland(rom)
    })
    if (status.startsWith("Cópia interna")) {
        ActionLauncherItem(name = "Exportar save importado de P1", value = status,
            enabled = !busy, onLaunchAction = { export.launch("Player1.sav") })
    }
    ActionLauncherItem(
        name = "Player 1 · Importar save (.sav, .srm ou ZIP)",
        value = if (busy) "Aguarde…" else status,
        onLaunchAction = {
            if (!busy) scope.launch {
                val copies = withContext(Dispatchers.IO) { store.copies() }
                val active = runCatching { store.active() }.getOrNull()
                val labels = listOf("Escolher arquivo", "Usar pasta padrão", "Recuperar cópia de outra pasta ou ROM renomeada") + copies.mapIndexed { i, file ->
                    val date = DateFormat.getDateTimeInstance().format(Date(file.lastModified()))
                    (if (file == active) "✓ " else "") + "Cópia ${i + 1} · $date"
                }
                AlertDialog.Builder(context).setTitle(rom.fileName)
                    .setItems(labels.toTypedArray()) { _, index ->
                        when (index) {
                            0 -> picker.launch(arrayOf("*/*"))
                            1 -> update { store.select(null) }
                            2 -> recover()
                            else -> update { store.select(copies[index - 3]) }
                        }
                    }.show()
            }
        }
    )
}
