package me.magnum.melonds.ui.romdetails
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.net.toUri
import dagger.hilt.android.AndroidEntryPoint
import me.magnum.melonds.domain.model.ConsoleType
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.ui.common.rom.EmulatorLaunchValidatorDelegate
import me.magnum.melonds.ui.emulator.EmulatorActivity
import me.magnum.melonds.ui.romdetails.ui.RomDetailsScreen
import me.magnum.melonds.ui.theme.MelonTheme

@AndroidEntryPoint
class RomDetailsActivity : AppCompatActivity() {
    @javax.inject.Inject lateinit var visitSram: me.magnum.melonds.impl.emulator.SramProvider
    private var ticket: String? = null
    private var hash: ByteArray? = null
    private var visiting = false

    private fun report(msg: String) = android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
    private fun readTeam(rom: Rom): ByteArray {
        require(EmulatorActivity.wfcRunning.get() == 0) { "Salve e encerre a partida antes da visita." }
        val title = java.io.DataInputStream(requireNotNull(contentResolver.openInputStream(rom.uri))).use {
            it.readFully(ByteArray(12))
            String(ByteArray(3).also { bytes -> it.readFully(bytes) }, Charsets.US_ASCII)
        }
        require(title == "IRD" || title == "IRE") { "Escolha White 2 ou Black 2 em .nds." }
        val uri = visitSram.resolve(rom, existingOnly = true)
        return java.io.DataInputStream(requireNotNull(contentResolver.openInputStream(uri))).use {
            val bytes = ByteArray(524288)
            it.readFully(bytes)
            require(it.read() == -1) { "Tamanho de save incompatível." }
            bytes
        }
    }

    private fun digest(data: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(data)
    private fun visitTask(block: suspend () -> Unit) {
        if (visiting) return
        visiting = true
        lifecycleScope.launch {
            try { block() }
            catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (ex: Exception) {
                report(if (ex is IllegalArgumentException && ex.stackTrace.firstOrNull()?.className?.startsWith("me.magnum.melonds") == true)
                    ex.message ?: "Visita interrompida." else "Confira o save de P1, a ROM descompactada e a instalação do WFC Reborn 2.2.")
            } finally { visiting = false }
        }
    }

    private val island = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        val nonce = ticket
        val original = hash
        ticket = null
        hash = null
        val data = result.data
        if (result.resultCode != RESULT_OK || data == null) return@registerForActivityResult
        if (nonce == null || original == null || nonce != data.getStringExtra("ticket")) {
            report("Visita expirada. Nenhuma alteração.")
            return@registerForActivityResult
        }
        val index = data.getIntExtra("reward", -1)
        val rom = romDetailsViewModel.rom.value
        visitTask {
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                val bytes = readTeam(rom)
                require(original.contentEquals(digest(bytes))) { "O save mudou. Repita a visita." }
                val updated = me.magnum.melonds.WfcVisit(bytes).deliver(bytes, index)
                me.magnum.melonds.impl.emulator.ImportedSram(this@RomDetailsActivity, rom.uri)
                    .activateVisit(updated) { original.contentEquals(digest(readTeam(rom))) }
            }
            androidx.appcompat.app.AlertDialog.Builder(this@RomDetailsActivity)
                .setTitle("Encontro entregue ao Player 1")
                .setMessage("Nova cópia ativa. Use Continue → C-Gear → Wireless → Entralink → Entrée Forest. Não use Online → Game Sync. Evite estados antigos. O save anterior continua disponível nos detalhes da ROM.")
                .setPositiveButton("OK") { _, _ -> finish() }.setCancelable(false).show()
        }
    }
    fun openIsland(rom: Rom) = visitTask {
        val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) { readTeam(rom) }
        val labels = me.magnum.melonds.WfcVisit(bytes).choices()
        androidx.appcompat.app.AlertDialog.Builder(this@RomDetailsActivity)
            .setTitle("Enviar companheiro ao WFC Reborn")
            .setItems(labels) { _, index ->
                ticket = java.util.UUID.randomUUID().toString()
                hash = digest(bytes)
                try {
                    island.launch(Intent("lab.reborn.VISIT").setClassName("lab.reborn.v22", "lab.reborn.Main")
                        .putExtra("ticket", ticket).putExtra("buddy", labels[index]))
                } catch (_: android.content.ActivityNotFoundException) {
                    report("Instale o WFC Reborn 2.2 para visitar a ilha.")
                }
            }.setNegativeButton("Cancelar", null).show()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("visit.ticket", ticket)
        outState.putByteArray("visit.hash", hash)
        super.onSaveInstanceState(outState)
    }

    companion object {
        const val KEY_ROM = "rom"
    }

    private val romDetailsViewModel by viewModels<RomDetailsViewModel>()
    private val romRetroAchievementsViewModel by viewModels<RomDetailsRetroAchievementsViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ticket = savedInstanceState?.getString("visit.ticket")
        hash = savedInstanceState?.getByteArray("visit.hash")
        val emulatorLauncherValidatorDelegate = EmulatorLaunchValidatorDelegate(this, object : EmulatorLaunchValidatorDelegate.Callback {
            override fun onRomValidated(rom: Rom) {
                val intent = EmulatorActivity.getRomEmulatorActivityIntent(this@RomDetailsActivity, rom)
                startActivity(intent)
            }

            override fun onFirmwareValidated(consoleType: ConsoleType) {
                // Do nothing (can't launch firmware fro this screen)
            }

            override fun onValidationAborted() {
                // Do nothing
            }
        })

        if (savedInstanceState == null && intent.getBooleanExtra("islandAfterStop", false)) {
            lifecycleScope.launch {
                val ready = kotlinx.coroutines.withTimeoutOrNull(5000L) {
                    while (EmulatorActivity.wfcRunning.get() != 0) kotlinx.coroutines.delay(100L)
                    true
                }
                if (ready == true && !isFinishing) openIsland(romDetailsViewModel.rom.value)
                else report("Após encerrar o jogo, toque em Dream World nos detalhes da ROM.")
            }
        }
        setContent {
            val rom by romDetailsViewModel.rom.collectAsState()
            val romConfig by romDetailsViewModel.romConfigUiState.collectAsState()

            val retroAchievementsUiState by romRetroAchievementsViewModel.uiState.collectAsState()

            LaunchedEffect(null) {
                romRetroAchievementsViewModel.viewAchievementEvent.collect {
                    launchViewAchievementIntent(it)
                }
            }

            MelonTheme {
                RomDetailsScreen(
                    rom = rom,
                    romConfigUiState = romConfig,
                    retroAchievementsUiState = retroAchievementsUiState,
                    onNavigateBack = { onNavigateUp() },
                    onLaunchRom = {
                        emulatorLauncherValidatorDelegate.validateRom(it)
                    },
                    onRomConfigUpdate = {
                        romDetailsViewModel.onRomConfigUpdateEvent(it)
                    },
                    onRetroAchievementsLogin = { username, password ->
                        romRetroAchievementsViewModel.login(username, password)
                    },
                    onRetroAchievementsRetryLoad = {
                        romRetroAchievementsViewModel.retryLoadAchievements()
                    },
                    onViewAchievement = {
                        romRetroAchievementsViewModel.viewAchievement(it)
                    }
                )
            }
        }
    }

    private fun launchViewAchievementIntent(achievementUrl: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = achievementUrl.toUri()
        }
        startActivity(intent)
    }
}