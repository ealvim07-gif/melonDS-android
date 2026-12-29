    private var waitingRom: Uri? = null
    private var importingLab = false
    override fun onSaveInstanceState(outState: Bundle) {
        waitingRom?.let { outState.putString("lab_rom",it.toString()) }
        super.onSaveInstanceState(outState)
    }
    private val labPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { sav ->
        val game = waitingRom
        waitingRom = null
        if (sav != null && game != null && !importingLab) {
            importingLab = true
            lifecycleScope.launch {
                try {
                    val old = withContext(Dispatchers.IO) {
                        com.seedlessds.app.emu.LabSave.importCopy(this@MainActivity,game,sav)
                    }
                    android.widget.Toast.makeText(this@MainActivity,if (old) "Save importado. Cópia anterior preservada." else "Save importado.",android.widget.Toast.LENGTH_SHORT).show()
                    labStart(game,-1)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    android.widget.Toast.makeText(this@MainActivity,e.message ?: "Falha ao importar o save.",android.widget.Toast.LENGTH_LONG).show()
                } finally { importingLab=false }
            }
        }
    }

    private fun labChoice(uri: Uri, name: String, loadSlot: Int) {
        if (importingLab) return
        android.app.AlertDialog.Builder(this)
            .setTitle(name.substringAfterLast('/'))
            .setMessage("Jogar usa o progresso do A2. Importar copia um .sav para este jogo e guarda uma cópia do save anterior. Escolha a mesma edição do jogo.")
            .setPositiveButton("Jogar") { _,_ -> labStart(uri,loadSlot) }
            .setNegativeButton("Importar .sav") { _,_ ->
                waitingRom=uri
                labPicker.launch(arrayOf("*/*"))
            }
            .setNeutralButton("Voltar",null).show()
    }
