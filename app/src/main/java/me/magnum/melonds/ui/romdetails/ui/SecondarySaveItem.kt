package me.magnum.melonds.ui.romdetails.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.*
import me.magnum.melonds.LocalPlayers
import me.magnum.melonds.PlayerSave
import me.magnum.melonds.VerifiedBackup
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.ui.common.preference.ActionLauncherItem
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
internal fun SecondarySaveItem(rom: Rom) = key(rom.uri) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Consultar, importar, restaurar ou exportar") }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun describe(file: File) = "${file.length()} bytes · " +
        DateFormat.getDateTimeInstance().format(Date(file.lastModified()))
    fun runTask(task: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                task()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message(if (LocalPlayers.active) "Encerre o Player 2 antes de gerenciar a cópia interna."
                    else "Operação não concluída. Confira a ROM .nds, o tamanho do save, o espaço e as permissões.")
            } finally {
                busy = false
            }
        }
    }
    // Never hold the session monitor across a provider call or a user prompt.
    fun confirm(save: PlayerSave, source: String, bytes: ByteArray) {
        AlertDialog.Builder(context).setTitle("Importar para o Player 2?")
            .setMessage("${rom.fileName}\n$source · ${bytes.size} bytes\nConfira o jogo e a versão. O tamanho não garante compatibilidade. Se houver progresso, será criado um backup antes da substituição.")
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Importar cópia") { _, _ ->
                runTask {
                    status = withContext(Dispatchers.IO) {
                        synchronized(LocalPlayers) {
                            check(!LocalPlayers.active)
                            save.install(bytes, true) { true }
                            describe(save.file)
                        }
                    }
                    message("Cópia interna pronta. Escolha continuar ao iniciar o Player 2.")
                }
            }.show()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runTask {
            val (save, name, bytes) = withContext(Dispatchers.IO) {
                val name = requireNotNull(DocumentFile.fromSingleUri(context, uri)?.name)
                require(VerifiedBackup.accepts(name))
                val save = LocalPlayers.saveFor(context, rom.uri)
                val bytes = VerifiedBackup.open(context, uri, name, "Player2.sav", save.size).use(save::read)
                Triple(save, name, bytes)
            }
            confirm(save, name, bytes)
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) runTask {
            withContext(Dispatchers.IO) {
                val save = LocalPlayers.saveFor(context, rom.uri)
                val bytes = synchronized(LocalPlayers) {
                    check(!LocalPlayers.active)
                    save.file.inputStream().use(save::read)
                }
                VerifiedBackup.write(context.contentResolver, uri, mapOf("Player2.sav" to bytes), false)
            }
            message("Save do Player 2 exportado e conferido.")
        }
    }
    ActionLauncherItem(name = "Player 2 · Save interno e backups",
        value = if (busy) "Verificando…" else status,
        onLaunchAction = {
            runTask {
                val (save, backups, current) = withContext(Dispatchers.IO) {
                    check(!LocalPlayers.active)
                    val save = LocalPlayers.saveFor(context, rom.uri)
                    require(save.size > 0)
                    Triple(save, save.backups(), if (save.file.length() > 0) describe(save.file) else "Sem progresso")
                }
                status = current
                val actions = mutableListOf("Importar .sav, .srm ou ZIP")
                if (current != "Sem progresso") actions.add("Exportar .sav")
                val offset = actions.size
                actions.addAll(backups.map { "Restaurar · " + describe(it) })
                AlertDialog.Builder(context).setTitle("${rom.fileName} · P2\n$current")
                    .setItems(actions.toTypedArray()) { _, index ->
                        when {
                            index == 0 -> picker.launch(arrayOf("*/*"))
                            index < offset -> export.launch("Player2.sav")
                            else -> runTask {
                                val file = backups[index - offset]
                                val bytes = withContext(Dispatchers.IO) { file.inputStream().use(save::read) }
                                confirm(save, describe(file), bytes)
                            }
                        }
                    }.show()
            }
        })
}
