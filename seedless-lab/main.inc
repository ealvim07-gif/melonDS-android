    private var waitingRom: Uri? = null
    private var labPeer=false
    private var importingLab = false
    override fun onSaveInstanceState(outState: Bundle) {
        waitingRom?.let { outState.putString("lab_rom",it.toString()) }
        outState.putBoolean("lab_peer",labPeer)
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
                        com.seedlessds.app.emu.LabSave.importCopy(this@MainActivity,game,sav,peer=labPeer)
                    }
                    android.widget.Toast.makeText(this@MainActivity,if (old) "Save importado. Cópia anterior preservada." else "Save importado.",android.widget.Toast.LENGTH_SHORT).show()
                    if(!labPeer) labStart(game,-1)
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    android.widget.Toast.makeText(this@MainActivity,e.message ?: "Falha ao importar o save.",android.widget.Toast.LENGTH_LONG).show()
                } finally { importingLab=false }
            }
        }
    }

    private val exportPicker=registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { target ->
        val game=waitingRom
        waitingRom=null
        if(game!=null && target!=null && !importingLab){
            importingLab=true
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO){com.seedlessds.app.emu.LabSave.export(this@MainActivity,game,target,labPeer)}
                    android.widget.Toast.makeText(this@MainActivity,"Save exportado.",android.widget.Toast.LENGTH_SHORT).show()
                } catch(e:Exception){
                    if(e is kotlinx.coroutines.CancellationException) throw e
                    android.widget.Toast.makeText(this@MainActivity,e.message ?: "Erro ao exportar",android.widget.Toast.LENGTH_LONG).show()
                } finally { importingLab=false }
            }
        }
    }
    private fun labAuto(uri:Uri,name:String,loadSlot:Int){
        if(importingLab)return
        importingLab=true
        lifecycleScope.launch {
            try {
                val conflict=withContext(Dispatchers.IO){com.seedlessds.app.emu.LabSave.auto(this@MainActivity,uri)}
                if(conflict){
                    labChoice(uri,name,loadSlot,"Mais de um save encontrado. Escolha qual importar.")
                    return@launch
                }
                labStart(uri,loadSlot)
            } catch(e:Exception){
                if(e is kotlinx.coroutines.CancellationException)throw e
                labChoice(uri,name,loadSlot,"Não foi possível reconhecer o save. O arquivo original foi mantido.")
            } finally {importingLab=false}
        }
    }
    internal fun labChoice(uri: Uri, name: String, loadSlot: Int,reason:String="Importe ou exporte o progresso deste jogo.") {
        android.app.AlertDialog.Builder(this)
            .setTitle(name.substringAfterLast('/'))
            .setMessage(reason)
            .setPositiveButton("Jogar") { _,_ -> labStart(uri,loadSlot) }
            .setNegativeButton("Importar .sav ou .dsv") { _,_ ->
                labSlot(uri,name,false)
            }
            .setNeutralButton("Exportar .sav"){_,_->
                labSlot(uri,name,true)
            }.show()
    }


    private fun labSlot(uri:Uri,name:String,export:Boolean){
        android.app.AlertDialog.Builder(this).setTitle("Qual jogador?")
            .setItems(arrayOf("P1 · Solo e dupla","P2 · Dupla")) { _, index ->
                labPeer=index==1
                waitingRom=uri
                if(export) exportPicker.launch(name.substringAfterLast('/').substringBeforeLast('.')+(if(labPeer) ".p2.sav" else ".sav"))
                else labPicker.launch(arrayOf("*/*"))
            }.show()
    }
