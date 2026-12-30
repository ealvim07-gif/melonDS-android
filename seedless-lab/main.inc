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
                        check(com.seedlessds.app.emu.PhantomSaves(this@MainActivity).pending(game)==null) { "Encerre a dupla pendente primeiro." }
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
            .setTitle(if(reason.startsWith("Importe")) name.substringAfterLast('/') else reason)
            .setItems(arrayOf("Jogar","Histórico e recuperação","Importar .sav ou .dsv","Exportar .sav")) { _,index ->
                when(index){
                    0 -> labStart(uri,loadSlot)
                    1 -> labHistory(uri)
                    2 -> labSlot(uri,name,false)
                    3 -> labSlot(uri,name,true)
                }
            }.show()
    }


    private fun labSlot(uri:Uri,name:String,export:Boolean){
        android.app.AlertDialog.Builder(this).setTitle("Qual jogador?")
            .setItems(arrayOf("P1 · Solo e dupla","P2 · Dupla")) { _, index ->
                labPeer=index==1
                waitingRom=uri
                if(export) exportPicker.launch(name.substringAfterLast('/').substringBeforeLast('.')+(if(labPeer) ".p2.sav" else ".sav"))
                else android.app.AlertDialog.Builder(this)
                    .setTitle("Importar para "+(if(labPeer) "P2" else "P1")+"?")
                    .setMessage("Um arquivo antigo pode fazer o jogo voltar no tempo. O progresso atual será arquivado antes da troca.")
                    .setNegativeButton("Cancelar",null)
                    .setPositiveButton("Escolher arquivo"){_,_->labPicker.launch(arrayOf("*/*"))}.show()
            }.show()
    }

    private fun labHistory(uri:Uri) {
        if(importingLab)return
        importingLab=true
        lifecycleScope.launch {
            try {
                val report=withContext(Dispatchers.IO){ com.seedlessds.app.emu.SaveVault.history(this@MainActivity,uri) }
                val items=report.rows
                if(items.isEmpty()) {
                    android.app.AlertDialog.Builder(this@MainActivity).setTitle("Histórico e recuperação")
                        .setMessage(report.info)
                        .setPositiveButton("OK",null).show()
                } else {
                    val fmt=java.text.SimpleDateFormat("dd/MM/yyyy HH:mm:ss",java.util.Locale.getDefault())
                    val rows=items.map { item ->
                        val slot=if(item.peer) "P2" else "P1"
                        val time=java.util.Date(item.name.split('_')[1].toLong())
                        slot+(if(item.draft) " · dupla" else "")+(if(item.local) " · só no app" else " · pasta")+" · "+fmt.format(time)
                    }.toTypedArray()
                    android.app.AlertDialog.Builder(this@MainActivity).setTitle(report.info)
                        .setNegativeButton("Fechar",null)
                        .setItems(rows){_,i->
                            android.app.AlertDialog.Builder(this@MainActivity).setTitle(rows[i])
                                .setMessage("Substituir o save desse jogador? O atual será preservado antes da troca. Se houver uma dupla pendente, encerre-a primeiro.")
                                .setNegativeButton("Cancelar",null)
                                .setPositiveButton("Restaurar"){_,_-> labRestore(uri,items[i])}.show()
                        }.show()
                }
            }catch(e:Exception){
                if(e is kotlinx.coroutines.CancellationException)throw e
                android.widget.Toast.makeText(this@MainActivity,e.message?:"Falha ao abrir o histórico",android.widget.Toast.LENGTH_LONG).show()
            }finally{ importingLab=false }
        }
    }
    private fun labRestore(uri:Uri,item:com.seedlessds.app.emu.SaveVault.Item){
        if(importingLab)return
        importingLab=true
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    check(com.seedlessds.app.emu.PhantomSaves(this@MainActivity).pending(uri)==null) { "Encerre a dupla pendente primeiro." }
                    com.seedlessds.app.emu.SaveVault.restore(this@MainActivity,uri,item)
                }
                android.widget.Toast.makeText(this@MainActivity,"Save restaurado. Abra o jogo pelo Continue.",android.widget.Toast.LENGTH_SHORT).show()
            }catch(e:Exception){
                if(e is kotlinx.coroutines.CancellationException)throw e
                android.widget.Toast.makeText(this@MainActivity,e.message?:"Não foi possível restaurar.",android.widget.Toast.LENGTH_LONG).show()
            }finally{ importingLab=false }
        }
    }
